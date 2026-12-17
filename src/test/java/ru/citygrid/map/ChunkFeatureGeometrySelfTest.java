package ru.citygrid.map;

import java.util.List;
import java.util.Map;

public final class ChunkFeatureGeometrySelfTest {
    public static void main(String[] args) {
        var road = feature(0, "road", false, List.of(p(-4, 8), p(8, 8), p(20, 8)));
        var house = feature(1, "building", true,
            List.of(p(12, 12), p(20, 12), p(20, 20), p(12, 20), p(12, 12)));
        var outside = feature(2, "road", false, List.of(p(40, 40), p(50, 50)));
        var index = new ChunkFeatureIndex(256, Map.of(ChunkFeatureIndex.packRegion(0, 0), new int[]{0, 1, 2},
                ChunkFeatureIndex.packRegion(-1, 0), new int[]{0}),
            List.of(road, house, outside));
        var clipped = ChunkFeatureGeometry.queryChunk(index, 0, 0);
        check(clipped.size() == 2, "only intersecting geometries retained");
        var roadPath = clipped.get(0).paths().get(0);
        check(!roadPath.closed() && roadPath.points().size() == 3, "road clipped to one continuous path");
        check(close(roadPath.points().get(0).x(), 0) && close(roadPath.points().get(2).x(), 16), "road endpoints clipped");
        var polygon = clipped.get(1).paths().get(0);
        check(polygon.closed() && polygon.points().size() >= 4, "building polygon remains closed");
        for (var point : polygon.points())
            check(point.x() >= -1e-7 && point.x() <= 16 + 1e-7 && point.z() >= -1e-7 && point.z() <= 16 + 1e-7,
                "polygon stays inside chunk bounds");
        var negative = ChunkFeatureGeometry.queryChunk(index, -1, 0);
        check(negative.size() == 1, "negative chunk clips cross-boundary road");
        System.out.println("ChunkFeatureGeometrySelfTest PASS");
    }
    private static ChunkFeatureIndex.Point p(double x, double z) { return new ChunkFeatureIndex.Point(x, z); }
    private static ChunkFeatureIndex.Feature feature(int id, String kind, boolean closed, List<ChunkFeatureIndex.Point> points) {
        double minX = points.stream().mapToDouble(ChunkFeatureIndex.Point::x).min().orElseThrow();
        double maxX = points.stream().mapToDouble(ChunkFeatureIndex.Point::x).max().orElseThrow();
        double minZ = points.stream().mapToDouble(ChunkFeatureIndex.Point::z).min().orElseThrow();
        double maxZ = points.stream().mapToDouble(ChunkFeatureIndex.Point::z).max().orElseThrow();
        return new ChunkFeatureIndex.Feature(id, "way", Integer.toString(id), kind, null, Map.of(), points, closed,
            new ChunkFeatureIndex.Bounds(minX, minZ, maxX, maxZ));
    }
    private static boolean close(double a, double b) { return Math.abs(a - b) < 1e-6; }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
