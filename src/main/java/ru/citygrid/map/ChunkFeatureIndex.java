package ru.citygrid.map;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable spatial index over the imported Mikhaylovsk OSM features.
 * Coordinates are already converted to CityGrid Minecraft block coordinates.
 * This class has no Minecraft/Forge dependency and can be tested independently.
 */
public final class ChunkFeatureIndex {
    public record Point(double x, double z) {}
    public record Bounds(double minX, double minZ, double maxX, double maxZ) {
        public Bounds {
            if (minX > maxX || minZ > maxZ) throw new IllegalArgumentException("Inverted bounds");
        }
        public boolean intersects(double x0, double z0, double x1, double z1) {
            return minX <= x1 && maxX >= x0 && minZ <= z1 && maxZ >= z0;
        }
    }
    public record Feature(int sourceIndex, String osmType, String osmId, String kind,
                          String name, Map<String, String> tags, List<Point> geometry,
                          boolean closed, Bounds bounds,
                          List<List<Point>> outerRings, List<List<Point>> innerRings) {
        public Feature {
            tags = Collections.unmodifiableMap(new HashMap<>(tags));
            geometry = List.copyOf(geometry);
            outerRings = immutableRings(outerRings);
            innerRings = immutableRings(innerRings);
            if (outerRings.isEmpty() && closed && geometry.size() >= 4) {
                outerRings = List.of(geometry);
            }
            Objects.requireNonNull(kind);
            Objects.requireNonNull(bounds);
        }

        public Feature(int sourceIndex, String osmType, String osmId, String kind,
                       String name, Map<String, String> tags, List<Point> geometry,
                       boolean closed, Bounds bounds) {
            this(sourceIndex, osmType, osmId, kind, name, tags, geometry, closed, bounds,
                closed && geometry.size() >= 4 ? List.of(geometry) : List.of(), List.of());
        }

        public String tag(String key) { return tags.get(key); }

        private static List<List<Point>> immutableRings(List<List<Point>> rings) {
            if (rings == null || rings.isEmpty()) return List.of();
            return rings.stream().map(List::copyOf).toList();
        }
    }

    private final int regionSize;
    private final Map<Long, int[]> regionFeatures;
    private final List<Feature> features;

    public ChunkFeatureIndex(int regionSize, Map<Long, int[]> regionFeatures, List<Feature> features) {
        if (regionSize <= 0) throw new IllegalArgumentException("regionSize must be positive");
        this.regionSize = regionSize;
        Map<Long, int[]> copied = new HashMap<>();
        regionFeatures.forEach((key, value) -> copied.put(key, value.clone()));
        this.regionFeatures = Collections.unmodifiableMap(copied);
        this.features = List.copyOf(features);
    }

    /** Query an inclusive world-coordinate rectangle; results are de-duplicated and source ordered. */
    public List<Feature> query(double minX, double minZ, double maxX, double maxZ) {
        if (minX > maxX || minZ > maxZ) throw new IllegalArgumentException("Inverted query bounds");
        int rx0 = Math.floorDiv((int) Math.floor(minX), regionSize);
        int rz0 = Math.floorDiv((int) Math.floor(minZ), regionSize);
        int rx1 = Math.floorDiv((int) Math.floor(maxX), regionSize);
        int rz1 = Math.floorDiv((int) Math.floor(maxZ), regionSize);
        LinkedHashSet<Integer> candidates = new LinkedHashSet<>();
        for (int rx = rx0; rx <= rx1; rx++) {
            for (int rz = rz0; rz <= rz1; rz++) {
                int[] indices = regionFeatures.get(packRegion(rx, rz));
                if (indices == null) continue;
                for (int index : indices) {
                    if (index >= 0 && index < features.size()) candidates.add(index);
                }
            }
        }
        List<Feature> result = new ArrayList<>();
        for (int index : candidates) {
            Feature feature = features.get(index);
            if (feature.bounds().intersects(minX, minZ, maxX, maxZ)) result.add(feature);
        }
        return List.copyOf(result);
    }

    public List<Feature> queryChunk(int chunkX, int chunkZ) {
        int x = chunkX << 4;
        int z = chunkZ << 4;
        return query(x, z, x + 15, z + 15);
    }

    /** Returns the immutable source feature by its stable OSM import index. */
    public Feature featureBySourceIndex(int sourceIndex) {
        if (sourceIndex < 0 || sourceIndex >= features.size()) return null;
        Feature feature = features.get(sourceIndex);
        return feature.sourceIndex() == sourceIndex ? feature : null;
    }

    public int featureCount() { return features.size(); }
    public int regionCount() { return regionFeatures.size(); }
    public int regionSize() { return regionSize; }
    public static long packRegion(int regionX, int regionZ) {
        return ((long) regionX << 32) ^ (regionZ & 0xffffffffL);
    }
}
