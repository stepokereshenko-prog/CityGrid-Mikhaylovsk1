package ru.citygrid.planner;

import java.io.IOException;
import java.io.Writer;
import java.util.List;

/** Exports a placement proposal table for inspection; it does not place structures in-game. */
public final class StructurePlacementExporter {
    private StructurePlacementExporter() { }

    public static void writeCsv(List<StructurePlacement> placements, Writer writer) throws IOException {
        writer.write("lot_id,structure_id,source_mod,origin_x,origin_z,rotation,size_x,size_y,size_z,district,seed\n");
        for (StructurePlacement p : placements) {
            writer.write(p.lotId() + ",\"" + csv(p.structureId()) + "\",\"" + csv(p.sourceMod()) + "\",");
            writer.write(p.originX() + "," + p.originZ() + "," + p.rotation() + ",");
            writer.write(p.sizeX() + "," + p.sizeY() + "," + p.sizeZ() + "," + p.district().name().toLowerCase() + "," + p.seed() + "\n");
        }
    }

    private static String csv(String value) { return value.replace("\"", "\"\""); }
}
