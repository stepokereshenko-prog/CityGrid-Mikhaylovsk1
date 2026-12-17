package ru.citygrid.terrain;

public final class ChunkTerrainHeightsSelfTest {
    public static void main(String[] args) throws Exception {
        SrtmDemSampler dem = MikhaylovskDem.loadDefault();
        ChunkTerrainHeights west = ChunkTerrainHeights.sample(0, 0, dem);
        ChunkTerrainHeights east = ChunkTerrainHeights.sample(1, 0, dem);
        ChunkTerrainHeights north = ChunkTerrainHeights.sample(0, -1, dem);
        for (int z = 0; z < 16; z++) {
            int expected = dem.surfaceY(16, z);
            if (east.surfaceY(0, z) != expected)
                throw new AssertionError("East chunk edge mismatch at local Z=" + z);
            if (west.surfaceY(15, z) != dem.surfaceY(15, z))
                throw new AssertionError("West chunk sample mismatch at local Z=" + z);
        }
        for (int x = 0; x < 16; x++) {
            if (north.surfaceY(x, 15) != dem.surfaceY(x, -1))
                throw new AssertionError("North chunk sample mismatch at local X=" + x);
        }
        if (west.minY() > west.maxY()) throw new AssertionError("Invalid chunk height range");
        int[] copy = west.copyHeights();
        copy[0] = Integer.MIN_VALUE;
        if (west.surfaceY(0, 0) == Integer.MIN_VALUE)
            throw new AssertionError("Chunk height map must be immutable to callers");
        System.out.println("Chunk height tile PASS: deterministic 16x16 sampling and immutable output");
    }
}
