package ru.citygrid.planner;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.stream.Collectors;

public final class PlanExporter {
    private PlanExporter() {}

    public static void writeCsv(CityPlan plan, Path path) throws IOException {
        writeCsv(plan, null, path);
    }

    /** Writes a placement preview. Empty structure_id means the catalog has no safe fit. */
    public static void writeCsv(CityPlan plan, StructureCatalog catalog, Path path) throws IOException {
        StringBuilder out = new StringBuilder("id,min_x,min_z,max_x,max_z,width,depth,district,rotation,placement_seed,structure_id,structure_size_x,structure_size_y,structure_size_z\n");
        for (Lot lot : plan.lots()) {
            var selected = catalog == null ? java.util.Optional.<StructureTemplate>empty()
                    : catalog.choose(lot, lot.rotation(), lot.placementSeed(), 128);
            out.append(lot.id()).append(',').append(lot.minX()).append(',').append(lot.minZ()).append(',')
                    .append(lot.maxX()).append(',').append(lot.maxZ()).append(',').append(lot.width()).append(',')
                    .append(lot.depth()).append(',').append(lot.district()).append(',').append(lot.rotation()).append(',')
                    .append(lot.placementSeed()).append(',');
            if (selected.isPresent()) {
                StructureTemplate t = selected.get();
                out.append(t.structureId()).append(',').append(t.sizeX()).append(',').append(t.sizeY()).append(',').append(t.sizeZ());
            } else {
                out.append("NO_SAFE_CATALOG_MATCH,,,");
            }
            out.append('\n');
        }
        Files.writeString(path, out);
    }

    public static String summary(CityPlan plan) {
        Map<DistrictType, Long> counts = plan.lots().stream().collect(Collectors.groupingBy(Lot::district, Collectors.counting()));
        StringBuilder s = new StringBuilder("City plan: " + plan.citySize() + "x" + plan.citySize() + " blocks; lots=" + plan.lots().size());
        for (DistrictType type : DistrictType.values()) s.append("\n").append(type).append(": ").append(counts.getOrDefault(type, 0L));
        return s.toString();
    }
}
