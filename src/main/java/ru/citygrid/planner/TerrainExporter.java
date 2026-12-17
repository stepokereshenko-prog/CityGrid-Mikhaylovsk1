package ru.citygrid.planner;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class TerrainExporter {
    private TerrainExporter() {}

    public static void writeCsv(List<TerrainAdapter.Assessment> assessments, Path path) throws IOException {
        StringBuilder out = new StringBuilder("lot_id,status,target_y,min_y,max_y,mean_y,relief,samples,buildable\n");
        for (var a : assessments) {
            out.append(a.lotId()).append(',').append(a.status()).append(',').append(a.targetY()).append(',')
                    .append(a.minY()).append(',').append(a.maxY()).append(',').append(String.format(java.util.Locale.ROOT, "%.2f", a.meanY())).append(',')
                    .append(a.relief()).append(',').append(a.sampleCount()).append(',').append(a.buildable()).append('\n');
        }
        Files.writeString(path, out);
    }

    public static void writeGradeCellsCsv(List<TerrainAdapter.Assessment> assessments, Path path) throws IOException {
        StringBuilder out = new StringBuilder("lot_id,x,z,sampled_y,target_y,delta,operation\n");
        for (var a : assessments) for (var c : a.gradeCells()) {
            out.append(a.lotId()).append(',').append(c.x()).append(',').append(c.z()).append(',')
                    .append(c.sampledY()).append(',').append(c.targetY()).append(',').append(c.delta()).append(',')
                    .append(c.operation()).append('\n');
        }
        Files.writeString(path, out);
    }
}
