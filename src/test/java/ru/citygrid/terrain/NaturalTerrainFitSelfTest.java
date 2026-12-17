package ru.citygrid.terrain;

public final class NaturalTerrainFitSelfTest {
    public static void main(String[] args) {
        NaturalTerrainFit flat = NaturalTerrainFit.sampleFootprint((x, z) -> 82,
                -16, -16, 16, 16, 4);
        check(flat.anchorY() == 82, "flat anchor");
        check(flat.relief() == 0, "flat relief");
        check(flat.sampleCount() == 25, "flat sample count");

        // Synthetic Tectonic-like uneven terrain: one deep ravine and a gradual slope.
        NaturalTerrainFit uneven = NaturalTerrainFit.sampleFootprint((x, z) ->
                        (x == 0 && z == 0) ? 38 : 80 + Math.floorDiv(x + z, 16),
                -16, -16, 32, 32, 8);
        check(uneven.anchorY() >= 78 && uneven.anchorY() <= 82,
                "median should resist one extreme ravine column");
        check(uneven.minY() == 38, "minimum natural surface retained");
        check(uneven.maxY() >= 80, "maximum natural surface retained");
        check(!uneven.isNearlyLevel(8), "uneven footprint must be flagged");

        NaturalTerrainFit negative = NaturalTerrainFit.sampleFootprint((x, z) -> 64 + x - z,
                -9, -7, 9, 7, 3);
        check(negative.sampleCount() > 0, "negative-coordinate footprint samples");
        System.out.println("NaturalTerrainFit PASS: median anchoring, rugged terrain diagnostics, negative coordinates");
    }

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }
}
