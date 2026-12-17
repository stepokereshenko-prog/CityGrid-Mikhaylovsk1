package ru.citygrid.planner;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Terrain analysis seam for the future Forge worldgen adapter.
 * HeightSampler must return the first solid surface Y at a world X/Z coordinate.
 * This class does not edit terrain; it produces a safe build/terracing assessment.
 */
public final class TerrainAdapter {
    @FunctionalInterface
    public interface HeightSampler {
        int surfaceY(int worldX, int worldZ);
    }

    public enum Status { FLAT_READY, TERRACE_RECOMMENDED, REJECT_TOO_STEEP }

    public record Sample(int x, int z, int surfaceY) {}
    public record Assessment(int lotId, Status status, int targetY, int minY, int maxY,
                             double meanY, int relief, int sampleCount,
                             List<Sample> samples, List<GradeCell> gradeCells) {
        public Assessment {
            samples = List.copyOf(samples);
            gradeCells = List.copyOf(gradeCells);
        }
        public boolean buildable() { return status != Status.REJECT_TOO_STEEP; }
    }
    public record GradeCell(int x, int z, int sampledY, int targetY, int delta,
                            String operation) {}

    private TerrainAdapter() {}

    /** Sample a 5x5 grid, choose a robust median foundation level and classify relief. */
    public static Assessment assess(Lot lot, HeightSampler sampler) {
        return assess(lot, sampler, 5, 6, 14);
    }

    public static Assessment assess(Lot lot, HeightSampler sampler, int gridPoints,
                                    int flatReliefLimit, int terraceReliefLimit) {
        if (gridPoints < 2) throw new IllegalArgumentException("gridPoints must be >= 2");
        if (flatReliefLimit < 0 || terraceReliefLimit < flatReliefLimit)
            throw new IllegalArgumentException("Invalid relief limits");
        List<Sample> samples = new ArrayList<>();
        List<Integer> heights = new ArrayList<>();
        long total = 0;
        for (int ix = 0; ix < gridPoints; ix++) {
            int x = interpolate(lot.minX(), lot.maxX() - 1, ix, gridPoints - 1);
            for (int iz = 0; iz < gridPoints; iz++) {
                int z = interpolate(lot.minZ(), lot.maxZ() - 1, iz, gridPoints - 1);
                int y = sampler.surfaceY(x, z);
                samples.add(new Sample(x, z, y));
                heights.add(y);
                total += y;
            }
        }
        heights.sort(Comparator.naturalOrder());
        int min = heights.get(0);
        int max = heights.get(heights.size() - 1);
        int median = heights.get(heights.size() / 2);
        int relief = max - min;
        Status status = relief <= flatReliefLimit ? Status.FLAT_READY
                : relief <= terraceReliefLimit ? Status.TERRACE_RECOMMENDED
                : Status.REJECT_TOO_STEEP;
        List<GradeCell> cells = new ArrayList<>();
        if (status != Status.REJECT_TOO_STEEP) {
            for (Sample sample : samples) {
                int delta = median - sample.surfaceY();
                String operation = delta > 0 ? "FILL" : delta < 0 ? "CUT" : "LEVEL";
                cells.add(new GradeCell(sample.x(), sample.z(), sample.surfaceY(), median, delta, operation));
            }
        }
        return new Assessment(lot.id(), status, median, min, max,
                total / (double) samples.size(), relief, samples.size(), samples, cells);
    }

    private static int interpolate(int start, int end, int step, int steps) {
        return start + (int) Math.round((end - start) * (step / (double) steps));
    }
}
