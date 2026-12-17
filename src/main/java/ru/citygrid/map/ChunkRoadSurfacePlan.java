package ru.citygrid.map;

import java.util.Arrays;
import java.util.List;

/** Rasterizes clipped OSM road centerlines into a deterministic 16x16 per-chunk surface plan. */
public final class ChunkRoadSurfacePlan {
    public enum RoadClass {
        NONE(0, 0.0), PATH(1, 1.5), FOOTWAY(2, 2.0), PEDESTRIAN(3, 4.0), TRACK(4, 3.0),
        SERVICE(5, 3.5), UNCLASSIFIED(6, 4.5), RESIDENTIAL(7, 5.0), TERTIARY(8, 6.0),
        SECONDARY(9, 7.0), PRIMARY(10, 8.0), CONSTRUCTION(5, 5.0), STEPS(1, 1.5);

        private final int priority;
        private final double defaultWidthMetres;
        RoadClass(int priority, double defaultWidthMetres) {
            this.priority = priority;
            this.defaultWidthMetres = defaultWidthMetres;
        }
        public int priority() { return priority; }
        public double defaultWidthMetres() { return defaultWidthMetres; }

        public static RoadClass fromHighway(String highway) {
            if (highway == null) return NONE;
            return switch (highway) {
                case "primary", "primary_link" -> PRIMARY;
                case "secondary", "secondary_link" -> SECONDARY;
                case "tertiary", "tertiary_link" -> TERTIARY;
                case "residential", "living_street" -> RESIDENTIAL;
                case "unclassified" -> UNCLASSIFIED;
                case "service" -> SERVICE;
                case "track" -> TRACK;
                case "pedestrian" -> PEDESTRIAN;
                case "footway", "cycleway" -> FOOTWAY;
                case "steps" -> STEPS;
                case "path", "bridleway" -> PATH;
                case "construction" -> CONSTRUCTION;
                default -> NONE;
            };
        }
    }

    private final int chunkX;
    private final int chunkZ;
    private final RoadClass[] classes;
    private final int[] sourceFeatureIndices;
    private final float[] widthsBlocks;
    private final boolean[] junctionCells;

    private ChunkRoadSurfacePlan(int chunkX, int chunkZ, RoadClass[] classes,
            int[] sourceFeatureIndices, float[] widthsBlocks, boolean[] junctionCells) {
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.classes = classes.clone();
        this.sourceFeatureIndices = sourceFeatureIndices.clone();
        this.widthsBlocks = widthsBlocks.clone();
        this.junctionCells = junctionCells.clone();
    }

    public static ChunkRoadSurfacePlan build(ChunkFeatureIndex index, int chunkX, int chunkZ) {
        return build(index, chunkX, chunkZ, 0.5);
    }

    /** @param blocksPerMetre world scale used to convert OSM width tags into block widths */
    public static ChunkRoadSurfacePlan build(ChunkFeatureIndex index, int chunkX, int chunkZ,
                                             double blocksPerMetre) {
        if (!Double.isFinite(blocksPerMetre) || blocksPerMetre <= 0) {
            throw new IllegalArgumentException("blocksPerMetre must be positive and finite");
        }
        RoadClass[] classes = new RoadClass[256];
        Arrays.fill(classes, RoadClass.NONE);
        int[] source = new int[256];
        Arrays.fill(source, -1);
        float[] widths = new float[256];
        List<ChunkFeatureGeometry.ClippedFeature> features = ChunkFeatureGeometry.queryChunk(index, chunkX, chunkZ);
        int originX = chunkX << 4;
        int originZ = chunkZ << 4;
        for (ChunkFeatureGeometry.ClippedFeature clipped : features) {
            ChunkFeatureIndex.Feature feature = clipped.source();
            if (!"road".equals(feature.kind())) continue;
            RoadClass roadClass = RoadClass.fromHighway(feature.tag("highway"));
            if (roadClass == RoadClass.NONE) continue;
            double widthMetres = parsePositive(feature.tag("width"), roadClass.defaultWidthMetres());
            double widthBlocks = Math.max(0.5, Math.min(12.0, widthMetres * blocksPerMetre));
            double radius = widthBlocks * 0.5;
            for (ChunkFeatureGeometry.Path path : clipped.paths()) {
                List<ChunkFeatureIndex.Point> points = path.points();
                for (int i = 1; i < points.size(); i++) {
                    var a = points.get(i - 1);
                    var b = points.get(i);
                    // Clipped geometry retains world coordinates; rasterization below uses local 0..15 cells.
                    double ax = a.x() - originX, az = a.z() - originZ;
                    double bx = b.x() - originX, bz = b.z() - originZ;
                    double minX = Math.min(ax, bx) - radius;
                    double maxX = Math.max(ax, bx) + radius;
                    double minZ = Math.min(az, bz) - radius;
                    double maxZ = Math.max(az, bz) + radius;
                    int x0 = Math.max(0, (int) Math.ceil(minX - 0.5));
                    int x1 = Math.min(15, (int) Math.floor(maxX - 0.5));
                    int z0 = Math.max(0, (int) Math.ceil(minZ - 0.5));
                    int z1 = Math.min(15, (int) Math.floor(maxZ - 0.5));
                    for (int z = z0; z <= z1; z++) {
                        for (int x = x0; x <= x1; x++) {
                            double px = x + 0.5, pz = z + 0.5;
                            if (distanceSquaredToSegment(px, pz, ax, az, bx, bz) <= radius * radius) {
                                int cell = z * 16 + x;
                                if (roadClass.priority() > classes[cell].priority()
                                        || (roadClass.priority() == classes[cell].priority() && widthBlocks > widths[cell])) {
                                    classes[cell] = roadClass;
                                    source[cell] = feature.sourceIndex();
                                    widths[cell] = (float) widthBlocks;
                                }
                            }
                        }
                    }
                }
            }
        }
        boolean[] junctions = detectJunctionCells(source, classes);
        return new ChunkRoadSurfacePlan(chunkX, chunkZ, classes, source, widths, junctions);
    }

    /** Marks road cells whose immediate 3x3 neighbourhood contains at least two OSM ways. */
    private static boolean[] detectJunctionCells(int[] source, RoadClass[] classes) {
        boolean[] result = new boolean[256];
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                int cell = z * 16 + x;
                if (classes[cell] == RoadClass.NONE) continue;
                int first = -1;
                boolean multiple = false;
                for (int nz = Math.max(0, z - 1); nz <= Math.min(15, z + 1) && !multiple; nz++) {
                    for (int nx = Math.max(0, x - 1); nx <= Math.min(15, x + 1); nx++) {
                        int candidate = source[nz * 16 + nx];
                        if (candidate < 0) continue;
                        if (first < 0) first = candidate;
                        else if (candidate != first) { multiple = true; break; }
                    }
                }
                result[cell] = multiple;
            }
        }
        return result;
    }

    private static double parsePositive(String raw, double fallback) {
        if (raw == null) return fallback;
        try {
            String normalized = raw.trim().toLowerCase().replace("meters", "").replace("meter", "")
                .replace("metres", "").replace("metre", "").replace("m", "").trim();
            double value = Double.parseDouble(normalized);
            return Double.isFinite(value) && value > 0 ? value : fallback;
        } catch (NumberFormatException ignored) { return fallback; }
    }

    private static double distanceSquaredToSegment(double px, double pz,
            double ax, double az, double bx, double bz) {
        double dx = bx - ax, dz = bz - az;
        double lengthSquared = dx * dx + dz * dz;
        if (lengthSquared < 1.0e-12) {
            double ex = px - ax, ez = pz - az;
            return ex * ex + ez * ez;
        }
        double t = Math.max(0.0, Math.min(1.0, ((px - ax) * dx + (pz - az) * dz) / lengthSquared));
        double ex = px - (ax + t * dx), ez = pz - (az + t * dz);
        return ex * ex + ez * ez;
    }

    public int chunkX() { return chunkX; }
    public int chunkZ() { return chunkZ; }
    public RoadClass roadClassAt(int localX, int localZ) { return classes[cell(localX, localZ)]; }
    public int sourceFeatureIndexAt(int localX, int localZ) { return sourceFeatureIndices[cell(localX, localZ)]; }
    public float widthBlocksAt(int localX, int localZ) { return widthsBlocks[cell(localX, localZ)]; }
    public boolean isJunctionCell(int localX, int localZ) { return junctionCells[cell(localX, localZ)]; }
    public int junctionCells() { int count = 0; for (boolean value : junctionCells) if (value) count++; return count; }
    public int coveredCells() {
        int count = 0;
        for (RoadClass roadClass : classes) if (roadClass != RoadClass.NONE) count++;
        return count;
    }
    public int count(RoadClass roadClass) {
        int count = 0;
        for (RoadClass value : classes) if (value == roadClass) count++;
        return count;
    }
    private static int cell(int x, int z) {
        if (x < 0 || x >= 16 || z < 0 || z >= 16) throw new IndexOutOfBoundsException("local chunk cell must be 0..15");
        return z * 16 + x;
    }
}
