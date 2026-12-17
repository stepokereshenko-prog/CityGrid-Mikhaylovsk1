package ru.citygrid.terrain;

/**
 * Pure-Java material plan for a 16x16 Minecraft chunk. It deliberately contains
 * no Minecraft BlockState references so terrain rules can be tested without booting Forge.
 */
public final class ChunkTerrainBlockPlan {
    public enum Material { AIR, GRASS_BLOCK, DIRT, STONE, BEDROCK }

    public static final int MIN_BUILD_Y = -64;
    private final ChunkTerrainHeights heights;
    private final byte[] soilDepth;
    private final byte[] bedrockDepth;

    private ChunkTerrainBlockPlan(ChunkTerrainHeights heights, byte[] soilDepth, byte[] bedrockDepth) {
        this.heights = heights;
        this.soilDepth = soilDepth;
        this.bedrockDepth = bedrockDepth;
    }

    public static ChunkTerrainBlockPlan create(ChunkTerrainHeights heights) {
        byte[] soil = new byte[256];
        byte[] bedrock = new byte[256];
        int baseX = Math.multiplyExact(heights.chunkX(), 16);
        int baseZ = Math.multiplyExact(heights.chunkZ(), 16);
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                int i = z * 16 + x;
                long hash = mix(((long) (baseX + x) << 32) ^ (baseZ + z) ^ 0x4349545947524944L);
                soil[i] = (byte) (2 + (int) Math.floorMod(hash, 3)); // 2..4 blocks
                bedrock[i] = (byte) (1 + (int) Math.floorMod(hash >>> 17, 5)); // 1..5 layers
            }
        }
        return new ChunkTerrainBlockPlan(heights, soil, bedrock);
    }

    public Material materialAt(int localX, int y, int localZ) {
        if (localX < 0 || localX > 15 || localZ < 0 || localZ > 15)
            throw new IndexOutOfBoundsException("Local chunk coordinates must be in [0,15]");
        if (y < MIN_BUILD_Y || y > 319) return Material.AIR;
        int i = localZ * 16 + localX;
        int surface = heights.surfaceY(localX, localZ);
        if (y > surface) return Material.AIR;
        if (y == surface) return Material.GRASS_BLOCK;
        if (y >= surface - soilDepth[i]) return Material.DIRT;
        if (y <= MIN_BUILD_Y + bedrockDepth[i] - 1) return Material.BEDROCK;
        return Material.STONE;
    }

    public int surfaceY(int localX, int localZ) { return heights.surfaceY(localX, localZ); }
    public boolean isDemCovered(int localX, int localZ) { return heights.isDemCovered(localX, localZ); }

    private static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
        return z ^ (z >>> 31);
    }
}
