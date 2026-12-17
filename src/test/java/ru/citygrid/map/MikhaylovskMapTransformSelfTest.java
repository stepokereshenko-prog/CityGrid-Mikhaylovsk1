package ru.citygrid.map;

public final class MikhaylovskMapTransformSelfTest {
    public static void main(String[] args) {
        var cityCenter = MikhaylovskMapTransform.toWorld(5, 10, 120, -64, 5, 10);
        check(cityCenter.x() == 120 && cityCenter.z() == -64, "city bounds centre must equal world spawn");

        var eastSouth = MikhaylovskMapTransform.toWorld(15, 30, 120, -64, 5, 10);
        check(eastSouth.x() == 140 && eastSouth.z() == -24,
            "source coordinates must be doubled relative to the city centre");

        var westNorth = MikhaylovskMapTransform.toWorld(-5, -10, 120, -64, 5, 10);
        check(westNorth.x() == 100 && westNorth.z() == -104,
            "negative coordinates must remain correctly oriented around the city centre");

        check(MikhaylovskMapTransform.scaleDistance(12.5) == 25.0,
            "distances must use the 1 block/metre target scale");
        System.out.println("MikhaylovskMapTransformSelfTest: OK");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
