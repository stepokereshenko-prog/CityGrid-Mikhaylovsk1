package ru.citygrid.map;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Loads the packaged OSM feature set and its 256-block spatial region index once. */
public final class MikhaylovskFeatureIndexLoader {
    private MikhaylovskFeatureIndexLoader() {}

    public static ChunkFeatureIndex loadDefault() throws IOException {
        return loadTransformed(1.0, 0, 0, false);
    }

    /** Loads the exact-city map at 1 block/metre and anchors its projection centre to world spawn. */
    public static ChunkFeatureIndex loadExactAtSpawn(int spawnX, int spawnZ) throws IOException {
        return loadTransformed(MikhaylovskMapTransform.SCALE, spawnX, spawnZ, true);
    }

    private static ChunkFeatureIndex loadTransformed(double scale, double offsetX, double offsetZ,
                                                      boolean rebuildSpatialIndex) throws IOException {
        JsonObject indexRoot = readObject("/data/citygrid/map/region-index.json");
        JsonObject osmRoot = readObject("/data/citygrid/map/mikhaylovsk-osm.json");
        int sourceRegionSize = indexRoot.get("region_size_blocks").getAsInt();
        int regionSize = rebuildSpatialIndex ? (int) Math.round(sourceRegionSize * scale) : sourceRegionSize;
        if (rebuildSpatialIndex) {
            // Anchor the centre of the actual imported city bounds, not the projection's (0,0).
            JsonObject extent = indexRoot.getAsJsonObject("extent");
            double cityCenterX = (extent.get("min_x").getAsDouble() + extent.get("max_x").getAsDouble()) / 2.0;
            double cityCenterZ = (extent.get("min_z").getAsDouble() + extent.get("max_z").getAsDouble()) / 2.0;
            offsetX -= cityCenterX * scale;
            offsetZ -= cityCenterZ * scale;
        }

        List<ChunkFeatureIndex.Feature> features = new ArrayList<>();
        JsonArray featureArray = osmRoot.getAsJsonArray("features");
        JsonArray boundsArray = indexRoot.getAsJsonArray("feature_bounds");
        if (featureArray.size() != boundsArray.size()) {
            throw new IOException("OSM feature count does not match spatial bounds count");
        }
        for (int i = 0; i < featureArray.size(); i++) {
            JsonObject raw = featureArray.get(i).getAsJsonObject();
            JsonArray rawBounds = boundsArray.get(i).getAsJsonArray();
            ChunkFeatureIndex.Bounds bounds = new ChunkFeatureIndex.Bounds(
                rawBounds.get(0).getAsDouble() * scale + offsetX,
                rawBounds.get(1).getAsDouble() * scale + offsetZ,
                rawBounds.get(2).getAsDouble() * scale + offsetX,
                rawBounds.get(3).getAsDouble() * scale + offsetZ);
            List<ChunkFeatureIndex.Point> geometry = new ArrayList<>();
            List<List<ChunkFeatureIndex.Point>> outerRings = new ArrayList<>();
            List<List<ChunkFeatureIndex.Point>> innerRings = new ArrayList<>();
            if (raw.has("geometry") && raw.get("geometry").isJsonArray()) {
                geometry.addAll(readPoints(raw.getAsJsonArray("geometry"), scale, offsetX, offsetZ));
                if (raw.has("closed") && raw.get("closed").getAsBoolean() && geometry.size() >= 4) {
                    outerRings.add(List.copyOf(geometry));
                }
            }
            if (raw.has("polygons") && raw.get("polygons").isJsonArray()) {
                for (JsonElement polygonElement : raw.getAsJsonArray("polygons")) {
                    JsonObject polygon = polygonElement.getAsJsonObject();
                    if (!polygon.has("geometry") || !polygon.get("geometry").isJsonArray()) continue;
                    List<ChunkFeatureIndex.Point> ring = readPoints(
                        polygon.getAsJsonArray("geometry"), scale, offsetX, offsetZ);
                    if (ring.size() < 4) continue;
                    String role = stringOrNull(polygon, "role");
                    if ("inner".equals(role)) innerRings.add(ring);
                    else {
                        outerRings.add(ring);
                        if (geometry.isEmpty()) geometry.addAll(ring);
                    }
                }
            }
            Map<String, String> tags = new HashMap<>();
            JsonObject rawTags = raw.getAsJsonObject("tags");
            if (rawTags != null) {
                for (Map.Entry<String, JsonElement> entry : rawTags.entrySet()) {
                    if (!entry.getValue().isJsonNull()) tags.put(entry.getKey(), entry.getValue().getAsString());
                }
            }
            boolean closed = raw.has("closed") && raw.get("closed").getAsBoolean();
            features.add(new ChunkFeatureIndex.Feature(i,
                stringOrNull(raw, "osm_type"), stringOrNull(raw, "osm_id"),
                raw.get("kind").getAsString(), stringOrNull(raw, "name"), tags, geometry,
                closed, bounds, outerRings, innerRings));
        }

        Map<Long, int[]> regions = new HashMap<>();
        if (rebuildSpatialIndex) {
            Map<Long, List<Integer>> mutable = new HashMap<>();
            for (int i = 0; i < features.size(); i++) {
                ChunkFeatureIndex.Bounds bounds = features.get(i).bounds();
                int minRegionX = Math.floorDiv((int) Math.floor(bounds.minX()), regionSize);
                int maxRegionX = Math.floorDiv((int) Math.floor(bounds.maxX()), regionSize);
                int minRegionZ = Math.floorDiv((int) Math.floor(bounds.minZ()), regionSize);
                int maxRegionZ = Math.floorDiv((int) Math.floor(bounds.maxZ()), regionSize);
                for (int rx = minRegionX; rx <= maxRegionX; rx++) {
                    for (int rz = minRegionZ; rz <= maxRegionZ; rz++) {
                        mutable.computeIfAbsent(ChunkFeatureIndex.packRegion(rx, rz), key -> new ArrayList<>()).add(i);
                    }
                }
            }
            mutable.forEach((key, values) -> regions.put(key, values.stream().mapToInt(Integer::intValue).toArray()));
        } else {
            for (JsonElement regionElement : indexRoot.getAsJsonArray("regions")) {
                JsonObject region = regionElement.getAsJsonObject();
                int rx = region.get("region_x").getAsInt();
                int rz = region.get("region_z").getAsInt();
                JsonArray rawIndices = region.getAsJsonArray("feature_indices");
                int[] indices = new int[rawIndices.size()];
                for (int i = 0; i < indices.length; i++) indices[i] = rawIndices.get(i).getAsInt();
                regions.put(ChunkFeatureIndex.packRegion(rx, rz), indices);
            }
        }
        return new ChunkFeatureIndex(regionSize, regions, features);
    }

    private static List<ChunkFeatureIndex.Point> readPoints(JsonArray points, double scale,
                                                              double offsetX, double offsetZ) {
        List<ChunkFeatureIndex.Point> geometry = new ArrayList<>();
        for (JsonElement pointElement : points) {
            JsonArray point = pointElement.getAsJsonArray();
            geometry.add(new ChunkFeatureIndex.Point(
                point.get(0).getAsDouble() * scale + offsetX,
                point.get(1).getAsDouble() * scale + offsetZ));
        }
        return List.copyOf(geometry);
    }

    private static JsonObject readObject(String resource) throws IOException {
        try (InputStream stream = MikhaylovskFeatureIndexLoader.class.getResourceAsStream(resource)) {
            if (stream == null) throw new IOException("Missing CityGrid resource: " + resource);
            try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                return JsonParser.parseReader(reader).getAsJsonObject();
            } catch (RuntimeException exception) {
                throw new IOException("Invalid CityGrid JSON resource: " + resource, exception);
            }
        }
    }

    private static String stringOrNull(JsonObject object, String key) {
        return !object.has(key) || object.get(key).isJsonNull() ? null : object.get(key).getAsString();
    }
}
