package ru.citygrid.map;

import java.util.Arrays;
import java.util.List;

/** Immutable per-chunk OSM plan for roads, buildings, green areas and water. No block writes. */
public final class ChunkExactCityPlan {
    private final int chunkX, chunkZ;
    private final ChunkRoadSurfacePlan roads;
    private final ChunkBuildingFootprintPlan buildings;
    private final int[] greenSource, waterSource;

    private ChunkExactCityPlan(int chunkX, int chunkZ, ChunkRoadSurfacePlan roads,
                               ChunkBuildingFootprintPlan buildings, int[] greenSource, int[] waterSource) {
        this.chunkX=chunkX; this.chunkZ=chunkZ; this.roads=roads; this.buildings=buildings;
        this.greenSource=greenSource.clone(); this.waterSource=waterSource.clone();
    }

    public static ChunkExactCityPlan build(ChunkFeatureIndex index,int chunkX,int chunkZ,double blocksPerMetre) {
        int[] green=new int[256], water=new int[256]; Arrays.fill(green,-1); Arrays.fill(water,-1);
        List<ChunkFeatureGeometry.ClippedFeature> clipped=ChunkFeatureGeometry.queryChunk(index,chunkX,chunkZ);
        int ox=chunkX<<4, oz=chunkZ<<4;
        for(var item:clipped) {
            String kind=item.source().kind();
            if(!"green_area".equals(kind)&&!"water".equals(kind)) continue;
            int[] target="green_area".equals(kind)?green:water;
            for(var path:item.paths()) {
                if(!path.closed()||path.points().size()<4) continue;
                for(int z=0;z<16;z++) for(int x=0;x<16;x++) {
                    int cell=z*16+x;
                    if(target[cell]<0&&inside(path.points(),ox+x+0.5,oz+z+0.5))
                        target[cell]=item.source().sourceIndex();
                }
            }
        }
        return new ChunkExactCityPlan(chunkX,chunkZ,
            ChunkRoadSurfacePlan.build(index,chunkX,chunkZ,blocksPerMetre),
            ChunkBuildingFootprintPlan.build(index,chunkX,chunkZ),green,water);
    }

    private static boolean inside(List<ChunkFeatureIndex.Point> polygon,double x,double z) {
        boolean result=false;
        for(int i=0,j=polygon.size()-1;i<polygon.size();j=i++) {
            var a=polygon.get(i); var b=polygon.get(j);
            if((a.z()>z)!=(b.z()>z)&&x<(b.x()-a.x())*(z-a.z())/(b.z()-a.z())+a.x()) result=!result;
        }
        return result;
    }
    public int chunkX(){return chunkX;} public int chunkZ(){return chunkZ;}
    public ChunkRoadSurfacePlan roads(){return roads;} public ChunkBuildingFootprintPlan buildings(){return buildings;}
    public int greenSourceAt(int x,int z){return greenSource[cell(x,z)];}
    public int waterSourceAt(int x,int z){return waterSource[cell(x,z)];}
    public boolean greenAt(int x,int z){return greenSourceAt(x,z)>=0;}
    public boolean waterAt(int x,int z){return waterSourceAt(x,z)>=0;}
    public int greenCells(){return count(greenSource);} public int waterCells(){return count(waterSource);}
    private static int count(int[] a){int n=0;for(int v:a)if(v>=0)n++;return n;}
    private static int cell(int x,int z){if(x<0||x>=16||z<0||z>=16)throw new IndexOutOfBoundsException("local chunk cell must be 0..15");return z*16+x;}
}
