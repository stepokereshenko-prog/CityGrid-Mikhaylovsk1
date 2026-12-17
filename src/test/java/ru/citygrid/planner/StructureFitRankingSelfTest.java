package ru.citygrid.planner;

public final class StructureFitRankingSelfTest {
    public static void main(String[] args) throws Exception {
        StructureCatalog catalog = StructureCatalog.loadDefault();
        Lot lot = new Lot(77, -40, 12, 72, 92, DistrictType.RESIDENTIAL, 0, 77L);
        var ranked = catalog.rankFits(lot, 0, 64);
        if (ranked.isEmpty()) throw new AssertionError("Expected residential structure fits");
        for (int i = 1; i < ranked.size(); i++) {
            var a = ranked.get(i - 1);
            var b = ranked.get(i);
            if (a.unusedLotArea() > b.unusedLotArea())
                throw new AssertionError("Fit ranking is not ordered by unused lot area");
        }
        for (var candidate : ranked) {
            if (!candidate.template().fits(lot, candidate.rotation(), 64))
                throw new AssertionError("Ranked candidate does not fit its lot");
            if (candidate.unusedLotArea() < 0)
                throw new AssertionError("Candidate exceeds lot area");
        }
        var repeated = catalog.rankFits(lot, 0, 64);
        if (!ranked.equals(repeated)) throw new AssertionError("Fit ranking must be deterministic");
        Lot tiny = new Lot(78, 0, 0, 3, 3, DistrictType.RESIDENTIAL, 0, 78L);
        if (!catalog.rankFits(tiny, 0, 64).isEmpty())
            throw new AssertionError("Oversized templates must not be forced into tiny lots");
        Lot garage = new Lot(79, 0, 0, 100, 100, DistrictType.GARAGE_STORAGE, 0, 79L);
        if (!catalog.rankFits(garage, 0, 64).isEmpty())
            throw new AssertionError("No complete garage NBT templates are catalogued");
        System.out.println("StructureFitRankingSelfTest: PASS; ranked=" + ranked.size()
                + "; best=" + ranked.get(0).template().structureId()
                + "; rotation=" + ranked.get(0).rotation());
    }
}
