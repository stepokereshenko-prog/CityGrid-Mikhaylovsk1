package ru.citygrid.map;

import java.util.Arrays;
import java.util.List;

/** Deterministic per-chunk raster of OSM building footprints; planning only, no world writes. */
public final class ChunkBuildingFootprintPlan {
    private final int chunkX, chunkZ;
    private final int[] sourceFeatureIndices;
    private final int[] levels;
    private final String[] buildingTypes;

    private ChunkBuildingFootprintPlan(int chunkX, int chunkZ, int[] source, int[] levels, String[] types) {
        this.chunkX = chunkX; this.chunkZ = chunkZ;
        this.sourceFeatureIndices = source.clone(); this.levels = levels.clone(); this.buildingTypes = types.clone();
    }

    public static ChunkBuildingFootprintPlan build(ChunkFeatureIndex index, int chunkX, int chunkZ) {
        int[] source = new int[256]; Arrays.fill(source, -1);
        int[] levels = new int[256]; String[] types = new String[256];
        List<ChunkFeatureGeometry.ClippedFeature> features = ChunkFeatureGeometry.queryChunk(index, chunkX, chunkZ);
        for (var clipped : features) {
            var feature = clipped.source();
            if (!"building".equals(feature.kind()) || !feature.closed()) continue;
            int parsedLevels = parseLevels(feature.tag("building:levels"), feature.tag("levels"));
            String type = feature.tag("building");
            for (var path : clipped.paths()) {
                if (!path.closed() || path.points().size() < 4) continue;
                var polygon = path.points();
                double minX = polygon.stream().mapToDouble(ChunkFeatureIndex.Point::x).min().orElse(0);
                double maxX = polygon.stream().mapToDouble(ChunkFeatureIndex.Point::x).max().orElse(0);
                double minZ = polygon.stream().mapToDouble(ChunkFeatureIndex.Point::z).min().orElse(0);
                double maxZ = polygon.stream().mapToDouble(ChunkFeatureIndex.Point::z).max().orElse(0);
                int x0 = Math.max(0, (int)Math.ceil(minX - (chunkX << 4) - 0.5));
                int x1 = Math.min(15, (int)Math.floor(maxX - (chunkX << 4) - 0.5));
                int z0 = Math.max(0, (int)Math.ceil(minZ - (chunkZ << 4) - 0.5));
                int z1 = Math.min(15, (int)Math.floor(maxZ - (chunkZ << 4) - 0.5));
                for (int z=z0; z<=z1; z++) for (int x=x0; x<=x1; x++) {
                    double px=(chunkX << 4)+x+0.5, pz=(chunkZ << 4)+z+0.5;
                    if (inside(polygon, px, pz)) {
                        int cell=z*16+x;
                        if (path.hole()) {
                            // A multipolygon inner ring removes only cells owned by this building.
                            if (source[cell] == feature.sourceIndex()) {
                                source[cell] = -1; levels[cell] = 0; types[cell] = null;
                            }
                        } else {
                            // Stable source order: first OSM building owns overlapping cells.
                            if (source[cell] < 0) { source[cell]=feature.sourceIndex(); levels[cell]=parsedLevels; types[cell]=type; }
                        }
                    }
                }
            }
        }
        return new ChunkBuildingFootprintPlan(chunkX, chunkZ, source, levels, types);
    }

    private static boolean inside(List<ChunkFeatureIndex.Point> polygon, double x, double z) {
        boolean result=false;
        for (int i=0,j=polygon.size()-1; i<polygon.size(); j=i++) {
            var a=polygon.get(i); var b=polygon.get(j);
            if ((a.z()>z)!=(b.z()>z) && x < (b.x()-a.x())*(z-a.z())/(b.z()-a.z())+a.x()) result=!result;
        }
        return result;
    }
    private static int parseLevels(String first, String second) {
        for (String raw : new String[]{first, second}) if (raw != null) try {
            double n=Double.parseDouble(raw.trim().replace(',', '.'));
            if (Double.isFinite(n) && n>=1 && n<=100) return (int)Math.round(n);
        } catch (NumberFormatException ignored) { }
        return 1;
    }
    private static int cell(int x,int z) { if(x<0||x>15||z<0||z>15) throw new IndexOutOfBoundsException("local coordinates must be 0..15"); return z*16+x; }
    public int chunkX(){return chunkX;} public int chunkZ(){return chunkZ;}
    public int sourceFeatureIndexAt(int x,int z){return sourceFeatureIndices[cell(x,z)];}
    public int levelsAt(int x,int z){return levels[cell(x,z)];}
    public String buildingTypeAt(int x,int z){return buildingTypes[cell(x,z)];}
    public boolean occupied(int x,int z){return sourceFeatureIndices[cell(x,z)]>=0;}
    public int coveredCells(){int n=0;for(int i:sourceFeatureIndices)if(i>=0)n++;return n;}
    public int buildingCount(){return (int)Arrays.stream(sourceFeatureIndices).filter(i->i>=0).distinct().count();}
}
