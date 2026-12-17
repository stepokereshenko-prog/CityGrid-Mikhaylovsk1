package ru.citygrid.map;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Finds deterministic candidate access points from connected yard regions toward mapped roads,
 * allowing one non-road frontage cell between the yard candidate and the road.
 * It is a read-only geometric hint: it does not reserve driveways or place structures.
 */
public final class ChunkYardAccessPlan {
    public record Access(int regionId, int yardWorldX, int yardWorldZ,
                         int roadWorldX, int roadWorldZ,
                         ChunkRoadSurfacePlan.RoadClass roadClass) { }

    private final int chunkX, chunkZ;
    private final List<Access> accesses;
    private final int regionsWithAccess;

    private ChunkYardAccessPlan(int chunkX, int chunkZ, List<Access> accesses, int regionsWithAccess) {
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.accesses = List.copyOf(accesses);
        this.regionsWithAccess = regionsWithAccess;
    }

    /**
     * Examines region cells in the centre chunk and their four cardinal neighbors.
     * Road plans may come from any part of the surrounding 3x3 chunk window.
     */
    public static ChunkYardAccessPlan build(ChunkYardRegionPlan regions,
                                             Map<Long, ChunkRoadSurfacePlan> roadNeighborhood) {
        if (regions == null || roadNeighborhood == null || roadNeighborhood.isEmpty())
            throw new IllegalArgumentException("Region plan and road neighborhood are required");
        int cx = regions.chunkX(), cz = regions.chunkZ();
        for (var entry : roadNeighborhood.entrySet()) {
            var plan = entry.getValue();
            if (plan == null || Math.abs(plan.chunkX() - cx) > 1 || Math.abs(plan.chunkZ() - cz) > 1
                    || entry.getKey() != ChunkYardCandidatePlan.chunkKey(plan.chunkX(), plan.chunkZ()))
                throw new IllegalArgumentException("Road neighborhood contains an invalid chunk key or distant plan");
        }

        Map<Integer, Access> bestByRegion = new HashMap<>();
        // Candidate yard cells are deliberately kept off the road and its immediate frontage.
        // A two-cell cardinal probe represents: yard cell -> frontage/approach cell -> road cell.
        int[] dx = {0, 2, 0, -2};
        int[] dz = {-2, 0, 2, 0};
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            int regionId = regions.regionIdAt(x, z);
            if (regionId == 0) continue;
            int wx = (cx << 4) + x, wz = (cz << 4) + z;
            for (int n = 0; n < 4; n++) {
                int rx = wx + dx[n], rz = wz + dz[n];
                int rcx = Math.floorDiv(rx, 16), rcz = Math.floorDiv(rz, 16);
                ChunkRoadSurfacePlan roadPlan = roadNeighborhood.get(ChunkYardCandidatePlan.chunkKey(rcx, rcz));
                if (roadPlan == null) continue;
                var roadClass = roadPlan.roadClassAt(Math.floorMod(rx, 16), Math.floorMod(rz, 16));
                if (roadClass == ChunkRoadSurfacePlan.RoadClass.NONE) continue;
                Access candidate = new Access(regionId, wx, wz, rx, rz, roadClass);
                Access previous = bestByRegion.get(regionId);
                if (previous == null || compare(candidate, previous) < 0) bestByRegion.put(regionId, candidate);
            }
        }
        List<Access> result = new ArrayList<>(bestByRegion.values());
        result.sort(Comparator.comparingInt(Access::regionId));
        return new ChunkYardAccessPlan(cx, cz, result, bestByRegion.size());
    }

    private static int compare(Access a, Access b) {
        int priority = Integer.compare(b.roadClass().priority(), a.roadClass().priority());
        if (priority != 0) return priority;
        int z = Integer.compare(a.yardWorldZ(), b.yardWorldZ());
        if (z != 0) return z;
        return Integer.compare(a.yardWorldX(), b.yardWorldX());
    }

    public int chunkX() { return chunkX; }
    public int chunkZ() { return chunkZ; }
    public List<Access> accesses() { return accesses; }
    public int regionsWithAccess() { return regionsWithAccess; }
}
