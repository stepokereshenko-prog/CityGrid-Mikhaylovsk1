package ru.citygrid.planner;

public final class RoadPlannerSelfTest {
    public static void main(String[] args) {
        CityPlan city = CityPlanner.create(42L, 0, 0, CityPlanner.Config.defaultCity());
        var roads = RoadPlanner.create(city);
        if (roads.size() < 20) throw new AssertionError("Expected a connected grid of road corridors");
        int half = city.citySize() / 2;
        int min = -half, max = half;
        int p0 = -city.plazaSize() / 2, p1 = p0 + city.plazaSize();
        for (var r : roads) {
            if (r.minX() < min || r.minZ() < min || r.maxX() > max || r.maxZ() > max)
                throw new AssertionError("Road outside city bounds: " + r);
            boolean overlapsPlaza = r.minX() < p1 && r.maxX() > p0 && r.minZ() < p1 && r.maxZ() > p0;
            if (overlapsPlaza) throw new AssertionError("Road intrudes into central plaza: " + r);
            if (r.width() <= 0 || r.depth() <= 0) throw new AssertionError("Invalid road rectangle");
        }
        System.out.println("RoadPlannerSelfTest: PASS; corridors=" + roads.size());
    }
}
