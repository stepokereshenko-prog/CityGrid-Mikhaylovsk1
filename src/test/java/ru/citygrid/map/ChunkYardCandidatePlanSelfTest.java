package ru.citygrid.map;

import java.util.List;
import java.util.Map;

public final class ChunkYardCandidatePlanSelfTest {
    public static void main(String[] args) {
        var buildingPolygon = List.of(new ChunkFeatureIndex.Point(5, 5), new ChunkFeatureIndex.Point(9, 5),
            new ChunkFeatureIndex.Point(9, 9), new ChunkFeatureIndex.Point(5, 9), new ChunkFeatureIndex.Point(5, 5));
        var roadLine = List.of(new ChunkFeatureIndex.Point(0, 3), new ChunkFeatureIndex.Point(15, 3));
        var building = new ChunkFeatureIndex.Feature(0, "way", "b1", "building", "house",
            Map.of("building", "house", "building:levels", "1"), buildingPolygon, true,
            new ChunkFeatureIndex.Bounds(5, 5, 9, 9));
        var road = new ChunkFeatureIndex.Feature(1, "way", "r1", "road", "residential",
            Map.of("highway", "residential"), roadLine, false,
            new ChunkFeatureIndex.Bounds(0, 3, 15, 3));
        var index = new ChunkFeatureIndex(256,
            Map.of(ChunkFeatureIndex.packRegion(0, 0), new int[]{0, 1}), List.of(building, road));
        var buildings = ChunkBuildingFootprintPlan.build(index, 0, 0);
        var roads = ChunkRoadSurfacePlan.build(index, 0, 0);
        var plan = ChunkYardCandidatePlan.build(buildings, roads);
        if (plan.kindAt(6, 6) != ChunkYardCandidatePlan.CellKind.BUILDING) throw new AssertionError("building cell lost");
        if (plan.kindAt(6, 3) != ChunkYardCandidatePlan.CellKind.ROAD) throw new AssertionError("road cell lost");
        if (plan.yardCandidateCells() == 0) throw new AssertionError("expected yard candidate cells");
        if (plan.kindAt(15, 15) != ChunkYardCandidatePlan.CellKind.OPEN) throw new AssertionError("remote open cell misclassified");
        boolean mismatchRejected = false;
        try { ChunkYardCandidatePlan.build(buildings, ChunkRoadSurfacePlan.build(index, 1, 0)); }
        catch (IllegalArgumentException expected) { mismatchRejected = true; }
        if (!mismatchRejected) throw new AssertionError("different chunks must be rejected");

        // A building whose footprint begins in the eastern neighbor must still
        // influence yard classification in the last cells of the current chunk.
        var edgeBuildingPolygon = List.of(new ChunkFeatureIndex.Point(16, 5), new ChunkFeatureIndex.Point(20, 5),
            new ChunkFeatureIndex.Point(20, 9), new ChunkFeatureIndex.Point(16, 9), new ChunkFeatureIndex.Point(16, 5));
        var edgeBuilding = new ChunkFeatureIndex.Feature(0, "way", "edge-b", "building", "edge house",
            Map.of("building", "house"), edgeBuildingPolygon, true,
            new ChunkFeatureIndex.Bounds(16, 5, 20, 9));
        var edgeIndex = new ChunkFeatureIndex(256,
            Map.of(ChunkFeatureIndex.packRegion(0, 0), new int[]{0}), List.of(edgeBuilding));
        var centerBuildings = ChunkBuildingFootprintPlan.build(edgeIndex, 0, 0);
        var centerRoads = ChunkRoadSurfacePlan.build(edgeIndex, 0, 0);
        var eastBuildings = ChunkBuildingFootprintPlan.build(edgeIndex, 1, 0);
        var eastRoads = ChunkRoadSurfacePlan.build(edgeIndex, 1, 0);
        var bNeighborhood = new java.util.HashMap<Long, ChunkBuildingFootprintPlan>();
        var rNeighborhood = new java.util.HashMap<Long, ChunkRoadSurfacePlan>();
        bNeighborhood.put(ChunkYardCandidatePlan.chunkKey(0, 0), centerBuildings);
        bNeighborhood.put(ChunkYardCandidatePlan.chunkKey(1, 0), eastBuildings);
        rNeighborhood.put(ChunkYardCandidatePlan.chunkKey(0, 0), centerRoads);
        rNeighborhood.put(ChunkYardCandidatePlan.chunkKey(1, 0), eastRoads);
        var crossBorder = ChunkYardCandidatePlan.build(centerBuildings, centerRoads, bNeighborhood, rNeighborhood);
        if (crossBorder.kindAt(15, 7) != ChunkYardCandidatePlan.CellKind.YARD_CANDIDATE)
            throw new AssertionError("neighboring building must influence edge yard candidate");
        var isolated = ChunkYardCandidatePlan.build(centerBuildings, centerRoads);
        if (isolated.kindAt(15, 7) != ChunkYardCandidatePlan.CellKind.OPEN)
            throw new AssertionError("single-chunk compatibility path unexpectedly sees neighbor");

        // The same lookup must work across the west edge at negative world X.
        var westPolygon = List.of(new ChunkFeatureIndex.Point(-4, 5), new ChunkFeatureIndex.Point(0, 5),
            new ChunkFeatureIndex.Point(0, 9), new ChunkFeatureIndex.Point(-4, 9), new ChunkFeatureIndex.Point(-4, 5));
        var westBuilding = new ChunkFeatureIndex.Feature(0, "way", "west-b", "building", "west house",
            Map.of("building", "house"), westPolygon, true,
            new ChunkFeatureIndex.Bounds(-4, 5, 0, 9));
        var westIndex = new ChunkFeatureIndex(256,
            Map.of(ChunkFeatureIndex.packRegion(-1, 0), new int[]{0}), List.of(westBuilding));
        var zeroBuildings = ChunkBuildingFootprintPlan.build(westIndex, 0, 0);
        var zeroRoads = ChunkRoadSurfacePlan.build(westIndex, 0, 0);
        var westBuildings = ChunkBuildingFootprintPlan.build(westIndex, -1, 0);
        var westRoads = ChunkRoadSurfacePlan.build(westIndex, -1, 0);
        var westB = Map.of(ChunkYardCandidatePlan.chunkKey(0, 0), zeroBuildings,
            ChunkYardCandidatePlan.chunkKey(-1, 0), westBuildings);
        var westR = Map.of(ChunkYardCandidatePlan.chunkKey(0, 0), zeroRoads,
            ChunkYardCandidatePlan.chunkKey(-1, 0), westRoads);
        var negativeBorder = ChunkYardCandidatePlan.build(zeroBuildings, zeroRoads, westB, westR);
        if (negativeBorder.kindAt(0, 7) != ChunkYardCandidatePlan.CellKind.YARD_CANDIDATE)
            throw new AssertionError("negative-coordinate neighbor lookup failed");
        // Connected-region analysis: a substantial candidate ring around a mapped building
        // crosses into the centre chunk and is grouped consistently in the 3x3 window.
        var largePolygon = List.of(new ChunkFeatureIndex.Point(20, 20), new ChunkFeatureIndex.Point(28, 20),
            new ChunkFeatureIndex.Point(28, 28), new ChunkFeatureIndex.Point(20, 28), new ChunkFeatureIndex.Point(20, 20));
        var largeBuilding = new ChunkFeatureIndex.Feature(0, "way", "large-b", "building", "large house",
            Map.of("building", "house"), largePolygon, true, new ChunkFeatureIndex.Bounds(20, 20, 28, 28));
        var accessRoad = new ChunkFeatureIndex.Feature(1, "way", "access-road", "road", "residential",
            Map.of("highway", "residential"), List.of(new ChunkFeatureIndex.Point(17, 0),
                new ChunkFeatureIndex.Point(17, 48)), false, new ChunkFeatureIndex.Bounds(17, 0, 17, 48));
        var regionIndex = new ChunkFeatureIndex(256,
            Map.of(ChunkFeatureIndex.packRegion(0, 0), new int[]{0, 1}), List.of(largeBuilding, accessRoad));
        var allB = new java.util.HashMap<Long, ChunkBuildingFootprintPlan>();
        var allR = new java.util.HashMap<Long, ChunkRoadSurfacePlan>();
        for (int cz = 0; cz <= 2; cz++) for (int cx = 0; cx <= 2; cx++) {
            allB.put(ChunkYardCandidatePlan.chunkKey(cx, cz), ChunkBuildingFootprintPlan.build(regionIndex, cx, cz));
            allR.put(ChunkYardCandidatePlan.chunkKey(cx, cz), ChunkRoadSurfacePlan.build(regionIndex, cx, cz));
        }
        var allY = new java.util.HashMap<Long, ChunkYardCandidatePlan>();
        for (int cz = 0; cz <= 2; cz++) for (int cx = 0; cx <= 2; cx++) {
            var localB = new java.util.HashMap<Long, ChunkBuildingFootprintPlan>();
            var localR = new java.util.HashMap<Long, ChunkRoadSurfacePlan>();
            for (int nz = Math.max(0, cz - 1); nz <= Math.min(2, cz + 1); nz++)
                for (int nx = Math.max(0, cx - 1); nx <= Math.min(2, cx + 1); nx++) {
                    long key = ChunkYardCandidatePlan.chunkKey(nx, nz);
                    localB.put(key, allB.get(key)); localR.put(key, allR.get(key));
                }
            long key = ChunkYardCandidatePlan.chunkKey(cx, cz);
            allY.put(key, ChunkYardCandidatePlan.build(allB.get(key), allR.get(key), localB, localR));
        }
        var regions = ChunkYardRegionPlan.build(1, 1, allY);
        if (regions.regionsTouchingCenter().isEmpty()) throw new AssertionError("expected a connected yard region touching center chunk");
        if (regions.regionIdAt(13, 13) == 0) throw new AssertionError("cross-chunk yard region label missing in center chunk");
        if (regions.count(ChunkYardRegionPlan.RegionKind.GARAGE_ZONE_CANDIDATE) == 0
                && regions.count(ChunkYardRegionPlan.RegionKind.COURTYARD_CANDIDATE) == 0)
            throw new AssertionError("expected a usable courtyard or garage-zone candidate");
        var access = ChunkYardAccessPlan.build(regions, allR);
        if (access.regionsWithAccess() == 0 || access.accesses().isEmpty())
            throw new AssertionError("expected at least one candidate region with road access");
        for (var point : access.accesses()) {
            if (point.roadClass() == ChunkRoadSurfacePlan.RoadClass.NONE)
                throw new AssertionError("access point must touch a mapped road");
        }

        System.out.println("ChunkYardCandidatePlanSelfTest PASS; yard=" + plan.yardCandidateCells()
            + ", frontage=" + plan.frontageCells() + ", cross-border=positive/negative PASS, connected-regions="
            + regions.regionsTouchingCenter().size() + ", road-access-regions=" + access.regionsWithAccess());
    }
}
