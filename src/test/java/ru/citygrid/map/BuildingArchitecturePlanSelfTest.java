package ru.citygrid.map;

import java.util.List;
import java.util.Map;

public final class BuildingArchitecturePlanSelfTest {
    public static void main(String[] args) {
        var rectangle = List.of(
            new ChunkFeatureIndex.Point(0, 0),
            new ChunkFeatureIndex.Point(10, 0),
            new ChunkFeatureIndex.Point(10, 6),
            new ChunkFeatureIndex.Point(0, 6),
            new ChunkFeatureIndex.Point(0, 0));
        var house = feature(0, "1", Map.of("building", "house", "building:levels", "2"), rectangle);
        var houseStyle = BuildingArchitecturePlan.from(house);
        check(houseStyle.facade() == BuildingArchitecturePlan.Facade.RESIDENTIAL, "house facade");
        check(houseStyle.roof() == BuildingArchitecturePlan.Roof.GABLED, "house roof fallback");
        check(houseStyle.levels() == 2 && houseStyle.windows(), "house levels/windows");
        check(isBoundaryCell(rectangle, houseStyle.doorX(), houseStyle.doorZ()), "stable entrance anchor from longest edge");
        check(houseStyle.roofRiseAt(5, 3, house.bounds()) == 2, "gable ridge rises at centre");
        check(houseStyle.roofRiseAt(5, 0, house.bounds()) == 0, "gable eaves remain low");

        var shop = feature(1, "2", Map.of("building", "yes", "shop", "supermarket"), rectangle);
        var shopStyle = BuildingArchitecturePlan.from(shop);
        check(shopStyle.facade() == BuildingArchitecturePlan.Facade.COMMERCIAL, "shop facade");
        check(shopStyle.roof() == BuildingArchitecturePlan.Roof.FLAT, "commercial flat roof fallback");
        check(shopStyle.levels() == 2, "commercial default levels");
        var taggedShop = feature(6, "7", Map.of("building", "yes", "shop", "convenience", "building:levels", "4"), rectangle);
        check(BuildingArchitecturePlan.from(taggedShop).levels() == 4, "explicit shop levels override semantic fallback");
        var publicBuilding = feature(7, "8", Map.of("building", "yes", "amenity", "school"), rectangle);
        check(BuildingArchitecturePlan.from(publicBuilding).levels() == 2, "public building semantic default levels");

        var school = feature(2, "3", Map.of("building", "school", "roof:shape", "hipped"), rectangle);
        var schoolStyle = BuildingArchitecturePlan.from(school);
        check(schoolStyle.facade() == BuildingArchitecturePlan.Facade.PUBLIC, "school facade");
        check(schoolStyle.roof() == BuildingArchitecturePlan.Roof.HIPPED, "explicit hipped roof");

        var brick = feature(3, "4", Map.of("building", "yes", "building:material", "brick"), rectangle);
        check(BuildingArchitecturePlan.from(brick).wallMaterial() == BuildingArchitecturePlan.WallMaterial.BRICK,
            "explicit brick wall material");

        var garage = feature(4, "5", Map.of("building", "garages"), rectangle);
        check(!BuildingArchitecturePlan.from(garage).windows(), "garage has no window pattern");

        List<ChunkFeatureIndex.Point> diagonal = List.of(
            new ChunkFeatureIndex.Point(0, 0), new ChunkFeatureIndex.Point(8, 4),
            new ChunkFeatureIndex.Point(6, 8), new ChunkFeatureIndex.Point(-2, 4),
            new ChunkFeatureIndex.Point(0, 0));
        var rotated = feature(5, "6", Map.of("building", "house"), diagonal);
        var rotatedStyle = BuildingArchitecturePlan.from(rotated);
        check(isBoundaryCell(diagonal, rotatedStyle.doorX(), rotatedStyle.doorZ()),
            "diagonal footprint door snaps to an interior boundary cell");

        System.out.println("BuildingArchitecturePlanSelfTest PASS");
    }

    private static ChunkFeatureIndex.Feature feature(int index, String id, Map<String, String> tags,
                                                      List<ChunkFeatureIndex.Point> geometry) {
        return new ChunkFeatureIndex.Feature(index, "way", id, "building", null, tags, geometry, true,
            new ChunkFeatureIndex.Bounds(0, 0, 10, 6));
    }

    private static boolean isBoundaryCell(List<ChunkFeatureIndex.Point> polygon, int x, int z) {
        return inside(polygon, x + 0.5, z + 0.5)
            && (!inside(polygon, x - 0.5, z + 0.5)
                || !inside(polygon, x + 1.5, z + 0.5)
                || !inside(polygon, x + 0.5, z - 0.5)
                || !inside(polygon, x + 0.5, z + 1.5));
    }

    private static boolean inside(List<ChunkFeatureIndex.Point> polygon, double x, double z) {
        boolean result = false;
        for (int i = 0, j = polygon.size() - 1; i < polygon.size(); j = i++) {
            var a = polygon.get(i); var b = polygon.get(j);
            if ((a.z() > z) != (b.z() > z) && x < (b.x() - a.x()) * (z - a.z()) / (b.z() - a.z()) + a.x()) result = !result;
        }
        return result;
    }

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
    }
}
