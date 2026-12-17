package ru.citygrid.map;

import java.util.Arrays;
import java.util.List;

/**
 * Combined immutable per-chunk OSM plan for the exact Mikhaylovsk mode.
 * It does not write blocks; it exposes road/building/green/water ownership
 * to a later world-generation renderer.
 */
public final class ChunkExactCityPlan {
    private final int chunkX;
    private final int chunkZ;
    private final ChunkRoadSurfacePlan roads;
    private final ChunkBuildingFootprintPlan buildings;
    private final int[] greenSource;
    private final int[] waterSource;

    private ChunkExactCityPlan(int chunkX, int chunkZ, ChunkRoadSurfacePlan roads,
                               ChunkBuildingFootprintPlan buildings, int[] greenSource, int[] waterSource) {
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.roads = roads;
        this.buildings = buildings;
        this.greenSource = greenSource.clone();
        this.waterSource = waterSource.clone();
    }

    public static ChunkExactCityPlan build(ChunkFeatureIndex index, int chunkX, int chunkZ,
                                           double blocksPerMetre) {
        int[] green = new int[256];
        int[] water = new int[256];
        Arrays.fill(green, -1);
        Arrays.fill(water, -1);
        List<ChunkFeatureGeometry.ClippedFeature> clipped = ChunkFeatureGeometry.queryChunk(index, chunkX, chunkZ);
        int originX = chunkX << 4;
        int originZ = chunkZ << 4;
        for (ChunkFeatureGeometry.ClippedFeature item : clipped) {
            String kind = item.source().kind();
            if (!"green_area".equals(kind) && !"water".equals(kind)) continue;
            int[] target = "green_area".equals(kind) ? green : water;
            for (ChunkFeatureGeometry.Path path : item.paths()) {
                if (!path.closed() || path.points().size() < 4) continue;
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        int cell = z * 16 + x;
                        if (inside(path.points(), originX + x + 0.5, originZ + z + 0.5)) {
                            if (path.hole()) {
                                if (target[cell] == item.source().sourceIndex()) target[cell] = -1;
                            } else if (target[cell] < 0) {
                                target[cell] = item.source().sourceIndex();
                            }
                        }
                    }
                }
            }
        }
        return new ChunkExactCityPlan(chunkX, chunkZ,
            ChunkRoadSurfacePlan.build(index, chunkX, chunkZ, blocksPerMetre),
            ChunkBuildingFootprintPlan.build(index, chunkX, chunkZ), green, water);
    }

    private static boolean inside(List<ChunkFeatureIndex.Point> polygon, double x, double z) {
        boolean result = false;
        for (int i = 0, j = polygon.size() - 1; i < polygon.size(); j = i++) {
            ChunkFeatureIndex.Point a = polygon.get(i);
            ChunkFeatureIndex.Point b = polygon.get(j);
            if ((a.z() > z) != (b.z() > z)
                    && x < (b.x() - a.x()) * (z - a.z()) / (b.z() - a.z()) + a.x()) {
                result = !result;
            }
        }
        return result;
    }

    public int chunkX() { return chunkX; }
    public int chunkZ() { return chunkZ; }
    public ChunkRoadSurfacePlan roads() { return roads; }
    public ChunkBuildingFootprintPlan buildings() { return buildings; }
    public int greenSourceAt(int localX, int localZ) { return greenSource[cell(localX, localZ)]; }
    public int waterSourceAt(int localX, int localZ) { return waterSource[cell(localX, localZ)]; }
    public boolean greenAt(int localX, int localZ) { return greenSourceAt(localX, localZ) >= 0; }
    public boolean waterAt(int localX, int localZ) { return waterSourceAt(localX, localZ) >= 0; }
    public int greenCells() { return count(greenSource); }
    public int waterCells() { return count(waterSource); }

    private static int count(int[] values) {
        int count = 0;
        for (int value : values) if (value >= 0) count++;
        return count;
    }
    private static int cell(int x, int z) {
        if (x < 0 || x >= 16 || z < 0 || z >= 16) {
            throw new IndexOutOfBoundsException("local chunk cell must be 0..15");
        }
        return z * 16 + x;
    }
}
