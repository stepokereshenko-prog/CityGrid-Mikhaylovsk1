package ru.citygrid.map;

import java.util.List;
import java.util.Map;

public final class ChunkExactCityPlanSelfTest {
    public static void main(String[] args) {
        var road = feature(0, "road", List.of(p(0, 8), p(16, 8)), Map.of("highway", "residential"), false);
        var green = feature(1, "green_area", List.of(p(1, 1), p(7, 1), p(7, 7), p(1, 7), p(1, 1)), Map.of(), true);
        var water = feature(2, "water", List.of(p(9, 9), p(15, 9), p(15, 15), p(9, 15), p(9, 9)), Map.of(), true);
        var building = feature(3, "building", List.of(p(2, 2), p(6, 2), p(6, 6), p(2, 6), p(2, 2)), Map.of("building", "house"), true);
        var features = List.of(road, green, water, building);
        var indices = new java.util.HashMap<Long, int[]>();
        indices.put(ChunkFeatureIndex.packRegion(0, 0), new int[]{0, 1, 2, 3});
        var index = new ChunkFeatureIndex(256, indices, features);
        var plan = ChunkExactCityPlan.build(index, 0, 0, 1.0);
        check(plan.roads().coveredCells() > 0, "road plan is included");
        check(plan.greenAt(3, 3), "green polygon rasterized");
        check(plan.waterAt(11, 11), "water polygon rasterized");
        check(plan.buildings().occupied(3, 3), "building footprint plan is included");
        check(plan.greenCells() > 0 && plan.waterCells() > 0, "green and water cell counts available");
        System.out.println("ChunkExactCityPlanSelfTest PASS; road/building/green/water layers combined");
    }

    private static ChunkFeatureIndex.Feature feature(int id, String kind, List<ChunkFeatureIndex.Point> geometry,
                                                      Map<String, String> tags, boolean closed) {
        double minX = geometry.stream().mapToDouble(ChunkFeatureIndex.Point::x).min().orElseThrow();
        double maxX = geometry.stream().mapToDouble(ChunkFeatureIndex.Point::x).max().orElseThrow();
        double minZ = geometry.stream().mapToDouble(ChunkFeatureIndex.Point::z).min().orElseThrow();
        double maxZ = geometry.stream().mapToDouble(ChunkFeatureIndex.Point::z).max().orElseThrow();
        return new ChunkFeatureIndex.Feature(id, "way", Integer.toString(id), kind, null, tags, geometry,
            closed, new ChunkFeatureIndex.Bounds(minX, minZ, maxX, maxZ));
    }
    private static ChunkFeatureIndex.Point p(double x, double z) { return new ChunkFeatureIndex.Point(x, z); }
    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
