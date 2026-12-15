package ru.citygrid.map;

public final class MikhaylovskMapTransformSelfTest {
    public static void main(String[] args) {
        var origin = MikhaylovskMapTransform.toWorld(0, 0, 120, -64);
        check(origin.x() == 120 && origin.z() == -64, "projection centre must equal world spawn");
        var eastSouth = MikhaylovskMapTransform.toWorld(10, 20, 120, -64);
        check(eastSouth.x() == 140 && eastSouth.z() == -24, "source coordinates must be doubled and translated");
        var westNorth = MikhaylovskMapTransform.toWorld(-10, -20, 120, -64);
        check(westNorth.x() == 100 && westNorth.z() == -104, "negative coordinates must retain orientation");
        check(MikhaylovskMapTransform.scaleDistance(12.5) == 25.0, "distances must use 1 block/metre");
        System.out.println("MikhaylovskMapTransformSelfTest: OK");
    }
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
