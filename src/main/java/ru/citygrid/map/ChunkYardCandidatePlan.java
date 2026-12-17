package ru.citygrid.map;

import java.util.Map;

/**
 * Conservative per-chunk mask for open cells near mapped buildings.
 * This is a yard-space candidate, not a cadastral parcel boundary and does not place blocks.
 */
public final class ChunkYardCandidatePlan {
    public enum CellKind { OPEN, BUILDING, ROAD, FRONTAGE, YARD_CANDIDATE }

    private final CellKind[] cells;
    private final int chunkX, chunkZ;

    private ChunkYardCandidatePlan(int chunkX, int chunkZ, CellKind[] cells) {
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.cells = cells.clone();
    }

    public static ChunkYardCandidatePlan build(ChunkBuildingFootprintPlan buildings,
                                                ChunkRoadSurfacePlan roads) {
        return build(buildings, roads,
            Map.of(chunkKey(buildings.chunkX(), buildings.chunkZ()), buildings),
            Map.of(chunkKey(roads.chunkX(), roads.chunkZ()), roads));
    }

    /**
     * Builds the centre chunk using a 3x3 OSM-only neighbourhood. Neighbor plans
     * make proximity checks continuous across chunk borders without loading any
     * Minecraft chunks. Missing neighbors are treated as unknown/open space.
     */
    public static ChunkYardCandidatePlan build(ChunkBuildingFootprintPlan buildings,
                                                ChunkRoadSurfacePlan roads,
                                                Map<Long, ChunkBuildingFootprintPlan> buildingNeighborhood,
                                                Map<Long, ChunkRoadSurfacePlan> roadNeighborhood) {
        if (buildings.chunkX() != roads.chunkX() || buildings.chunkZ() != roads.chunkZ())
            throw new IllegalArgumentException("Building and road plans must describe the same chunk");
        int chunkX = buildings.chunkX(), chunkZ = buildings.chunkZ();
        validateNeighborhood(buildingNeighborhood, chunkX, chunkZ, "building");
        validateNeighborhood(roadNeighborhood, chunkX, chunkZ, "road");

        CellKind[] result = new CellKind[256];
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                int i = z * 16 + x;
                if (buildings.occupied(x, z)) {
                    result[i] = CellKind.BUILDING;
                    continue;
                }
                if (roads.roadClassAt(x, z) != ChunkRoadSurfacePlan.RoadClass.NONE) {
                    result[i] = CellKind.ROAD;
                    continue;
                }
                int buildingDistance2 = nearestBuildingSquared(buildingNeighborhood, chunkX, chunkZ, x, z, 6);
                int roadDistance2 = nearestRoadSquared(roadNeighborhood, chunkX, chunkZ, x, z, 2);
                if (roadDistance2 <= 1 && buildingDistance2 <= 25) {
                    result[i] = CellKind.FRONTAGE;
                } else if (buildingDistance2 >= 1 && buildingDistance2 <= 16 && roadDistance2 > 1) {
                    result[i] = CellKind.YARD_CANDIDATE;
                } else {
                    result[i] = CellKind.OPEN;
                }
            }
        }
        return new ChunkYardCandidatePlan(chunkX, chunkZ, result);
    }

    private static int nearestBuildingSquared(Map<Long, ChunkBuildingFootprintPlan> plans,
                                               int chunkX, int chunkZ, int x, int z, int limit) {
        int best = Integer.MAX_VALUE;
        int worldX = (chunkX << 4) + x, worldZ = (chunkZ << 4) + z;
        for (int dz = -limit; dz <= limit; dz++) for (int dx = -limit; dx <= limit; dx++) {
            int gx = worldX + dx, gz = worldZ + dz;
            ChunkBuildingFootprintPlan plan = plans.get(chunkKey(Math.floorDiv(gx, 16), Math.floorDiv(gz, 16)));
            if (plan == null || !plan.occupied(Math.floorMod(gx, 16), Math.floorMod(gz, 16))) continue;
            best = Math.min(best, dx * dx + dz * dz);
        }
        return best;
    }

    private static int nearestRoadSquared(Map<Long, ChunkRoadSurfacePlan> plans,
                                           int chunkX, int chunkZ, int x, int z, int limit) {
        int best = Integer.MAX_VALUE;
        int worldX = (chunkX << 4) + x, worldZ = (chunkZ << 4) + z;
        for (int dz = -limit; dz <= limit; dz++) for (int dx = -limit; dx <= limit; dx++) {
            int gx = worldX + dx, gz = worldZ + dz;
            ChunkRoadSurfacePlan plan = plans.get(chunkKey(Math.floorDiv(gx, 16), Math.floorDiv(gz, 16)));
            if (plan == null || plan.roadClassAt(Math.floorMod(gx, 16), Math.floorMod(gz, 16))
                    == ChunkRoadSurfacePlan.RoadClass.NONE) continue;
            best = Math.min(best, dx * dx + dz * dz);
        }
        return best;
    }

    private static void validateNeighborhood(Map<Long, ?> plans, int centerX, int centerZ, String kind) {
        for (var entry : plans.entrySet()) {
            Object plan = entry.getValue();
            int px, pz;
            if (plan instanceof ChunkBuildingFootprintPlan p) { px = p.chunkX(); pz = p.chunkZ(); }
            else if (plan instanceof ChunkRoadSurfacePlan p) { px = p.chunkX(); pz = p.chunkZ(); }
            else throw new IllegalArgumentException("Unexpected " + kind + " plan type");
            if (Math.abs(px - centerX) > 1 || Math.abs(pz - centerZ) > 1
                    || entry.getKey() != chunkKey(px, pz))
                throw new IllegalArgumentException(kind + " neighborhood must contain correctly keyed 3x3 neighbor plans");
        }
    }

    public static long chunkKey(int chunkX, int chunkZ) {
        return ((long) chunkX << 32) ^ (chunkZ & 0xffffffffL);
    }

    private static int cell(int x, int z) {
        if (x < 0 || x > 15 || z < 0 || z > 15) throw new IndexOutOfBoundsException("local coordinates must be 0..15");
        return z * 16 + x;
    }
    public int chunkX() { return chunkX; }
    public int chunkZ() { return chunkZ; }
    public CellKind kindAt(int x, int z) { return cells[cell(x, z)]; }
    public int count(CellKind kind) { int n = 0; for (CellKind c : cells) if (c == kind) n++; return n; }
    public int yardCandidateCells() { return count(CellKind.YARD_CANDIDATE); }
    public int frontageCells() { return count(CellKind.FRONTAGE); }
}
