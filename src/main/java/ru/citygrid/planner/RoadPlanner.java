package ru.citygrid.planner;

import java.util.ArrayList;
import java.util.List;

/** Creates rectangular road corridors from the city's block/road grid, keeping the civic plaza clear. */
public final class RoadPlanner {
    public record RoadRect(int id, int minX, int minZ, int maxX, int maxZ, String kind) {
        public int width() { return maxX - minX; }
        public int depth() { return maxZ - minZ; }
    }

    private RoadPlanner() {}

    public static List<RoadRect> create(CityPlan city) {
        List<RoadRect> roads = new ArrayList<>();
        int half = city.citySize() / 2;
        int minX = city.centerX() - half;
        int minZ = city.centerZ() - half;
        int maxX = minX + city.citySize();
        int maxZ = minZ + city.citySize();
        int period = city.blockSize() + city.roadWidth();
        int firstX = Math.floorDiv(minX - city.centerX(), period) * period + city.centerX();
        int firstZ = Math.floorDiv(minZ - city.centerZ(), period) * period + city.centerZ();
        int px0 = city.centerX() - city.plazaSize() / 2;
        int pz0 = city.centerZ() - city.plazaSize() / 2;
        int px1 = px0 + city.plazaSize();
        int pz1 = pz0 + city.plazaSize();
        int id = 0;

        for (int x = firstX; x < maxX; x += period) {
            int x0 = Math.max(minX, x);
            int x1 = Math.min(maxX, x + city.roadWidth());
            if (x1 > x0) {
                for (int[] r : subtract(x0, minZ, x1, maxZ, px0, pz0, px1, pz1))
                    roads.add(new RoadRect(id++, r[0], r[1], r[2], r[3], "north_south"));
            }
        }
        for (int z = firstZ; z < maxZ; z += period) {
            int z0 = Math.max(minZ, z);
            int z1 = Math.min(maxZ, z + city.roadWidth());
            if (z1 > z0) {
                for (int[] r : subtract(minX, z0, maxX, z1, px0, pz0, px1, pz1))
                    roads.add(new RoadRect(id++, r[0], r[1], r[2], r[3], "east_west"));
            }
        }
        return List.copyOf(roads);
    }

    /** Rectangle subtraction returns up to four non-overlapping rectangles. */
    private static List<int[]> subtract(int ax0, int az0, int ax1, int az1,
                                        int bx0, int bz0, int bx1, int bz1) {
        if (ax0 >= bx1 || ax1 <= bx0 || az0 >= bz1 || az1 <= bz0)
            return List.of(new int[]{ax0, az0, ax1, az1});
        List<int[]> out = new ArrayList<>(4);
        addIfValid(out, ax0, az0, ax1, Math.min(az1, bz0));
        addIfValid(out, ax0, Math.max(az0, bz1), ax1, az1);
        int midZ0 = Math.max(az0, bz0);
        int midZ1 = Math.min(az1, bz1);
        addIfValid(out, ax0, midZ0, Math.min(ax1, bx0), midZ1);
        addIfValid(out, Math.max(ax0, bx1), midZ0, ax1, midZ1);
        return out;
    }

    private static void addIfValid(List<int[]> out, int x0, int z0, int x1, int z1) {
        if (x1 > x0 && z1 > z0) out.add(new int[]{x0, z0, x1, z1});
    }
}
