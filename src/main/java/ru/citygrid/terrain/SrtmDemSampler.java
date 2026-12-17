package ru.citygrid.terrain;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lightweight SRTM GeoTIFF sampler for CityGrid.
 *
 * The raster is read once and sampled bilinearly. Geographic coordinates are
 * mapped from the CityGrid local equirectangular X/Z plane. This class is
 * intentionally independent of Minecraft/Forge so it can be validated alone.
 */
public final class SrtmDemSampler {
    private final short[] raster;
    private final int width;
    private final int height;
    private final double west;
    private final double north;
    private final double pixelWidth;
    private final double pixelHeight;
    private final int noData;
    private final double centerLon;
    private final double centerLat;
    private final double blocksPerMeter;
    private final double referenceElevationMeters;
    private final double verticalScale;
    private final int baseY;

    private SrtmDemSampler(short[] raster, Grid grid, double centerLon, double centerLat,
                           double blocksPerMeter, double referenceElevationMeters,
                           double verticalScale, int baseY) {
        this.raster = raster;
        this.width = grid.width;
        this.height = grid.height;
        this.west = grid.west;
        this.north = grid.north;
        this.pixelWidth = grid.pixelWidth;
        this.pixelHeight = grid.pixelHeight;
        this.noData = grid.noData;
        this.centerLon = centerLon;
        this.centerLat = centerLat;
        this.blocksPerMeter = blocksPerMeter;
        this.referenceElevationMeters = referenceElevationMeters;
        this.verticalScale = verticalScale;
        this.baseY = baseY;
        if (raster.length != width * height)
            throw new IllegalArgumentException("DEM binary dimensions do not match dem-grid.json");
        if (width < 2 || height < 2 || !(pixelWidth > 0) || !(pixelHeight > 0))
            throw new IllegalArgumentException("Invalid DEM grid geometry");
        if (!(blocksPerMeter > 0) || !(verticalScale > 0) || !Double.isFinite(centerLat)
                || !Double.isFinite(centerLon) || Math.abs(centerLat) >= 90)
            throw new IllegalArgumentException("Invalid coordinate or scale values");
    }

    public static SrtmDemSampler load(Path binaryGrid, Path gridJson,
                                      double centerLon, double centerLat,
                                      double blocksPerMeter, double referenceElevationMeters,
                                      double verticalScale, int baseY) throws IOException {
        return load(Files.readAllBytes(binaryGrid), Files.readString(gridJson), centerLon, centerLat,
                blocksPerMeter, referenceElevationMeters, verticalScale, baseY);
    }

    /** Loads the bundled grid from JAR resources; no external TIFF library is required. */
    public static SrtmDemSampler load(InputStream binaryInput, InputStream gridInput,
                                      double centerLon, double centerLat,
                                      double blocksPerMeter, double referenceElevationMeters,
                                      double verticalScale, int baseY) throws IOException {
        try (binaryInput; gridInput) {
            byte[] bytes = binaryInput.readAllBytes();
            String json = new String(gridInput.readAllBytes(), StandardCharsets.UTF_8);
            return load(bytes, json, centerLon, centerLat, blocksPerMeter,
                    referenceElevationMeters, verticalScale, baseY);
        }
    }

    private static SrtmDemSampler load(byte[] bytes, String gridJson,
                                       double centerLon, double centerLat,
                                       double blocksPerMeter, double referenceElevationMeters,
                                       double verticalScale, int baseY) throws IOException {
        Grid grid = Grid.read(gridJson);
        if (bytes.length != Math.multiplyExact(Math.multiplyExact(grid.width, grid.height), Short.BYTES))
            throw new IOException("DEM binary size does not match dem-grid.json");
        ByteBuffer buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN);
        short[] values = new short[grid.width * grid.height];
        for (int i = 0; i < values.length; i++) values[i] = buffer.getShort();
        return new SrtmDemSampler(values, grid, centerLon, centerLat,
                blocksPerMeter, referenceElevationMeters, verticalScale, baseY);
    }

    /** Adapter used by the existing lot-slope assessment code. */
    public ru.citygrid.planner.TerrainAdapter.HeightSampler asHeightSampler() {
        return this::surfaceY;
    }

    /** Returns the estimated first-solid-surface Y for a Minecraft X/Z position. */
    public int surfaceY(int worldX, int worldZ) {
        double metersEast = worldX / blocksPerMeter;
        double metersSouth = worldZ / blocksPerMeter;
        double lon = centerLon + metersEast / (111320.0 * Math.cos(Math.toRadians(centerLat)));
        double lat = centerLat - metersSouth / 110574.0;
        double elevation = elevationMetersAt(lon, lat);
        return (int) Math.round(baseY + (elevation - referenceElevationMeters) * verticalScale);
    }

    /** Bilinear interpolation at WGS84 longitude/latitude; throws outside the raster. */
    public double elevationMetersAt(double longitude, double latitude) {
        double px = (longitude - west) / pixelWidth - 0.5;
        double py = (north - latitude) / pixelHeight - 0.5;
        // The raster is pixel-center registered. Permit the outer half-pixel footprint.
        if (px < -0.5 || py < -0.5 || px > width - 0.5 || py > height - 0.5)
            throw new IllegalArgumentException("Coordinate is outside the clipped SRTM raster");
        return sampleGrid(Math.max(0, Math.min(width - 1, px)),
                Math.max(0, Math.min(height - 1, py)));
    }

    /**
     * Samples the nearest DEM edge for positions outside the raster. This is edge
     * extension, not elevation extrapolation, and prevents an artificial vertical cliff.
     * Callers must still retain the coverage flag.
     */
    public int surfaceYClampedToEdge(int worldX, int worldZ) {
        double metersEast = worldX / blocksPerMeter;
        double metersSouth = worldZ / blocksPerMeter;
        double lon = centerLon + metersEast / (111320.0 * Math.cos(Math.toRadians(centerLat)));
        double lat = centerLat - metersSouth / 110574.0;
        double px = (lon - west) / pixelWidth - 0.5;
        double py = (north - lat) / pixelHeight - 0.5;
        px = Math.max(0, Math.min(width - 1, px));
        py = Math.max(0, Math.min(height - 1, py));
        double elevation = sampleGrid(px, py);
        return (int) Math.round(baseY + (elevation - referenceElevationMeters) * verticalScale);
    }

    private double sampleGrid(double px, double py) {
        int x0 = (int) Math.floor(px);
        int y0 = (int) Math.floor(py);
        int x1 = Math.min(x0 + 1, width - 1);
        int y1 = Math.min(y0 + 1, height - 1);
        double fx = px - x0;
        double fy = py - y0;
        double[] weights = {(1-fx)*(1-fy), fx*(1-fy), (1-fx)*fy, fx*fy};
        int[] xs = {x0, x1, x0, x1};
        int[] ys = {y0, y0, y1, y1};
        double weighted = 0, totalWeight = 0;
        for (int i = 0; i < 4; i++) {
            short value = raster[ys[i] * width + xs[i]];
            if (value != noData) {
                weighted += value * weights[i];
                totalWeight += weights[i];
            }
        }
        if (totalWeight <= 1.0e-12)
            throw new IllegalStateException("No valid SRTM samples near raster pixel " + px + "," + py);
        return weighted / totalWeight;
    }

    /** True when a Minecraft X/Z position maps inside the DEM raster footprint. */
    public boolean coversWorldPosition(int worldX, int worldZ) {
        double metersEast = worldX / blocksPerMeter;
        double metersSouth = worldZ / blocksPerMeter;
        double lon = centerLon + metersEast / (111320.0 * Math.cos(Math.toRadians(centerLat)));
        double lat = centerLat - metersSouth / 110574.0;
        return covers(lon, lat);
    }

    /** True when a WGS84 point lies within the raster's outer pixel footprint. */
    public boolean covers(double longitude, double latitude) {
        double px = (longitude - west) / pixelWidth - 0.5;
        double py = (north - latitude) / pixelHeight - 0.5;
        return px >= -0.5 && py >= -0.5 && px <= width - 0.5 && py <= height - 0.5;
    }

    private static final class Grid {
        final int width, height, noData;
        final double west, north, pixelWidth, pixelHeight;
        Grid(int width, int height, int noData, double west, double north,
             double pixelWidth, double pixelHeight) {
            this.width=width; this.height=height; this.noData=noData;
            this.west=west; this.north=north;
            this.pixelWidth=pixelWidth; this.pixelHeight=pixelHeight;
        }
        static Grid read(Path path) throws IOException { return read(Files.readString(path)); }
        static Grid read(String json) throws IOException {
            return new Grid(integer(json, "width"), integer(json, "height"),
                    integer(json, "nodata"), number(json, "west"), number(json, "north"),
                    number(json, "pixel_width"), number(json, "pixel_height"));
        }
        static int integer(String json, String key) throws IOException {
            return (int) Math.round(number(json, key));
        }
        static double number(String json, String key) throws IOException {
            Matcher m = Pattern.compile("\\\"" + Pattern.quote(key) + "\\\"\\s*:\\s*(-?[0-9]+(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?)").matcher(json);
            if (!m.find()) throw new IOException("Missing DEM grid field: " + key);
            return Double.parseDouble(m.group(1));
        }
    }
}
