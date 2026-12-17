package ru.citygrid.map;

import java.util.ArrayList;
import java.util.List;

/** Clips OSM feature geometry to one Minecraft chunk without changing source coordinates. */
public final class ChunkFeatureGeometry {
    private static final double EPS = 1.0e-7;

    public record Path(List<ChunkFeatureIndex.Point> points, boolean closed, boolean hole) {
        public Path { points = List.copyOf(points); }
        public Path(List<ChunkFeatureIndex.Point> points, boolean closed) { this(points, closed, false); }
    }
    public record ClippedFeature(ChunkFeatureIndex.Feature source, List<Path> paths) {
        public ClippedFeature { paths = List.copyOf(paths); }
    }

    private ChunkFeatureGeometry() {}

    public static List<ClippedFeature> queryChunk(ChunkFeatureIndex index, int chunkX, int chunkZ) {
        int x0 = chunkX << 4;
        int z0 = chunkZ << 4;
        double x1 = x0 + 16.0;
        double z1 = z0 + 16.0;
        List<ClippedFeature> result = new ArrayList<>();
        for (ChunkFeatureIndex.Feature feature : index.query(x0, z0, x1, z1)) {
            List<Path> paths = new ArrayList<>();
            if (feature.closed()) {
                for (List<ChunkFeatureIndex.Point> ring : feature.outerRings()) {
                    paths.addAll(clipPolygon(ring, x0, z0, x1, z1, false));
                }
                for (List<ChunkFeatureIndex.Point> ring : feature.innerRings()) {
                    paths.addAll(clipPolygon(ring, x0, z0, x1, z1, true));
                }
            } else if (feature.geometry().size() >= 2) {
                paths.addAll(clipLine(feature.geometry(), x0, z0, x1, z1));
            }
            if (!paths.isEmpty()) result.add(new ClippedFeature(feature, paths));
        }
        return List.copyOf(result);
    }

    private static List<Path> clipLine(List<ChunkFeatureIndex.Point> points,
            double x0, double z0, double x1, double z1) {
        List<Path> paths = new ArrayList<>();
        List<ChunkFeatureIndex.Point> active = null;
        for (int i = 1; i < points.size(); i++) {
            ChunkFeatureIndex.Point[] segment = clipSegment(points.get(i - 1), points.get(i), x0, z0, x1, z1);
            if (segment == null) {
                if (active != null) { addPath(paths, active, false); active = null; }
                continue;
            }
            if (active == null) {
                active = new ArrayList<>();
                active.add(segment[0]);
                active.add(segment[1]);
            } else if (same(active.get(active.size() - 1), segment[0])) {
                appendDistinct(active, segment[1]);
            } else {
                addPath(paths, active, false);
                active = new ArrayList<>();
                active.add(segment[0]);
                active.add(segment[1]);
            }
        }
        if (active != null) addPath(paths, active, false);
        return paths;
    }

    private static ChunkFeatureIndex.Point[] clipSegment(ChunkFeatureIndex.Point a,
            ChunkFeatureIndex.Point b, double x0, double z0, double x1, double z1) {
        double dx = b.x() - a.x(), dz = b.z() - a.z();
        double[] p = {-dx, dx, -dz, dz};
        double[] q = {a.x() - x0, x1 - a.x(), a.z() - z0, z1 - a.z()};
        double t0 = 0.0, t1 = 1.0;
        for (int i = 0; i < 4; i++) {
            if (Math.abs(p[i]) < EPS) { if (q[i] < 0) return null; }
            else {
                double r = q[i] / p[i];
                if (p[i] < 0) { if (r > t1) return null; t0 = Math.max(t0, r); }
                else { if (r < t0) return null; t1 = Math.min(t1, r); }
            }
        }
        return new ChunkFeatureIndex.Point[]{point(a.x() + t0 * dx, a.z() + t0 * dz),
            point(a.x() + t1 * dx, a.z() + t1 * dz)};
    }

    private static List<Path> clipPolygon(List<ChunkFeatureIndex.Point> source,
            double x0, double z0, double x1, double z1, boolean hole) {
        List<ChunkFeatureIndex.Point> polygon = new ArrayList<>(source);
        if (polygon.size() > 1 && same(polygon.get(0), polygon.get(polygon.size() - 1)))
            polygon.remove(polygon.size() - 1);
        polygon = clipEdge(polygon, 0, x0);
        polygon = clipEdge(polygon, 1, x1);
        polygon = clipEdge(polygon, 2, z0);
        polygon = clipEdge(polygon, 3, z1);
        if (polygon.size() < 3 || Math.abs(signedArea(polygon)) < EPS) return List.of();
        appendDistinct(polygon, polygon.get(0));
        return List.of(new Path(polygon, true, hole));
    }

    // Edges: 0=x>=value, 1=x<=value, 2=z>=value, 3=z<=value.
    private static List<ChunkFeatureIndex.Point> clipEdge(List<ChunkFeatureIndex.Point> input,
            int edge, double value) {
        if (input.isEmpty()) return input;
        List<ChunkFeatureIndex.Point> output = new ArrayList<>();
        ChunkFeatureIndex.Point previous = input.get(input.size() - 1);
        boolean previousInside = inside(previous, edge, value);
        for (ChunkFeatureIndex.Point current : input) {
            boolean currentInside = inside(current, edge, value);
            if (currentInside != previousInside) output.add(intersection(previous, current, edge, value));
            if (currentInside) output.add(current);
            previous = current;
            previousInside = currentInside;
        }
        return output;
    }

    private static boolean inside(ChunkFeatureIndex.Point p, int edge, double v) {
        return switch (edge) { case 0 -> p.x() >= v - EPS; case 1 -> p.x() <= v + EPS;
            case 2 -> p.z() >= v - EPS; default -> p.z() <= v + EPS; };
    }
    private static ChunkFeatureIndex.Point intersection(ChunkFeatureIndex.Point a,
            ChunkFeatureIndex.Point b, int edge, double v) {
        if (edge < 2) {
            double t = Math.abs(b.x() - a.x()) < EPS ? 0 : (v - a.x()) / (b.x() - a.x());
            return point(v, a.z() + t * (b.z() - a.z()));
        }
        double t = Math.abs(b.z() - a.z()) < EPS ? 0 : (v - a.z()) / (b.z() - a.z());
        return point(a.x() + t * (b.x() - a.x()), v);
    }
    private static double signedArea(List<ChunkFeatureIndex.Point> points) {
        double area = 0;
        for (int i = 0; i < points.size(); i++) {
            var a = points.get(i); var b = points.get((i + 1) % points.size());
            area += a.x() * b.z() - b.x() * a.z();
        }
        return area / 2.0;
    }
    private static ChunkFeatureIndex.Point point(double x, double z) {
        return new ChunkFeatureIndex.Point(clean(x), clean(z));
    }
    private static double clean(double value) { return Math.abs(value) < EPS ? 0 : value; }
    private static boolean same(ChunkFeatureIndex.Point a, ChunkFeatureIndex.Point b) {
        return Math.abs(a.x() - b.x()) < EPS && Math.abs(a.z() - b.z()) < EPS;
    }
    private static void appendDistinct(List<ChunkFeatureIndex.Point> points, ChunkFeatureIndex.Point p) {
        if (points.isEmpty() || !same(points.get(points.size() - 1), p)) points.add(p);
    }
    private static void addPath(List<Path> paths, List<ChunkFeatureIndex.Point> points, boolean closed) {
        if (points.size() >= (closed ? 4 : 2)) paths.add(new Path(points, closed));
    }
}
