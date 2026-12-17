package ru.citygrid.planner;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class RoadExporter {
    private RoadExporter() {}
    public static void writeCsv(List<RoadPlanner.RoadRect> roads, Path path) throws IOException {
        StringBuilder out = new StringBuilder("id,min_x,min_z,max_x,max_z,width,depth,kind\n");
        for (var r : roads) out.append(r.id()).append(',').append(r.minX()).append(',').append(r.minZ()).append(',')
                .append(r.maxX()).append(',').append(r.maxZ()).append(',').append(r.width()).append(',')
                .append(r.depth()).append(',').append(r.kind()).append('\n');
        Files.writeString(path, out);
    }
}
