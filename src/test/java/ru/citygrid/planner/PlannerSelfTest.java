package ru.citygrid.planner;

public final class PlannerSelfTest {
    public static void main(String[] args) throws Exception {
        CityPlanner.Config cfg = CityPlanner.Config.defaultCity();
        CityPlan a = CityPlanner.create(42L, 0, 0, cfg);
        CityPlan b = CityPlanner.create(42L, 0, 0, cfg);
        if (!a.lots().equals(b.lots())) throw new AssertionError("Plan must be deterministic");
        int half = cfg.citySize() / 2;
        for (Lot lot : a.lots()) {
            if (lot.minX() < -half || lot.minZ() < -half || lot.maxX() > half || lot.maxZ() > half)
                throw new AssertionError("Lot outside city bounds: " + lot);
            if (lot.width() <= 0 || lot.depth() <= 0) throw new AssertionError("Empty lot: " + lot);
            int p = cfg.plazaSize() / 2;
            boolean intersectsPlaza = lot.minX() < p && lot.maxX() > -p && lot.minZ() < p && lot.maxZ() > -p;
            if (intersectsPlaza) throw new AssertionError("Lot overlaps central plaza: " + lot);
        }
        CityPlan otherSeed = CityPlanner.create(43L, 0, 0, cfg);
        if (a.lots().equals(otherSeed.lots())) throw new AssertionError("Different seeds should vary placement metadata");

        StructureCatalog catalog = StructureCatalog.loadDefault();
        if (catalog.all().size() < 1500) throw new AssertionError("Catalog unexpectedly incomplete: " + catalog.all().size());
        Lot residential = new Lot(1, 0, 0, 86, 86, DistrictType.RESIDENTIAL, 0, 99L);
        var first = catalog.choose(residential, 0, 123L, 64);
        var second = catalog.choose(residential, 0, 123L, 64);
        if (first.isEmpty() || !first.equals(second)) throw new AssertionError("Residential selection must be available and deterministic");
        if (!first.get().roleHint().equals("building_candidate")) throw new AssertionError("Residential lot selected a non-building");
        if (!first.get().fits(residential, 0, 64)) throw new AssertionError("Selected template does not fit its lot");
        Lot tooSmall = new Lot(2, 0, 0, 4, 4, DistrictType.RESIDENTIAL, 0, 1L);
        if (catalog.choose(tooSmall, 0, 1L, 64).isPresent()) throw new AssertionError("Oversized template must not be forced into a tiny lot");
        Lot garage = new Lot(3, 0, 0, 86, 86, DistrictType.GARAGE_STORAGE, 0, 1L);
        if (catalog.choose(garage, 0, 1L, 64).isPresent()) throw new AssertionError("No garage structures are catalogued; selector must report empty");
        long assigned = a.lots().stream().filter(l -> catalog.choose(l, l.rotation(), l.placementSeed(), 128).isPresent()).count();
        if (assigned == 0) throw new AssertionError("No lots received structure candidates");
        System.out.println("PlannerSelfTest: PASS; lots=" + a.lots().size() + "; catalog=" + catalog.all().size()
                + "; matchedLots=" + assigned + "; residentialExample=" + first.get().structureId());
    }
}
