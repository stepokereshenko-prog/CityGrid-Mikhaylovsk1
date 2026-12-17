package ru.citygrid.terrain;

public final class CityTerrainModelSelfTest {
    public static void main(String[] args) throws Exception {
        CityTerrainModel model = CityTerrainModel.loadMikhaylovsk();
        SrtmDemSampler dem = model.samplerForTests();

        // Four corners of the indexed OSM footprint must be inside the DEM.
        int[][] corners = {{-2553, -4886}, {-2553, 1622}, {6117, -4886}, {6117, 1622}};
        for (int[] p : corners) {
            if (!model.hasSourceElevation(p[0], p[1]))
                throw new AssertionError("OSM extent corner is outside DEM: " + p[0] + "," + p[1]);
        }

        // Calibrated full SRTM elevation extrema (250..545 m) must fit build height.
        int low = (int)Math.round(MikhaylovskDem.BASE_Y + (250 - MikhaylovskDem.REFERENCE_ELEVATION_METERS) * MikhaylovskDem.VERTICAL_SCALE);
        int high = (int)Math.round(MikhaylovskDem.BASE_Y + (545 - MikhaylovskDem.REFERENCE_ELEVATION_METERS) * MikhaylovskDem.VERTICAL_SCALE);
        if (low < -64 || high > 319) throw new AssertionError("Calibrated DEM exceeds 1.20.1 build range: " + low + ".." + high);

        // Adjacent chunks sample exactly the same world columns on their shared edge.
        ChunkTerrainHeights a = model.chunk(-1, -1);
        ChunkTerrainHeights b = model.chunk(0, -1);
        for (int z=0; z<16; z++) {
            int wx = 0, wz = -16 + z;
            if (a.surfaceY(15,z) != dem.surfaceY(-1,wz)) throw new AssertionError("left tile coordinate mismatch");
            if (b.surfaceY(0,z) != dem.surfaceY(0,wz)) throw new AssertionError("right tile coordinate mismatch");
        }

        ChunkTerrainHeights outside = model.chunk(10000, 10000);
        if (outside.fullyCoveredByDem()) throw new AssertionError("Far outside chunk incorrectly marked DEM-covered");
        if (outside.isDemCovered(0,0))
            throw new AssertionError("Outside-DEM column incorrectly marked as source-covered");
        if (outside.surfaceY(0,0) != dem.surfaceYClampedToEdge(160000, 160000))
            throw new AssertionError("Outside-DEM edge clamp policy failed");

        System.out.println("City terrain model PASS: OSM extent covered; calibrated Y=" + low + ".." + high + "; edge fallback and chunk coordinates verified");
    }
}
