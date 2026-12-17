package ru.citygrid.terrain;

import java.util.Arrays;

/** Immutable 16x16 terrain-height tile prepared for one Minecraft chunk. */
public final class ChunkTerrainHeights {
    public static final int SIZE = 16;
    private final int chunkX;
    private final int chunkZ;
    private final int[] surfaceY;
    private final boolean[] demCovered;

    private ChunkTerrainHeights(int chunkX, int chunkZ, int[] surfaceY, boolean[] demCovered) {
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.surfaceY = surfaceY;
        this.demCovered = demCovered;
    }

    public static ChunkTerrainHeights sample(int chunkX, int chunkZ, SrtmDemSampler dem) {
        int[] heights = new int[SIZE * SIZE];
        int originX = Math.multiplyExact(chunkX, SIZE);
        int originZ = Math.multiplyExact(chunkZ, SIZE);
        for (int localZ = 0; localZ < SIZE; localZ++) {
            for (int localX = 0; localX < SIZE; localX++) {
                heights[localZ * SIZE + localX] = dem.surfaceY(originX + localX, originZ + localZ);
            }
        }
        boolean[] covered = new boolean[SIZE * SIZE];
        Arrays.fill(covered, true);
        return new ChunkTerrainHeights(chunkX, chunkZ, heights, covered);
    }

    /**
     * Samples a chunk that may straddle the DEM edge. Columns outside the source
     * raster sample the nearest raster edge and are marked uncovered. This avoids
     * an artificial vertical cliff while never extrapolating elevation values.
     */
    public static ChunkTerrainHeights sampleWithEdgeClamp(int chunkX, int chunkZ,
                                                           SrtmDemSampler dem) {
        int[] heights = new int[SIZE * SIZE];
        boolean[] covered = new boolean[SIZE * SIZE];
        int originX = Math.multiplyExact(chunkX, SIZE);
        int originZ = Math.multiplyExact(chunkZ, SIZE);
        for (int localZ = 0; localZ < SIZE; localZ++) {
            for (int localX = 0; localX < SIZE; localX++) {
                int index = localZ * SIZE + localX;
                int worldX = originX + localX;
                int worldZ = originZ + localZ;
                covered[index] = dem.coversWorldPosition(worldX, worldZ);
                heights[index] = covered[index] ? dem.surfaceY(worldX, worldZ)
                        : dem.surfaceYClampedToEdge(worldX, worldZ);
            }
        }
        return new ChunkTerrainHeights(chunkX, chunkZ, heights, covered);
    }

    public int chunkX() { return chunkX; }
    public int chunkZ() { return chunkZ; }
    public int surfaceY(int localX, int localZ) {
        if (localX < 0 || localX >= SIZE || localZ < 0 || localZ >= SIZE)
            throw new IndexOutOfBoundsException("Local chunk coordinates must be in [0,15]");
        return surfaceY[localZ * SIZE + localX];
    }
    public int minY() { return Arrays.stream(surfaceY).min().orElseThrow(); }
    public int maxY() { return Arrays.stream(surfaceY).max().orElseThrow(); }
    public boolean isDemCovered(int localX, int localZ) {
        if (localX < 0 || localX >= SIZE || localZ < 0 || localZ >= SIZE)
            throw new IndexOutOfBoundsException("Local chunk coordinates must be in [0,15]");
        return demCovered[localZ * SIZE + localX];
    }
    public boolean fullyCoveredByDem() {
        for (boolean covered : demCovered) if (!covered) return false;
        return true;
    }
    public int[] copyHeights() { return surfaceY.clone(); }
}
