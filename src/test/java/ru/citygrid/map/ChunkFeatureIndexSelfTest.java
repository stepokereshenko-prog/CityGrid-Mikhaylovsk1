package ru.citygrid.map;

import java.util.List;
import java.util.Map;

public final class ChunkFeatureIndexSelfTest {
    public static void main(String[] args) {
        var road = feature(0, "road", -257, -1, -240, 2);
        var house = feature(1, "building", 0, 0, 8, 8);
        var far = feature(2, "building", 260, 260, 270, 270);
        Map<Long, int[]> regions = Map.of(
            ChunkFeatureIndex.packRegion(-2, -1), new int[]{0},
            ChunkFeatureIndex.packRegion(-1, -1), new int[]{0},
            ChunkFeatureIndex.packRegion(0, 0), new int[]{1},
            ChunkFeatureIndex.packRegion(1, 1), new int[]{2}
        );
        ChunkFeatureIndex index = new ChunkFeatureIndex(256, regions, List.of(road, house, far));
        check(index.query(-256, -16, -241, 15).size() == 1, "negative region / boundary query");
        check(index.query(0, 0, 15, 15).size() == 1, "positive query");
        check(index.query(-260, -16, 15, 15).size() == 2, "cross-zero query");
        check(index.query(16, 16, 31, 31).isEmpty(), "empty chunk");
        check(index.query(256, 256, 287, 287).size() == 1, "positive distant region");
        check(index.queryChunk(-16, -1).size() == 1, "chunk coordinate conversion");
        System.out.println("ChunkFeatureIndexSelfTest PASS");
    }

    private static ChunkFeatureIndex.Feature feature(int index, String kind,
            double x0, double z0, double x1, double z1) {
        return new ChunkFeatureIndex.Feature(index, "way", Integer.toString(index), kind,
            null, Map.of(), List.of(new ChunkFeatureIndex.Point(x0, z0),
            new ChunkFeatureIndex.Point(x1, z1)), false,
            new ChunkFeatureIndex.Bounds(x0, z0, x1, z1));
    }

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
    }
}
