package ru.citygrid.planner;

import java.nio.file.Path;

public final class Main {
    public static void main(String[] args) throws Exception {
        long seed = args.length > 0 ? Long.parseLong(args[0]) : 123456789L;
        CityPlanner.Config config = CityPlanner.Config.defaultCity();
        CityPlan plan = CityPlanner.create(seed, 0, 0, config);
        StructureCatalog catalog = StructureCatalog.loadDefault();
        Path output = args.length > 1 ? Path.of(args[1]) : Path.of("city-plan.csv");
        PlanExporter.writeCsv(plan, catalog, output);
        long assigned = plan.lots().stream().filter(l -> catalog.choose(l, l.rotation(), l.placementSeed(), 128).isPresent()).count();
        System.out.println(PlanExporter.summary(plan));
        System.out.println("Catalog templates: " + catalog.all().size());
        System.out.println("Lots with safe template match: " + assigned + "/" + plan.lots().size());
        System.out.println("CSV: " + output.toAbsolutePath());

        var roads = RoadPlanner.create(plan);
        Path roadsCsv = output.resolveSibling("roads-layout.csv");
        RoadExporter.writeCsv(roads, roadsCsv);
        System.out.println("Road corridors: " + roads.size() + " -> " + roadsCsv.toAbsolutePath());

        var courtyardBlocks = new java.util.ArrayList<SbmYardPlanner.BlockPlacement>();
        var garageYardBlocks = new java.util.ArrayList<SbmYardPlanner.BlockPlacement>();
        for (Lot lot : plan.lots()) {
            if (lot.district() == DistrictType.GREEN_BUFFER)
                courtyardBlocks.addAll(SbmYardPlanner.greenCourtyard(lot, 0));
            if (lot.district() == DistrictType.GARAGE_STORAGE)
                garageYardBlocks.addAll(SbmYardPlanner.garageYard(lot, 0));
        }
        Path courtyardCsv = output.resolveSibling("courtyard-layout.csv");
        Path garageCsv = output.resolveSibling("garage-yard-layout.csv");
        YardExporter.writeCsv(courtyardBlocks, courtyardCsv);
        YardExporter.writeCsv(garageYardBlocks, garageCsv);
        System.out.println("SBM courtyard placements: " + courtyardBlocks.size() + " -> " + courtyardCsv.toAbsolutePath());
        System.out.println("SBM garage-yard placements: " + garageYardBlocks.size() + " -> " + garageCsv.toAbsolutePath());
    }
}
