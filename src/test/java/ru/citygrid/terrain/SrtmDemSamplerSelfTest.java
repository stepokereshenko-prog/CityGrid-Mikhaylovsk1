package ru.citygrid.terrain;

import java.io.InputStream;
import java.nio.file.Path;

public final class SrtmDemSamplerSelfTest {
    public static void main(String[] args) throws Exception {
        SrtmDemSampler sampler;
        if (args.length == 2) {
            sampler = SrtmDemSampler.load(Path.of(args[0]), Path.of(args[1]),
                    MikhaylovskDem.CENTER_LONGITUDE, MikhaylovskDem.CENTER_LATITUDE,
                    MikhaylovskDem.BLOCKS_PER_METER, MikhaylovskDem.REFERENCE_ELEVATION_METERS,
                    MikhaylovskDem.VERTICAL_SCALE, MikhaylovskDem.BASE_Y);
        } else {
            sampler = MikhaylovskDem.loadDefault();
        }
        double center = sampler.elevationMetersAt(42.027, 45.131);
        if (center < 410 || center > 440)
            throw new AssertionError("Unexpected Mikhaylovsk center elevation: " + center);
        int y = sampler.surfaceY(0, 0);
        if (y < 130 || y > 150)
            throw new AssertionError("Unexpected mapped Minecraft surface Y: " + y);
        if (sampler.asHeightSampler().surfaceY(0, 0) != y)
            throw new AssertionError("TerrainAdapter bridge returned a different height");
        if (!sampler.covers(42.027, 45.131))
            throw new AssertionError("DEM should cover the city center");
        if (sampler.covers(43.0, 45.131))
            throw new AssertionError("DEM must not claim coverage outside its bounds");
        try {
            sampler.elevationMetersAt(43.0, 45.131);
            throw new AssertionError("Out-of-bounds sample should fail");
        } catch (IllegalArgumentException expected) { /* expected */ }
        System.out.printf(java.util.Locale.ROOT,
                "SRTM sampler PASS: center=%.2f m, worldY=%d, bounds checks PASS%n", center, y);
    }
}
