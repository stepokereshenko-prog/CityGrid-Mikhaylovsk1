package ru.citygrid.planner;

import java.io.StringWriter;
import java.util.List;

public final class StructurePlacementPlannerSelfTest {
    public static void main(String[] args) throws Exception {
        StructureCatalog catalog = StructureCatalog.loadDefault();
        Lot lot = new Lot(77, -40, 12, 72, 92, DistrictType.RESIDENTIAL, 0, 771L);
        StructurePlacement first = StructurePlacementPlanner.planLot(lot, catalog, 64, 8);
        StructurePlacement repeated = StructurePlacementPlanner.planLot(lot, catalog, 64, 8);
        if (first == null || !first.equals(repeated)) throw new AssertionError("Lot placement must be deterministic");
        if (first.originX() < lot.minX() || first.maxXExclusive() > lot.maxX()
                || first.originZ() < lot.minZ() || first.maxZExclusive() > lot.maxZ())
            throw new AssertionError("Placement escaped its lot");
        if (first.rotation() % 90 != 0) throw new AssertionError("Invalid rotation");

        Lot tiny = new Lot(78, 0, 0, 3, 3, DistrictType.RESIDENTIAL, 0, 78L);
        if (StructurePlacementPlanner.planLot(tiny, catalog, 64, 8) != null)
            throw new AssertionError("Tiny lot must remain empty");

        List<Lot> lots = List.of(lot,
                new Lot(78, 80, 12, 192, 92, DistrictType.RESIDENTIAL, 0, 782L),
                new Lot(79, 200, 12, 312, 92, DistrictType.RESIDENTIAL, 0, 793L));
        List<StructurePlacement> city = StructurePlacementPlanner.planCity(lots, catalog, 64, 8);
        for (int i = 0; i < city.size(); i++) for (int j = i + 1; j < city.size(); j++)
            if (city.get(i).intersects(city.get(j))) throw new AssertionError("City proposals overlap");
        if (!city.equals(StructurePlacementPlanner.planCity(lots, catalog, 64, 8)))
            throw new AssertionError("City placement must be deterministic");

        StringWriter csv = new StringWriter();
        StructurePlacementExporter.writeCsv(city, csv);
        String[] lines = csv.toString().split("\\R");
        if (!lines[0].startsWith("lot_id,structure_id") || lines.length != city.size() + 1)
            throw new AssertionError("CSV output mismatch");
        System.out.println("StructurePlacementPlannerSelfTest: PASS; city placements=" + city.size());
    }
}
