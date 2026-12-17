package ru.citygrid.map;

import java.util.List;
import java.util.Map;

public final class ChunkBuildingFootprintPlanSelfTest {
    public static void main(String[] args) {
        var polygon=List.of(new ChunkFeatureIndex.Point(2,2),new ChunkFeatureIndex.Point(10,2),new ChunkFeatureIndex.Point(10,8),new ChunkFeatureIndex.Point(2,8),new ChunkFeatureIndex.Point(2,2));
        var bounds=new ChunkFeatureIndex.Bounds(2,2,10,8);
        var f=new ChunkFeatureIndex.Feature(0,"way","building-1","building","Test",Map.of("building","apartments","building:levels","3"),polygon,true,bounds);
        var index=new ChunkFeatureIndex(256,Map.of(ChunkFeatureIndex.packRegion(0,0),new int[]{0}),List.of(f));
        var plan=ChunkBuildingFootprintPlan.build(index,0,0);
        if(plan.coveredCells()!=48) throw new AssertionError("expected 48 cells, got "+plan.coveredCells());
        if(plan.buildingCount()!=1 || !plan.occupied(3,3) || plan.occupied(0,0)) throw new AssertionError("footprint occupancy mismatch");
        if(plan.levelsAt(3,3)!=3 || !"apartments".equals(plan.buildingTypeAt(3,3))) throw new AssertionError("building metadata mismatch");
        var negative=ChunkBuildingFootprintPlan.build(index,-1,0);
        if(negative.coveredCells()!=0) throw new AssertionError("negative chunk should be empty");
        System.out.println("ChunkBuildingFootprintPlanSelfTest PASS; cells="+plan.coveredCells()+", buildings="+plan.buildingCount());
    }
}
