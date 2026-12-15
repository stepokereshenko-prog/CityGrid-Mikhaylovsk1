package ru.citygrid.map;

import java.util.List;
import java.util.Map;

public final class ChunkBuildingBoundaryPlanSelfTest {
    public static void main(String[] args) {
        var points = List.of(
            new ChunkFeatureIndex.Point(14.0, 5.0),
            new ChunkFeatureIndex.Point(18.0, 5.0),
            new ChunkFeatureIndex.Point(18.0, 10.0),
            new ChunkFeatureIndex.Point(14.0, 10.0),
            new ChunkFeatureIndex.Point(14.0, 5.0));
        var feature = new ChunkFeatureIndex.Feature(0, "way", "1", "building", "test",
            Map.of("building", "house", "building:levels", "2"), points, true,
            new ChunkFeatureIndex.Bounds(14.0, 5.0, 18.0, 10.0));
        var index = new ChunkFeatureIndex(256,
            Map.of(ChunkFeatureIndex.packRegion(0, 0), new int[]{0}), List.of(feature));

        var westChunk = ChunkBuildingBoundaryPlan.build(index, 0, 0);
        if (westChunk.isBoundary(15, 7, 0)) {
            throw new AssertionError("building boundary must continue into the eastern chunk");
        }
        if (!westChunk.isBoundary(14, 7, 0)) {
            throw new AssertionError("west exterior wall must remain a boundary");
        }
        var eastChunk = ChunkBuildingBoundaryPlan.build(index, 1, 0);
        if (eastChunk.isBoundary(0, 7, 0)) {
            throw new AssertionError("building boundary must continue into the western chunk");
        }
        if (!eastChunk.isBoundary(3, 7, 0)) {
            throw new AssertionError("east exterior wall must remain a boundary");
        }
        System.out.println("ChunkBuildingBoundaryPlanSelfTest PASS; cross-chunk footprint continuity");
    }
}
