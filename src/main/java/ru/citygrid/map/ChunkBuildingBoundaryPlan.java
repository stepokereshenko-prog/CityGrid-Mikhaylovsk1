package ru.citygrid.map;

/**
 * Determines whether each building cell is on the true OSM footprint boundary.
 * Neighbouring plans are built from the immutable OSM index only; no Minecraft
 * chunks are requested or loaded. This keeps multi-chunk buildings continuous.
 */
public final class ChunkBuildingBoundaryPlan {
    private final ChunkBuildingFootprintPlan current;
    private final ChunkBuildingFootprintPlan west;
    private final ChunkBuildingFootprintPlan east;
    private final ChunkBuildingFootprintPlan north;
    private final ChunkBuildingFootprintPlan south;

    private ChunkBuildingBoundaryPlan(ChunkBuildingFootprintPlan current,
                                      ChunkBuildingFootprintPlan west,
                                      ChunkBuildingFootprintPlan east,
                                      ChunkBuildingFootprintPlan north,
                                      ChunkBuildingFootprintPlan south) {
        this.current = current;
        this.west = west;
        this.east = east;
        this.north = north;
        this.south = south;
    }

    public static ChunkBuildingBoundaryPlan build(ChunkFeatureIndex index, int chunkX, int chunkZ) {
        return new ChunkBuildingBoundaryPlan(
            ChunkBuildingFootprintPlan.build(index, chunkX, chunkZ),
            ChunkBuildingFootprintPlan.build(index, chunkX - 1, chunkZ),
            ChunkBuildingFootprintPlan.build(index, chunkX + 1, chunkZ),
            ChunkBuildingFootprintPlan.build(index, chunkX, chunkZ - 1),
            ChunkBuildingFootprintPlan.build(index, chunkX, chunkZ + 1));
    }

    public static final int WEST = 1;
    public static final int EAST = 2;
    public static final int NORTH = 4;
    public static final int SOUTH = 8;

    /** Bit mask of exterior sides for this building cell. */
    public int boundaryMask(int x, int z, int featureIndex) {
        if (x < 0 || x > 15 || z < 0 || z > 15) {
            throw new IndexOutOfBoundsException("local coordinates must be 0..15");
        }
        int left = x > 0 ? current.sourceFeatureIndexAt(x - 1, z) : west.sourceFeatureIndexAt(15, z);
        int right = x < 15 ? current.sourceFeatureIndexAt(x + 1, z) : east.sourceFeatureIndexAt(0, z);
        int up = z > 0 ? current.sourceFeatureIndexAt(x, z - 1) : north.sourceFeatureIndexAt(x, 15);
        int down = z < 15 ? current.sourceFeatureIndexAt(x, z + 1) : south.sourceFeatureIndexAt(x, 0);
        int mask = 0;
        if (left != featureIndex) mask |= WEST;
        if (right != featureIndex) mask |= EAST;
        if (up != featureIndex) mask |= NORTH;
        if (down != featureIndex) mask |= SOUTH;
        return mask;
    }

    public boolean isBoundary(int x, int z, int featureIndex) {
        return boundaryMask(x, z, featureIndex) != 0;
    }

    public ChunkBuildingFootprintPlan current() { return current; }
}
