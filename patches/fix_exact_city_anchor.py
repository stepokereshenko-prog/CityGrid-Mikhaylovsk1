from pathlib import Path

path = Path("src/main/java/ru/citygrid/map/MikhaylovskFeatureIndexLoader.java")
source = path.read_text(encoding="utf-8")
old = """        int sourceRegionSize = indexRoot.get("region_size_blocks").getAsInt();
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
"""
replacement = """        int sourceRegionSize = indexRoot.get("region_size_blocks").getAsInt();
        int regionSize = rebuildSpatialIndex ? (int) Math.round(sourceRegionSize * scale) : sourceRegionSize;
        JsonArray featureArray = osmRoot.getAsJsonArray("features");
        JsonArray boundsArray = indexRoot.getAsJsonArray("feature_bounds");
        if (featureArray.size() != boundsArray.size()) {
            throw new IOException("OSM feature count does not match spatial bounds count");
        }
        if (rebuildSpatialIndex) {
            // Long arterial roads extend far beyond the built-up area. Using the full
            // dataset extent moves the residential core thousands of blocks away from spawn.
            // Anchor to the median centre of building footprints instead: this is robust
            // against outlying buildings and roads and keeps the populated core at spawn.
            double[] buildingCentersX = new double[featureArray.size()];
            double[] buildingCentersZ = new double[featureArray.size()];
            int buildingCount = 0;
            for (int i = 0; i < featureArray.size(); i++) {
                JsonObject feature = featureArray.get(i).getAsJsonObject();
                if (!"building".equals(stringOrNull(feature, "kind"))) continue;
                JsonArray bounds = boundsArray.get(i).getAsJsonArray();
                if (bounds.size() < 4 || bounds.get(0).isJsonNull()) continue;
                buildingCentersX[buildingCount] = (bounds.get(0).getAsDouble() + bounds.get(2).getAsDouble()) / 2.0;
                buildingCentersZ[buildingCount] = (bounds.get(1).getAsDouble() + bounds.get(3).getAsDouble()) / 2.0;
                buildingCount++;
            }
            double cityCenterX;
            double cityCenterZ;
            if (buildingCount > 0) {
                cityCenterX = median(buildingCentersX, buildingCount);
                cityCenterZ = median(buildingCentersZ, buildingCount);
            } else {
                // Defensive fallback for an OSM dataset without building footprints.
                JsonObject extent = indexRoot.getAsJsonObject("extent");
                cityCenterX = (extent.get("min_x").getAsDouble() + extent.get("max_x").getAsDouble()) / 2.0;
                cityCenterZ = (extent.get("min_z").getAsDouble() + extent.get("max_z").getAsDouble()) / 2.0;
            }
            offsetX -= cityCenterX * scale;
            offsetZ -= cityCenterZ * scale;
        }

        List<ChunkFeatureIndex.Feature> features = new ArrayList<>();
"""
if old not in source:
    raise SystemExit("Expected original exact-anchor code block was not found")
source = source.replace(old, replacement, 1)
source = source.replace("import java.util.ArrayList;\n", "import java.util.ArrayList;\nimport java.util.Arrays;\n", 1)
marker = "    private static List<ChunkFeatureIndex.Point> readPoints(JsonArray points, double scale,\n"
helper = """    private static double median(double[] values, int length) {
        double[] sorted = Arrays.copyOf(values, length);
        Arrays.sort(sorted);
        int middle = length / 2;
        return (length & 1) == 0 ? (sorted[middle - 1] + sorted[middle]) / 2.0 : sorted[middle];
    }

"""
if marker not in source:
    raise SystemExit("Loader helper insertion point was not found")
source = source.replace(marker, helper + marker, 1)
path.write_text(source, encoding="utf-8")
print("Applied median building-footprint anchor to", path)
