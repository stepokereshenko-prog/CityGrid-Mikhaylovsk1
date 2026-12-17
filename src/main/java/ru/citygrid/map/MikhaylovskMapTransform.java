package ru.citygrid.map;

/** Converts the imported 0.5-block-per-metre projection to the selected 1:1 world scale. */
public final class MikhaylovskMapTransform {
    public static final double SOURCE_BLOCKS_PER_METRE = 0.5;
    public static final double TARGET_BLOCKS_PER_METRE = 1.0;
    public static final double SCALE = TARGET_BLOCKS_PER_METRE / SOURCE_BLOCKS_PER_METRE;

    public record WorldPoint(double x, double z) { }

    private MikhaylovskMapTransform() { }

    /**
     * Places the centre of the imported city's bounding box at the Overworld spawn.
     * The source projection origin is not necessarily the centre of the city.
     */
    public static WorldPoint toWorld(double sourceX, double sourceZ, int spawnX, int spawnZ,
                                     double cityCenterX, double cityCenterZ) {
        return new WorldPoint(spawnX + (sourceX - cityCenterX) * SCALE,
            spawnZ + (sourceZ - cityCenterZ) * SCALE);
    }

    public static double scaleDistance(double sourceDistance) {
        return sourceDistance * SCALE;
    }
}
