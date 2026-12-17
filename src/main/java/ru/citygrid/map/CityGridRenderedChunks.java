package ru.citygrid.map;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashSet;
import java.util.Set;

/** Persistent, dimension-scoped record of chunks rendered by automatic or manual exact-map rendering. */
public final class CityGridRenderedChunks extends SavedData {
    private static final String DATA_NAME = "citygrid_exact_rendered_chunks";
    private static final String TAG_CHUNKS = "chunks";
    private final Set<Long> rendered = new HashSet<>();

    public CityGridRenderedChunks() { }

    public static CityGridRenderedChunks get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
            CityGridRenderedChunks::load, CityGridRenderedChunks::new, DATA_NAME);
    }

    public static CityGridRenderedChunks load(CompoundTag tag) {
        CityGridRenderedChunks data = new CityGridRenderedChunks();
        for (long key : tag.getLongArray(TAG_CHUNKS)) data.rendered.add(key);
        return data;
    }

    public boolean isRendered(int chunkX, int chunkZ) {
        return rendered.contains(chunkKey(chunkX, chunkZ));
    }

    public void markRendered(int chunkX, int chunkZ) {
        if (rendered.add(chunkKey(chunkX, chunkZ))) setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        long[] keys = new long[rendered.size()];
        int i = 0;
        for (long key : rendered) keys[i++] = key;
        tag.putLongArray(TAG_CHUNKS, keys);
        return tag;
    }

    private static long chunkKey(int chunkX, int chunkZ) {
        return ((long) chunkX << 32) | (chunkZ & 0xffffffffL);
    }
}
