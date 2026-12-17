package ru.citygrid.terrain;

import java.io.IOException;
import java.io.InputStream;

/** Factory for the DEM bundled with the Mikhaylovsk CityGrid mod. */
public final class MikhaylovskDem {
    public static final String GRID_RESOURCE = "/data/citygrid/dem/mikhaylovsk-dem-grid.bin";
    public static final String METADATA_RESOURCE = "/data/citygrid/dem/mikhaylovsk-dem-grid.json";
    public static final double CENTER_LONGITUDE = 42.0270;
    public static final double CENTER_LATITUDE = 45.1310;
    public static final double BLOCKS_PER_METER = 0.5;
    // Calibrated to keep the SRTM min/max elevation inside the normal 1.20.1 world build range.
    public static final double REFERENCE_ELEVATION_METERS = 397.69;
    public static final double VERTICAL_SCALE = 0.5;
    public static final int BASE_Y = 128;

    private MikhaylovskDem() {}

    public static SrtmDemSampler loadDefault() throws IOException {
        InputStream grid = MikhaylovskDem.class.getResourceAsStream(GRID_RESOURCE);
        InputStream metadata = MikhaylovskDem.class.getResourceAsStream(METADATA_RESOURCE);
        if (grid == null || metadata == null) {
            if (grid != null) grid.close();
            if (metadata != null) metadata.close();
            throw new IOException("Bundled Mikhaylovsk DEM resources are missing from the CityGrid JAR");
        }
        return SrtmDemSampler.load(grid, metadata, CENTER_LONGITUDE, CENTER_LATITUDE,
                BLOCKS_PER_METER, REFERENCE_ELEVATION_METERS, VERTICAL_SCALE, BASE_Y);
    }
}
