package ru.citygrid.map;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Groups yard-candidate cells into connected OSM-only regions across a 3x3 chunk window.
 * These are geometric candidates, not cadastral parcels and not instructions to place blocks.
 */
public final class ChunkYardRegionPlan {
    public enum RegionKind { SMALL, COURTYARD_CANDIDATE, GARAGE_ZONE_CANDIDATE }

    public record Region(int id, int areaCells, int minWorldX, int minWorldZ,
                         int maxWorldX, int maxWorldZ, boolean touchesWindowEdge,
                         RegionKind kind) {
        public int width() { return maxWorldX - minWorldX + 1; }
        public int depth() { return maxWorldZ - minWorldZ + 1; }
    }

    private final int chunkX, chunkZ;
    private final int[] centerLabels;
    private final List<Region> centerRegions;

    private ChunkYardRegionPlan(int chunkX, int chunkZ, int[] labels, List<Region> regions) {
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.centerLabels = labels.clone();
        this.centerRegions = List.copyOf(regions);
    }

    /** The map must contain the centre and any available plans from its 3x3 neighborhood. */
    public static ChunkYardRegionPlan build(int chunkX, int chunkZ,
                                             Map<Long, ChunkYardCandidatePlan> neighborhood) {
        if (neighborhood == null || !neighborhood.containsKey(ChunkYardCandidatePlan.chunkKey(chunkX, chunkZ)))
            throw new IllegalArgumentException("Yard neighborhood must contain the center chunk");
        if (neighborhood.size() != 9)
            throw new IllegalArgumentException("Yard region analysis requires a complete 3x3 neighborhood");
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            if (!neighborhood.containsKey(ChunkYardCandidatePlan.chunkKey(chunkX + dx, chunkZ + dz)))
                throw new IllegalArgumentException("Yard region analysis requires all nine neighboring chunks");
        }
        for (var entry : neighborhood.entrySet()) {
            var plan = entry.getValue();
            if (plan == null || Math.abs(plan.chunkX() - chunkX) > 1 || Math.abs(plan.chunkZ() - chunkZ) > 1
                    || entry.getKey() != ChunkYardCandidatePlan.chunkKey(plan.chunkX(), plan.chunkZ()))
                throw new IllegalArgumentException("Yard neighborhood contains an invalid chunk key or distant plan");
        }

        // 3x3 chunks represented as a 48x48 grid. Missing neighbor chunks remain unknown/open.
        final int side = 48;
        boolean[] candidate = new boolean[side * side];
        for (var plan : neighborhood.values()) {
            int ox = (plan.chunkX() - chunkX + 1) * 16;
            int oz = (plan.chunkZ() - chunkZ + 1) * 16;
            for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                candidate[(oz + z) * side + ox + x] =
                    plan.kindAt(x, z) == ChunkYardCandidatePlan.CellKind.YARD_CANDIDATE;
            }
        }

        int[] labels = new int[candidate.length];
        List<Region> all = new ArrayList<>();
        int nextId = 1;
        int[] dx = {-1, 0, 1, -1, 1, -1, 0, 1};
        int[] dz = {-1, -1, -1, 0, 0, 1, 1, 1};
        for (int start = 0; start < candidate.length; start++) {
            if (!candidate[start] || labels[start] != 0) continue;
            ArrayDeque<Integer> queue = new ArrayDeque<>();
            queue.add(start);
            labels[start] = nextId;
            int area = 0, minX = 48, minZ = 48, maxX = -1, maxZ = -1;
            boolean edge = false;
            while (!queue.isEmpty()) {
                int p = queue.removeFirst();
                int x = p % side, z = p / side;
                area++;
                minX = Math.min(minX, x); maxX = Math.max(maxX, x);
                minZ = Math.min(minZ, z); maxZ = Math.max(maxZ, z);
                if (x == 0 || z == 0 || x == side - 1 || z == side - 1) edge = true;
                for (int n = 0; n < dx.length; n++) {
                    int nx = x + dx[n], nz = z + dz[n];
                    if (nx < 0 || nx >= side || nz < 0 || nz >= side) continue;
                    int ni = nz * side + nx;
                    if (candidate[ni] && labels[ni] == 0) { labels[ni] = nextId; queue.addLast(ni); }
                }
            }
            int worldMinX = ((chunkX - 1) << 4) + minX;
            int worldMinZ = ((chunkZ - 1) << 4) + minZ;
            int worldMaxX = ((chunkX - 1) << 4) + maxX;
            int worldMaxZ = ((chunkZ - 1) << 4) + maxZ;
            int width = maxX - minX + 1, depth = maxZ - minZ + 1;
            // Conservative thresholds: garage zones need a broad, substantial contiguous patch.
            RegionKind kind = !edge && area >= 96 && width >= 8 && depth >= 8
                ? RegionKind.GARAGE_ZONE_CANDIDATE
                : !edge && area >= 24 && width >= 4 && depth >= 4
                    ? RegionKind.COURTYARD_CANDIDATE : RegionKind.SMALL;
            all.add(new Region(nextId, area, worldMinX, worldMinZ, worldMaxX, worldMaxZ, edge, kind));
            nextId++;
        }

        int[] centerLabels = new int[256];
        int centerOffsetX = 16, centerOffsetZ = 16;
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++)
            centerLabels[z * 16 + x] = labels[(centerOffsetZ + z) * side + centerOffsetX + x];
        java.util.HashSet<Integer> centerIds = new java.util.HashSet<>();
        for (int label : centerLabels) if (label != 0) centerIds.add(label);
        List<Region> visible = all.stream().filter(r -> centerIds.contains(r.id()))
            .sorted(Comparator.comparingInt(Region::id)).toList();
        return new ChunkYardRegionPlan(chunkX, chunkZ, centerLabels, visible);
    }


    public int chunkX() { return chunkX; }
    public int chunkZ() { return chunkZ; }
    public int regionIdAt(int x, int z) {
        if (x < 0 || x > 15 || z < 0 || z > 15) throw new IndexOutOfBoundsException("local coordinates must be 0..15");
        return centerLabels[z * 16 + x];
    }
    public List<Region> regionsTouchingCenter() { return centerRegions; }
    public long count(RegionKind kind) { return centerRegions.stream().filter(r -> r.kind() == kind).count(); }
}
