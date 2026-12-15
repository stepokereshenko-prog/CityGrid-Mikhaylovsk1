package ru.citygrid.map;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Conservative first-pass renderer for one already-loaded chunk.
 * It runs only from an operator command on the server thread, never from chunk-load events.
 * Natural terrain remains owned by Terralith/Tectonic; CityGrid replaces only mapped surface cells.
 */
public final class ChunkExactCityRenderer {
    public record Result(int roadCells, int greenCells, int waterCells,
                         int buildingCells, int buildingWallCells, int skippedBuildingCells) {}

    private ChunkExactCityRenderer() {}

    public static Result render(ServerLevel level, ChunkFeatureIndex index, int chunkX, int chunkZ) {
        ChunkExactCityPlan plan = ChunkExactCityPlan.build(index, chunkX, chunkZ, 1.0);
        int originX = chunkX << 4;
        int originZ = chunkZ << 4;
        int roads = 0, green = 0, water = 0, buildings = 0, walls = 0, skipped = 0;

        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                int worldX = originX + x;
                int worldZ = originZ + z;
                int surfaceY = level.getHeight(Heightmap.Types.WORLD_SURFACE, worldX, worldZ) - 1;
                if (surfaceY <= level.getMinBuildHeight()) continue;
                BlockPos surface = new BlockPos(worldX, surfaceY, worldZ);

                if (plan.waterAt(x, z) && !plan.buildings().occupied(x, z)) {
                    level.setBlock(surface, Blocks.WATER.defaultBlockState(), 2);
                    BlockPos above = surface.above();
                    if (level.getBlockState(above).getFluidState().isEmpty()) {
                        level.setBlock(above, Blocks.AIR.defaultBlockState(), 2);
                    }
                    water++;
                } else if (plan.roads().roadClassAt(x, z) != ChunkRoadSurfacePlan.RoadClass.NONE
                        && !plan.buildings().occupied(x, z)) {
                    level.setBlock(surface, roadState(plan.roads().roadClassAt(x, z),
                        plan.roads().isJunctionCell(x, z)), 2);
                    roads++;
                } else if (plan.greenAt(x, z) && !plan.buildings().occupied(x, z)) {
                    level.setBlock(surface, Blocks.GRASS_BLOCK.defaultBlockState(), 2);
                    green++;
                }
            }
        }

        int minSurface = Integer.MAX_VALUE;
        int maxSurface = Integer.MIN_VALUE;
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            if (!plan.buildings().occupied(x, z)) continue;
            int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, originX + x, originZ + z) - 1;
            minSurface = Math.min(minSurface, y);
            maxSurface = Math.max(maxSurface, y);
        }
        boolean steep = minSurface != Integer.MAX_VALUE && maxSurface - minSurface > 8;
        if (steep) {
            skipped = plan.buildings().coveredCells();
        } else {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    if (!plan.buildings().occupied(x, z)) continue;
                    int worldX = originX + x;
                    int worldZ = originZ + z;
                    int surfaceTop = level.getHeight(Heightmap.Types.WORLD_SURFACE, worldX, worldZ) - 1;
                    int feature = plan.buildings().sourceFeatureIndexAt(x, z);
                    int levels = Math.max(1, Math.min(12, plan.buildings().levelsAt(x, z)));
                    int height = levels * 3;
                    boolean alreadyRendered = level.getBlockState(new BlockPos(worldX, surfaceTop, worldZ))
                        .is(Blocks.STONE_BRICK_SLAB);
                    int baseY = alreadyRendered ? surfaceTop - height : surfaceTop;
                    if (baseY <= level.getMinBuildHeight() || baseY + 36 >= level.getMaxBuildHeight()) {
                        skipped++;
                        continue;
                    }
                    boolean boundary = isBoundary(plan, x, z, feature);
                    BlockState wall = buildingState(plan.buildings().buildingTypeAt(x, z));
                    level.setBlock(new BlockPos(worldX, baseY, worldZ), Blocks.STONE_BRICKS.defaultBlockState(), 2);
                    for (int dy = 1; dy <= height; dy++) {
                        BlockPos pos = new BlockPos(worldX, baseY + dy, worldZ);
                        boolean floor = dy % 3 == 0;
                        boolean roof = dy == height;
                        if (boundary) {
                            level.setBlock(pos, roof ? Blocks.STONE_BRICK_SLAB.defaultBlockState() : wall, 2);
                        } else if (floor || roof) {
                            level.setBlock(pos, Blocks.STONE_BRICK_SLAB.defaultBlockState(), 2);
                        } else {
                            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
                        }
                    }
                    buildings++;
                    if (boundary) walls++;
                }
            }
        }
        return new Result(roads, green, water, buildings, walls, skipped);
    }

    private static boolean isBoundary(ChunkExactCityPlan plan, int x, int z, int feature) {
        return x == 0 || x == 15 || z == 0 || z == 15
            || plan.buildings().sourceFeatureIndexAt(x - 1, z) != feature
            || plan.buildings().sourceFeatureIndexAt(x + 1, z) != feature
            || plan.buildings().sourceFeatureIndexAt(x, z - 1) != feature
            || plan.buildings().sourceFeatureIndexAt(x, z + 1) != feature;
    }

    private static BlockState roadState(ChunkRoadSurfacePlan.RoadClass road, boolean junction) {
        if (junction) return Blocks.STONE_BRICKS.defaultBlockState();
        return switch (road) {
            case PATH, STEPS -> Blocks.DIRT_PATH.defaultBlockState();
            case FOOTWAY -> Blocks.GRAVEL.defaultBlockState();
            case PEDESTRIAN -> Blocks.STONE_BRICKS.defaultBlockState();
            case TRACK -> Blocks.COARSE_DIRT.defaultBlockState();
            case SERVICE, UNCLASSIFIED, CONSTRUCTION -> Blocks.COBBLESTONE.defaultBlockState();
            case RESIDENTIAL, TERTIARY -> Blocks.STONE.defaultBlockState();
            case SECONDARY -> Blocks.POLISHED_ANDESITE.defaultBlockState();
            case PRIMARY -> Blocks.SMOOTH_STONE.defaultBlockState();
            case NONE -> Blocks.AIR.defaultBlockState();
        };
    }

    private static BlockState buildingState(String type) {
        if (type == null) return Blocks.BRICKS.defaultBlockState();
        return switch (type) {
            case "industrial", "warehouse", "garages" -> Blocks.BRICKS.defaultBlockState();
            case "commercial", "retail", "office" -> Blocks.SMOOTH_STONE.defaultBlockState();
            case "house", "residential", "apartments", "detached" -> Blocks.STONE_BRICKS.defaultBlockState();
            case "school", "public", "civic" -> Blocks.QUARTZ_BLOCK.defaultBlockState();
            default -> Blocks.BRICKS.defaultBlockState();
        };
    }
}
