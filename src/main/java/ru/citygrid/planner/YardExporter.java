package ru.citygrid.planner;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class YardExporter {
    private YardExporter() {}

    public static void writeCsv(List<SbmYardPlanner.BlockPlacement> placements, Path path) throws IOException {
        StringBuilder out = new StringBuilder("x,y,z,block_id,facing,role\n");
        for (var p : placements) {
            out.append(p.x()).append(',').append(p.y()).append(',').append(p.z()).append(',')
                    .append(p.blockId()).append(',').append(p.facing()).append(',').append(p.role()).append('\n');
        }
        Files.writeString(path, out);
    }
}
