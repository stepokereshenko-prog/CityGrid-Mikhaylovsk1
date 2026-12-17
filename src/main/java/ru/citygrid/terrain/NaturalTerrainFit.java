package ru.citygrid.terrain;

import java.util.Arrays;
import java.util.Objects;
import java.util.function.IntBinaryOperator;

/**
 * Samples the already-generated Overworld surface (including terrain produced by
 * Terralith/Tectonic) to find a stable placement elevation for a city footprint.
 * It never writes blocks or changes the underlying terrain.
 */
public final class NaturalTerrainFit {
    private final int anchorY;
    private final int minY;
    private final int maxY;
    private final int sampleCount;

    private NaturalTerrainFit(int anchorY, int minY, int maxY, int sampleCount) {
        this.anchorY = anchorY;
        this.minY = minY;
        this.maxY = maxY;
        this.sampleCount = sampleCount;
    }

    /**
     * Samples a rectangular footprint at a regular interval. The median is used
     * as the anchor so a single hill, ravine, or tree-covered column cannot move
     * the entire building vertically.
     *
     * @param surfaceY function returning the natural WORLD_SURFACE height at x,z
     * @param minBlockX minimum world X (inclusive)
     * @param minBlockZ minimum world Z (inclusive)
     * @param width footprint width in blocks, must be positive
     * @param depth footprint depth in blocks, must be positive
     * @param stride sampling interval in blocks, must be positive
     */
    public static NaturalTerrainFit sampleFootprint(IntBinaryOperator surfaceY,
                                                     int minBlockX, int minBlockZ,
                                                     int width, int depth, int stride) {
        Objects.requireNonNull(surfaceY, "surfaceY");
        if (width <= 0 || depth <= 0 || stride <= 0)
            throw new IllegalArgumentException("Footprint dimensions and stride must be positive");

        int samplesX = ((width - 1 + stride - 1) / stride) + 1;
        int samplesZ = ((depth - 1 + stride - 1) / stride) + 1;
        int capacity = Math.multiplyExact(samplesX, samplesZ);
        int[] values = new int[capacity];
        int count = 0;
        int maxX = Math.addExact(minBlockX, width - 1);
        int maxZ = Math.addExact(minBlockZ, depth - 1);
        for (int z = minBlockZ; z <= maxZ; z = nextOrEnd(z, stride, maxZ)) {
            for (int x = minBlockX; x <= maxX; x = nextOrEnd(x, stride, maxX)) {
                values[count++] = surfaceY.applyAsInt(x, z);
                if (x == maxX) break;
            }
            if (z == maxZ) break;
        }
        Arrays.sort(values, 0, count);
        int median = count % 2 == 1 ? values[count / 2]
                : (int) Math.floorDiv((long) values[count / 2 - 1] + values[count / 2], 2L);
        return new NaturalTerrainFit(median, values[0], values[count - 1], count);
    }

    private static int nextOrEnd(int current, int stride, int end) {
        long next = (long) current + stride;
        return next >= end ? end : (int) next;
    }

    /** Median natural surface elevation for the footprint. */
    public int anchorY() { return anchorY; }
    public int minY() { return minY; }
    public int maxY() { return maxY; }
    public int relief() { return maxY - minY; }
    public int sampleCount() { return sampleCount; }

    /** A simple placement diagnostic; it does not imply terrain modification. */
    public boolean isNearlyLevel(int maximumRelief) {
        if (maximumRelief < 0) throw new IllegalArgumentException("maximumRelief must be non-negative");
        return relief() <= maximumRelief;
    }
}
