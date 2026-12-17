package ru.citygrid.map;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.tags.BlockTags;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Conservative first-pass renderer for one already-loaded chunk.
 * It runs on the server thread after chunks are loaded, never from chunk-load/worldgen events.
 * Natural terrain remains owned by Terralith/Tectonic; CityGrid replaces only mapped surface cells.
 */
public final class ChunkExactCityRenderer {
    public record Result(int roadCells, int greenCells, int waterCells,
                         int buildingCells, int buildingWallCells, int skippedBuildingCells) {}

    private ChunkExactCityRenderer() {}

    public static Result render(ServerLevel level, ChunkFeatureIndex index, int chunkX, int chunkZ) {
        ChunkExactCityPlan plan = ChunkExactCityPlan.build(index, chunkX, chunkZ, 1.0);
        ChunkBuildingBoundaryPlan buildingBoundaries = ChunkBuildingBoundaryPlan.build(index, chunkX, chunkZ);
        int originX = chunkX << 4;
        int originZ = chunkZ << 4;
        int roads = 0, green = 0, water = 0, buildings = 0, walls = 0, skipped = 0;
        // Capture the untouched terrain surface once. Later block writes must never
        // influence the base elevation chosen for another feature in this chunk.
        int[] originalSurface = new int[256];
        int[] originalGround = new int[256];
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            originalSurface[z * 16 + x] = level.getHeight(
                Heightmap.Types.WORLD_SURFACE, originX + x, originZ + z) - 1;
            originalGround[z * 16 + x] = level.getHeight(
                Heightmap.Types.OCEAN_FLOOR, originX + x, originZ + z) - 1;
        }

        // Surface overlays are intentionally shallow: no terrain excavation or chunk-neighbour loading.
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                int worldX = originX + x;
                int worldZ = originZ + z;
                int surfaceY = originalSurface[z * 16 + x];
                if (surfaceY <= level.getMinBuildHeight()) continue;
                BlockPos surface = new BlockPos(worldX, surfaceY, worldZ);
                BlockState existingSurface = level.getBlockState(surface);

                if (plan.waterAt(x, z) && !plan.buildings().occupied(x, z)
                        && !existingSurface.is(BlockTags.LOGS) && !existingSurface.is(BlockTags.LEAVES)) {
                    level.setBlock(surface, Blocks.WATER.defaultBlockState(), 2);
                    BlockPos above = surface.above();
                    if (level.getBlockState(above).getFluidState().isEmpty()) {
                        level.setBlock(above, Blocks.AIR.defaultBlockState(), 2);
                    }
                    water++;
                } else if (plan.roads().roadClassAt(x, z) != ChunkRoadSurfacePlan.RoadClass.NONE
                        && !plan.buildings().occupied(x, z)) {
                    int roadFeatureId = plan.roads().sourceFeatureIndexAt(x, z);
                    ChunkFeatureIndex.Feature roadFeature = index.featureBySourceIndex(roadFeatureId);
                    String mappedSurface = roadFeature == null ? null : roadFeature.tag("surface");
                    level.setBlock(surface, roadState(plan.roads().roadClassAt(x, z),
                        plan.roads().isJunctionCell(x, z), mappedSurface), 2);
                    roads++;
                } else if (plan.greenAt(x, z) && !plan.buildings().occupied(x, z)
                        && isSafeGreenSurface(existingSurface)) {
                    // Parks should not flatten forests, flowers, trees or natural rock.
                    // Only convert exposed soil/ground cover; leave existing vegetation intact.
                    if (!existingSurface.is(Blocks.GRASS_BLOCK)) {
                        level.setBlock(surface, Blocks.GRASS_BLOCK.defaultBlockState(), 2);
                        green++;
                    }
                }
            }
        }

        // Buildings use stable OSM-derived facade, window, door and roof styles.
        // Architecture is calculated from the full feature, so a building keeps the
        // same palette and roof profile when it crosses a chunk boundary.
        int minSurface = Integer.MAX_VALUE;
        int maxSurface = Integer.MIN_VALUE;
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            if (!plan.buildings().occupied(x, z)) continue;
            int y = originalGround[z * 16 + x];
            minSurface = Math.min(minSurface, y);
            maxSurface = Math.max(maxSurface, y);
        }
        // Each OSM building receives one stable foundation elevation sampled over
        // its complete footprint bounds. This makes adjacent chunks agree on the
        // same building datum and lets the structure grade its own plot like Lost Cities.
        Map<Integer, Integer> foundationLevels = new HashMap<>();
        Map<Integer, BuildingArchitecturePlan.Style> styles = new HashMap<>();
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                if (!plan.buildings().occupied(x, z)) continue;
                int id = plan.buildings().sourceFeatureIndexAt(x, z);
                ChunkFeatureIndex.Feature feature = index.featureBySourceIndex(id);
                if (feature != null && !foundationLevels.containsKey(id)) {
                    foundationLevels.put(id, sampleBuildingFoundation(level, feature));
                    styles.put(id, BuildingArchitecturePlan.from(feature));
                }
            }
        }
        // Large relief no longer causes the whole building to disappear. The plot is
        // cut on the uphill side and backfilled on the downhill side, while cells
        // outside the OSM footprint are never touched.
        {
            Map<Integer, BuildingArchitecturePlan.Style> stylesForRender = styles;
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    if (!plan.buildings().occupied(x, z)) continue;
                    int worldX = originX + x;
                    int worldZ = originZ + z;
                    int featureId = plan.buildings().sourceFeatureIndexAt(x, z);
                    ChunkFeatureIndex.Feature feature = index.featureBySourceIndex(featureId);
                    if (feature == null) { skipped++; continue; }
                    BuildingArchitecturePlan.Style style = stylesForRender.computeIfAbsent(
                        featureId, ignored -> BuildingArchitecturePlan.from(feature));
                    int height = style.heightBlocks();
                    int boundaryMask = buildingBoundaries.boundaryMask(x, z, featureId);
                    boolean boundary = boundaryMask != 0;
                    BlockState roof = roofState(style);
                    int roofRise = style.roofRiseAt(worldX, worldZ, feature.bounds());
                    int naturalGroundY = originalGround[z * 16 + x];
                    int baseY = foundationLevels.getOrDefault(featureId, naturalGroundY);
                    if (baseY <= level.getMinBuildHeight() || baseY + height + roofRise + 1 >= level.getMaxBuildHeight()) {
                        skipped++;
                        continue;
                    }
                    gradeBuildingColumn(level, worldX, worldZ, naturalGroundY,
                        originalSurface[z * 16 + x], baseY);
                    renderFoundationPlinth(level, worldX, worldZ, naturalGroundY, baseY, boundary);
                    renderBasement(level, worldX, worldZ, baseY, basementDepth(feature), boundary);

                    BlockState wall = facadeState(style);
                    level.setBlock(new BlockPos(worldX, baseY, worldZ), wall, 2);
                    for (int dy = 1; dy <= height; dy++) {
                        BlockPos pos = new BlockPos(worldX, baseY + dy, worldZ);
                        boolean floor = dy % 3 == 0;
                        boolean doorCell = boundary && style.isDoorCell(worldX, worldZ) && dy <= 2;
                        boolean windowCell = boundary && style.windows() && !doorCell
                            && Integer.bitCount(boundaryMask) == 1 && dy % 3 == 2
                            && Math.floorMod(((boundaryMask & (ChunkBuildingBoundaryPlan.WEST | ChunkBuildingBoundaryPlan.EAST)) != 0
                                ? worldZ : worldX) + style.windowPhase(), 4) == 1;
                        if (doorCell) {
                            Direction facing = doorFacing(boundaryMask);
                            level.setBlock(pos, Blocks.OAK_DOOR.defaultBlockState()
                                .setValue(DoorBlock.FACING, facing)
                                .setValue(DoorBlock.HALF, dy == 1 ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER), 2);
                        } else if (windowCell) {
                            level.setBlock(pos, windowState(style.facade()), 2);
                        } else if (boundary) {
                            level.setBlock(pos, wall, 2);
                        } else if (floor) {
                            level.setBlock(pos, floorState(style.facade()), 2);
                        } else {
                            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
                        }
                    }
                    for (int rise = 1; rise <= roofRise; rise++) {
                        level.setBlock(new BlockPos(worldX, baseY + height + rise, worldZ), roof, 2);
                    }
                    if (roofRise == 0) {
                        level.setBlock(new BlockPos(worldX, baseY + height, worldZ), roof, 2);
                    }
                    buildings++;
                    if (boundary) walls++;
                }
            }
        }
        return new Result(roads, green, water, buildings, walls, skipped);
    }

    /**
     * Computes a repeatable plot level from the full OSM building bounds, not
     * merely the current chunk. The sampling grid is capped at 13x13 to keep
     * large industrial footprints inexpensive while retaining a robust median.
     */
    private static int sampleBuildingFoundation(ServerLevel level, ChunkFeatureIndex.Feature feature) {
        ChunkFeatureIndex.Bounds b = feature.bounds();
        int minX = (int) Math.floor(b.minX());
        int minZ = (int) Math.floor(b.minZ());
        int maxX = (int) Math.ceil(b.maxX()) - 1;
        int maxZ = (int) Math.ceil(b.maxZ()) - 1;
        int width = Math.max(1, maxX - minX + 1);
        int depth = Math.max(1, maxZ - minZ + 1);
        int stride = Math.max(1, (int) Math.ceil(Math.max(width, depth) / 12.0));
        int capacity = 169;
        int[] samples = new int[capacity];
        int count = 0;
        for (int iz = 0; iz <= 12; iz++) {
            int z = Math.min(maxZ, minZ + iz * stride);
            if (iz == 12) z = maxZ;
            for (int ix = 0; ix <= 12; ix++) {
                int x = Math.min(maxX, minX + ix * stride);
                if (ix == 12) x = maxX;
                if (count < samples.length) {
                    samples[count++] = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1;
                }
                if (x == maxX) break;
            }
            if (z == maxZ) break;
        }
        if (count == 0) return level.getSeaLevel();
        java.util.Arrays.sort(samples, 0, count);
        return samples[count / 2];
    }

    /**
     * Shapes only the building's own OSM footprint column: vegetation and terrain
     * above the plot datum are cleared, and low cells are backfilled to a level pad.
     * The surrounding Terralith/Tectonic landscape is left untouched.
     */
    private static void gradeBuildingColumn(ServerLevel level, int x, int z,
                                            int naturalGroundY, int naturalSurfaceY, int targetY) {
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight() - 1;
        int clearTop = Math.min(maxY, Math.max(naturalSurfaceY, naturalGroundY));
        if (naturalGroundY > targetY) {
            for (int y = naturalGroundY; y > targetY; y--) {
                level.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 2);
            }
        } else if (naturalGroundY < targetY) {
            BlockState fill = Blocks.STONE.defaultBlockState();
            for (int y = naturalGroundY + 1; y < targetY; y++) {
                // Preserve a thin soil cap at the top of the fill; use stone below
                // it so the building does not sit on a tall stack of exposed dirt.
                BlockState state = y >= targetY - 2 ? Blocks.DIRT.defaultBlockState() : fill;
                level.setBlock(new BlockPos(x, y, z), state, 2);
            }
        }
        // Clear tree trunks, leaves, grass and any terrain protruding into the
        // building volume, but do not touch blocks outside this footprint cell.
        int fromY = Math.max(minY, targetY + 1);
        for (int y = fromY; y <= clearTop; y++) {
            BlockPos pos = new BlockPos(x, y, z);
            if (!level.getBlockState(pos).isAir()) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
            }
        }
    }

    /**
     * Adds an exposed masonry plinth on downhill perimeter cells. The height is
     * derived from the natural terrain sampled before grading, so the plinth follows
     * the actual difference between the plot datum and the original hillside.
     */
    private static void renderFoundationPlinth(ServerLevel level, int x, int z,
                                               int naturalGroundY, int baseY, boolean boundary) {
        if (!boundary || naturalGroundY >= baseY - 1) return;
        int bottom = Math.max(level.getMinBuildHeight() + 1, naturalGroundY + 1);
        int top = Math.min(baseY - 1, naturalGroundY + 5);
        for (int y = bottom; y <= top; y++) {
            level.setBlock(new BlockPos(x, y, z), Blocks.STONE_BRICKS.defaultBlockState(), 2);
        }
    }

    /**
     * Basement is generated only when OSM explicitly marks underground levels or
     * a basement. This avoids inventing underground floors for ordinary houses.
     * The perimeter is masonry, the interior is excavated, and the lowest level
     * receives a solid stone-brick floor.
     */
    private static int basementDepth(ChunkFeatureIndex.Feature feature) {
        int levels = parseUndergroundLevels(feature.tag("building:levels:underground"));
        if (levels == 0) levels = parseUndergroundLevels(feature.tag("building:levels:basement"));
        if (levels == 0) {
            String yes = feature.tag("building:underground");
            if (yes != null && ("yes".equalsIgnoreCase(yes) || "true".equalsIgnoreCase(yes))) levels = 1;
        }
        return Math.min(3, levels) * 3;
    }

    private static int parseUndergroundLevels(String raw) {
        if (raw == null || raw.isBlank()) return 0;
        try {
            String value = raw.trim().replace(',', '.');
            double parsed = Double.parseDouble(value);
            if (Double.isFinite(parsed) && parsed > 0) return Math.max(1, Math.min(3, (int) Math.ceil(parsed)));
        } catch (NumberFormatException ignored) { }
        return 0;
    }

    private static void renderBasement(ServerLevel level, int x, int z, int baseY,
                                       int depth, boolean boundary) {
        if (depth <= 0) return;
        int bottomY = Math.max(level.getMinBuildHeight() + 1, baseY - depth);
        for (int y = bottomY; y < baseY; y++) {
            BlockPos pos = new BlockPos(x, y, z);
            if (y == bottomY) {
                level.setBlock(pos, Blocks.STONE_BRICKS.defaultBlockState(), 2);
            } else if (boundary) {
                level.setBlock(pos, Blocks.STONE_BRICKS.defaultBlockState(), 2);
            } else {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
            }
        }
    }

    private static BlockState roadState(ChunkRoadSurfacePlan.RoadClass road, boolean junction, String mappedSurface) {
        // Prefer the actual OSM surface classification when it exists.
        if (mappedSurface != null) {
            switch (mappedSurface.toLowerCase(java.util.Locale.ROOT)) {
                case "asphalt", "chipseal", "paved" -> { return Blocks.BLACK_CONCRETE.defaultBlockState(); }
                case "concrete", "concrete:plates" -> { return Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState(); }
                case "paving_stones", "sett", "cobblestone" -> { return Blocks.STONE_BRICKS.defaultBlockState(); }
                case "gravel", "fine_gravel" -> { return Blocks.GRAVEL.defaultBlockState(); }
                case "ground", "dirt", "earth", "unpaved", "compacted" -> { return Blocks.COARSE_DIRT.defaultBlockState(); }
            }
        }
        // Dark, neutral asphalt tones distinguish roads from the surrounding
        // stone/soil terrain without requiring an extra asphalt mod.
        if (junction) return Blocks.BLACK_CONCRETE.defaultBlockState();
        return switch (road) {
            case PATH, STEPS -> Blocks.DIRT_PATH.defaultBlockState();
            case FOOTWAY -> Blocks.GRAVEL.defaultBlockState();
            case PEDESTRIAN -> Blocks.POLISHED_ANDESITE.defaultBlockState();
            case TRACK -> Blocks.COARSE_DIRT.defaultBlockState();
            case SERVICE, UNCLASSIFIED, CONSTRUCTION -> Blocks.GRAY_CONCRETE.defaultBlockState();
            case RESIDENTIAL -> Blocks.GRAY_CONCRETE.defaultBlockState();
            case TERTIARY -> Blocks.GRAY_CONCRETE.defaultBlockState();
            case SECONDARY -> Blocks.BLACK_CONCRETE.defaultBlockState();
            case PRIMARY -> Blocks.BLACK_CONCRETE.defaultBlockState();
            case NONE -> Blocks.AIR.defaultBlockState();
        };
    }

    private static BlockState facadeState(BuildingArchitecturePlan.Style style) {
        switch (style.wallMaterial()) {
            case BRICK: return Blocks.BRICKS.defaultBlockState();
            case WOOD: return Blocks.OAK_PLANKS.defaultBlockState();
            case STONE: return Blocks.STONE_BRICKS.defaultBlockState();
            case CONCRETE: return Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
            case METAL: return Blocks.IRON_BLOCK.defaultBlockState();
            case GLASS: return Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState();
            case WHITE: return Blocks.WHITE_CONCRETE.defaultBlockState();
            case LIGHT_GRAY: return Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
            case GRAY: return Blocks.GRAY_CONCRETE.defaultBlockState();
            case BLACK: return Blocks.BLACK_CONCRETE.defaultBlockState();
            case RED: return Blocks.RED_TERRACOTTA.defaultBlockState();
            case ORANGE: return Blocks.ORANGE_TERRACOTTA.defaultBlockState();
            case YELLOW: return Blocks.YELLOW_TERRACOTTA.defaultBlockState();
            case GREEN: return Blocks.GREEN_TERRACOTTA.defaultBlockState();
            case BLUE: return Blocks.BLUE_TERRACOTTA.defaultBlockState();
            case BROWN: return Blocks.BROWN_TERRACOTTA.defaultBlockState();
            case DEFAULT: break;
        }
        return switch (style.facade()) {
            case RESIDENTIAL -> Blocks.BRICKS.defaultBlockState();
            case APARTMENT -> Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
            case COMMERCIAL -> Blocks.SMOOTH_STONE.defaultBlockState();
            case PUBLIC -> Blocks.QUARTZ_BLOCK.defaultBlockState();
            case INDUSTRIAL -> Blocks.BRICKS.defaultBlockState();
            case RELIGIOUS -> Blocks.QUARTZ_BLOCK.defaultBlockState();
            case UTILITY -> Blocks.STONE_BRICKS.defaultBlockState();
        };
    }

    private static BlockState floorState(BuildingArchitecturePlan.Facade facade) {
        return switch (facade) {
            case INDUSTRIAL, UTILITY -> Blocks.STONE_SLAB.defaultBlockState();
            default -> Blocks.SMOOTH_STONE_SLAB.defaultBlockState();
        };
    }

    private static BlockState windowState(BuildingArchitecturePlan.Facade facade) {
        return switch (facade) {
            case PUBLIC, RELIGIOUS -> Blocks.LIGHT_BLUE_STAINED_GLASS_PANE.defaultBlockState();
            case INDUSTRIAL -> Blocks.IRON_BARS.defaultBlockState();
            default -> Blocks.GLASS_PANE.defaultBlockState();
        };
    }

    private static BlockState roofState(BuildingArchitecturePlan.Style style) {
        return switch (style.roofMaterial()) {
            case RED -> Blocks.RED_TERRACOTTA.defaultBlockState();
            case BROWN -> Blocks.BROWN_TERRACOTTA.defaultBlockState();
            case ORANGE -> Blocks.ORANGE_TERRACOTTA.defaultBlockState();
            case GRAY -> Blocks.GRAY_CONCRETE.defaultBlockState();
            case GREEN -> Blocks.GREEN_TERRACOTTA.defaultBlockState();
            case BLUE -> Blocks.BLUE_TERRACOTTA.defaultBlockState();
            case BLACK -> Blocks.BLACK_CONCRETE.defaultBlockState();
            case METAL -> Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
            case DEFAULT -> style.roof() == BuildingArchitecturePlan.Roof.FLAT
                ? Blocks.STONE_BRICK_SLAB.defaultBlockState() : Blocks.BRICKS.defaultBlockState();
        };
    }

    private static boolean isSafeGreenSurface(BlockState state) {
        if (state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES)
                || state.is(BlockTags.SMALL_FLOWERS) || state.is(BlockTags.TALL_FLOWERS)
                || state.is(BlockTags.SAPLINGS)) return false;
        return state.is(Blocks.DIRT) || state.is(Blocks.COARSE_DIRT)
            || state.is(Blocks.ROOTED_DIRT) || state.is(Blocks.PODZOL)
            || state.is(Blocks.MYCELIUM) || state.is(Blocks.MOSS_BLOCK)
            || state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.MUD);
    }

    private static Direction doorFacing(int boundaryMask) {
        if ((boundaryMask & ChunkBuildingBoundaryPlan.SOUTH) != 0) return Direction.SOUTH;
        if ((boundaryMask & ChunkBuildingBoundaryPlan.NORTH) != 0) return Direction.NORTH;
        if ((boundaryMask & ChunkBuildingBoundaryPlan.EAST) != 0) return Direction.EAST;
        return Direction.WEST;
    }
}
