package ru.citygrid.map;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/** Server-thread queue that deduplicates chunk work while preserving discovery order. */
public final class LoadedChunkWorkQueue {
    public record Chunk(int x, int z) { }

    private final ArrayDeque<Chunk> queue = new ArrayDeque<>();
    private final Set<Long> queuedKeys = new HashSet<>();

    public boolean offer(int chunkX, int chunkZ) {
        long key = key(chunkX, chunkZ);
        if (!queuedKeys.add(key)) return false;
        queue.addLast(new Chunk(chunkX, chunkZ));
        return true;
    }

    public Chunk poll() {
        Chunk chunk = queue.pollFirst();
        if (chunk != null) queuedKeys.remove(key(chunk.x(), chunk.z()));
        return chunk;
    }

    public int size() { return queue.size(); }

    public void clear() {
        queue.clear();
        queuedKeys.clear();
    }

    private static long key(int x, int z) {
        return ((long) x << 32) | (z & 0xffffffffL);
    }
}
