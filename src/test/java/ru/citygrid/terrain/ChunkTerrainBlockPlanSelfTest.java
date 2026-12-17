package ru.citygrid.terrain;

public final class ChunkTerrainBlockPlanSelfTest {
    public static void main(String[] args) throws Exception {
        CityTerrainModel model = CityTerrainModel.loadMikhaylovsk();
        ChunkTerrainBlockPlan west = ChunkTerrainBlockPlan.create(model.chunk(-1, 0));
        ChunkTerrainBlockPlan east = ChunkTerrainBlockPlan.create(model.chunk(0, 0));
        ChunkTerrainBlockPlan repeat = ChunkTerrainBlockPlan.create(model.chunk(-1, 0));

        for (int z = 0; z < 16; z++) {
            if (west.surfaceY(15, z) != repeat.surfaceY(15, z))
                throw new AssertionError("Chunk plan is not deterministic at negative coordinates");
            if (west.surfaceY(15, z) != model.surfaceY(-1, z)
                    || east.surfaceY(0, z) != model.surfaceY(0, z))
                throw new AssertionError("Chunk/world coordinate transform mismatch");
        }
        int sx = 7, sz = 9, top = west.surfaceY(sx, sz);
        if (west.materialAt(sx, top, sz) != ChunkTerrainBlockPlan.Material.GRASS_BLOCK)
            throw new AssertionError("Top surface is not grass");
        if (west.materialAt(sx, top + 1, sz) != ChunkTerrainBlockPlan.Material.AIR)
            throw new AssertionError("Above surface must be air");
        if (west.materialAt(sx, top - 1, sz) != ChunkTerrainBlockPlan.Material.DIRT)
            throw new AssertionError("Subsurface must be dirt");
        if (west.materialAt(sx, -64, sz) != ChunkTerrainBlockPlan.Material.BEDROCK)
            throw new AssertionError("Bottom layer must contain bedrock");
        System.out.println("ChunkTerrainBlockPlan PASS: deterministic negative coords, surface layers, bedrock and shared world-coordinate mapping");
    }
}
