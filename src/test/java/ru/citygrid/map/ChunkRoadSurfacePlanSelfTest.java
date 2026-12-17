package ru.citygrid.map;

import java.util.List;
import java.util.Map;

public final class ChunkRoadSurfacePlanSelfTest {
    public static void main(String[] args) {
        var residential = feature(0, "residential", List.of(p(-8, 8), p(24, 8)), Map.of("highway", "residential"));
        var footway = feature(1, "footway", List.of(p(8, 0), p(8, 16)), Map.of("highway", "footway"));
        var index = new ChunkFeatureIndex(256,
            Map.of(ChunkFeatureIndex.packRegion(-1, 0), new int[]{0}, ChunkFeatureIndex.packRegion(0, 0), new int[]{0, 1}),
            List.of(residential, footway));
        var plan = ChunkRoadSurfacePlan.build(index, 0, 0);
        check(plan.coveredCells() > 0, "road raster covers cells");
        check(plan.roadClassAt(8, 8) == ChunkRoadSurfacePlan.RoadClass.RESIDENTIAL,
            "higher priority residential road wins crossing");
        check(plan.roadClassAt(0, 8) == ChunkRoadSurfacePlan.RoadClass.RESIDENTIAL,
            "cross-boundary road rasterizes at chunk edge");
        check(plan.widthBlocksAt(8, 4) > 0 && plan.widthBlocksAt(8, 4) < plan.widthBlocksAt(4, 8),
            "footway narrower than residential street");
        check(plan.sourceFeatureIndexAt(8, 8) == 0, "source OSM feature retained");
        check(plan.isJunctionCell(8, 8), "crossing of distinct OSM ways marked as junction");
        check(plan.junctionCells() > 0, "junction cell count available");
        check(ChunkRoadSurfacePlan.RoadClass.fromHighway("secondary").defaultWidthMetres() >
            ChunkRoadSurfacePlan.RoadClass.fromHighway("service").defaultWidthMetres(), "road classes have distinct widths");
        var exactScale = ChunkRoadSurfacePlan.build(index, 0, 0, 1.0);
        check(exactScale.widthBlocksAt(8, 8) >= plan.widthBlocksAt(8, 8),
            "exact 1:1 profile must convert OSM road widths at one block per metre");
        var negative = ChunkRoadSurfacePlan.build(index, -1, 0);
        check(negative.coveredCells() > 0, "negative chunk coordinates supported");
        var remoteRoad = feature(0, "residential", List.of(p(17, 0), p(17, 48)), Map.of("highway", "residential"));
        var remoteIndex = new ChunkFeatureIndex(256,
            Map.of(ChunkFeatureIndex.packRegion(0, 0), new int[]{0}), List.of(remoteRoad));
        var remote = ChunkRoadSurfacePlan.build(remoteIndex, 1, 1);
        check(remote.roadClassAt(1, 4) == ChunkRoadSurfacePlan.RoadClass.RESIDENTIAL,
            "world coordinates must be converted to local cells in non-origin chunks");
        System.out.println("ChunkRoadSurfacePlanSelfTest PASS; covered=" + plan.coveredCells()
            + ", non-origin chunk rasterization=PASS");
    }

    private static ChunkFeatureIndex.Feature feature(int id, String highway,
            List<ChunkFeatureIndex.Point> geometry, Map<String, String> tags) {
        double minX = geometry.stream().mapToDouble(ChunkFeatureIndex.Point::x).min().orElseThrow();
        double maxX = geometry.stream().mapToDouble(ChunkFeatureIndex.Point::x).max().orElseThrow();
        double minZ = geometry.stream().mapToDouble(ChunkFeatureIndex.Point::z).min().orElseThrow();
        double maxZ = geometry.stream().mapToDouble(ChunkFeatureIndex.Point::z).max().orElseThrow();
        return new ChunkFeatureIndex.Feature(id, "way", Integer.toString(id), "road", null, tags, geometry,
            false, new ChunkFeatureIndex.Bounds(minX, minZ, maxX, maxZ));
    }
    private static ChunkFeatureIndex.Point p(double x, double z) { return new ChunkFeatureIndex.Point(x, z); }
    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
