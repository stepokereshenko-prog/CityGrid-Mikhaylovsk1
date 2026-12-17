package ru.citygrid.terrain;

import java.io.IOException;

/** Stable terrain facade used by the future Forge ChunkGenerator adapter. */
public final class CityTerrainModel {
    private final SrtmDemSampler dem;

    private CityTerrainModel(SrtmDemSampler dem) { this.dem = dem; }

    public static CityTerrainModel loadMikhaylovsk() throws IOException {
        return new CityTerrainModel(MikhaylovskDem.loadDefault());
    }

    public int surfaceY(int worldX, int worldZ) {
        return dem.surfaceY(worldX, worldZ);
    }

    public boolean hasSourceElevation(int worldX, int worldZ) {
        return dem.coversWorldPosition(worldX, worldZ);
    }

    public ChunkTerrainHeights chunk(int chunkX, int chunkZ) {
        return ChunkTerrainHeights.sampleWithEdgeClamp(chunkX, chunkZ, dem);
    }

    public SrtmDemSampler samplerForTests() { return dem; }
}
