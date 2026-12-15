package ru.citygrid.map;

import java.util.List;
import java.util.Map;

public final class ChunkMultipolygonSelfTest {
    public static void main(String[] args) {
        List<ChunkFeatureIndex.Point> outer = ring(2, 2, 14, 14);
        List<ChunkFeatureIndex.Point> hole = ring(6, 6, 10, 10);
        List<ChunkFeatureIndex.Point> annex = ring(20, 2, 24, 6);
        var feature = new ChunkFeatureIndex.Feature(0, "relation", "42", "building", "school",
            Map.of("building", "school"), outer, true,
            new ChunkFeatureIndex.Bounds(2, 2, 24, 14), List.of(outer, annex), List.of(hole));
        var index = new ChunkFeatureIndex(256,
            Map.of(ChunkFeatureIndex.packRegion(0, 0), new int[]{0}), List.of(feature));

        var firstChunk = ChunkBuildingFootprintPlan.build(index, 0, 0);
        check(firstChunk.occupied(4, 4), "outer shell is retained");
        check(!firstChunk.occupied(8, 8), "inner courtyard remains empty");
        check(firstChunk.occupied(12, 12), "outer shell beyond courtyard is retained");
        var secondChunk = ChunkBuildingFootprintPlan.build(index, 1, 0);
        check(secondChunk.occupied(4, 4), "second outer ring is rasterized");

        var clipped = ChunkFeatureGeometry.queryChunk(index, 0, 0).get(0);
        check(clipped.paths().stream().anyMatch(ChunkFeatureGeometry.Path::hole), "inner ring is marked as a hole");
        check(clipped.paths().stream().filter(path -> !path.hole()).count() == 1, "outer ring retained");
        System.out.println("ChunkMultipolygonSelfTest PASS; outer rings and courtyard holes");
    }

    private static List<ChunkFeatureIndex.Point> ring(double x0, double z0, double x1, double z1) {
        return List.of(new ChunkFeatureIndex.Point(x0, z0), new ChunkFeatureIndex.Point(x1, z0),
            new ChunkFeatureIndex.Point(x1, z1), new ChunkFeatureIndex.Point(x0, z1),
            new ChunkFeatureIndex.Point(x0, z0));
    }

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
    }
}
