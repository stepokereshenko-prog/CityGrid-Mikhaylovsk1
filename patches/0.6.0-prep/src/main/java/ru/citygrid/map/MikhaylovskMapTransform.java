package ru.citygrid.map;

/** Converts the imported 0.5-block-per-metre projection to the selected 1:1 world scale. */
public final class MikhaylovskMapTransform {
    public static final double SOURCE_BLOCKS_PER_METRE = 0.5;
    public static final double TARGET_BLOCKS_PER_METRE = 1.0;
    public static final double SCALE = TARGET_BLOCKS_PER_METRE / SOURCE_BLOCKS_PER_METRE;
    public record WorldPoint(double x, double z) { }
    private MikhaylovskMapTransform() { }

    /** Local projection origin is placed at the Overworld spawn block. */
    public static WorldPoint toWorld(double sourceX, double sourceZ, int spawnX, int spawnZ) {
        return new WorldPoint(spawnX + sourceX * SCALE, spawnZ + sourceZ * SCALE);
    }
    public static double scaleDistance(double sourceDistance) { return sourceDistance * SCALE; }
}
