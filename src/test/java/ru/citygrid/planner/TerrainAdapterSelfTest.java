package ru.citygrid.planner;

public final class TerrainAdapterSelfTest {
    public static void main(String[] args) {
        Lot lot = new Lot(1, 0, 0, 64, 64, DistrictType.RESIDENTIAL, 0, 1L);
        var flat = TerrainAdapter.assess(lot, (x, z) -> 70 + (x % 3));
        if (flat.status() != TerrainAdapter.Status.FLAT_READY)
            throw new AssertionError("Gentle terrain should be flat-ready: " + flat.status());
        if (flat.targetY() < flat.minY() || flat.targetY() > flat.maxY())
            throw new AssertionError("Median target outside sampled range");
        if (flat.gradeCells().size() != 25)
            throw new AssertionError("Expected 25 grading cells");

        var terrace = TerrainAdapter.assess(lot, (x, z) -> 60 + x / 8);
        if (terrace.status() != TerrainAdapter.Status.TERRACE_RECOMMENDED)
            throw new AssertionError("Moderate slope should recommend terracing: " + terrace.status());

        var steep = TerrainAdapter.assess(lot, (x, z) -> 40 + x / 2);
        if (steep.status() != TerrainAdapter.Status.REJECT_TOO_STEEP)
            throw new AssertionError("Steep terrain must be rejected: " + steep.status());
        if (!steep.gradeCells().isEmpty())
            throw new AssertionError("Rejected terrain must not emit a grading plan");
        if (!SbmYardPlanner.greenCourtyard(lot, steep).isEmpty())
            throw new AssertionError("Courtyard must not be planned on rejected terrain");
        var terrainAwareYard = SbmYardPlanner.greenCourtyard(lot, flat);
        if (terrainAwareYard.isEmpty() || terrainAwareYard.stream().anyMatch(p -> p.y() != flat.targetY()))
            throw new AssertionError("Terrain-aware courtyard must use the assessed foundation level");
        System.out.println("TerrainAdapterSelfTest: PASS; flat=" + flat.relief()
                + "; terrace=" + terrace.relief() + "; steep=" + steep.relief());
    }
}
