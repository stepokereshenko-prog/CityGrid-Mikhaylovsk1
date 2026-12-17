package ru.citygrid.map;

public final class LoadedChunkWorkQueueSelfTest {
    public static void main(String[] args) {
        LoadedChunkWorkQueue queue = new LoadedChunkWorkQueue();
        assert queue.offer(-12, 7);
        assert !queue.offer(-12, 7);
        assert queue.offer(3, -9);
        assert queue.size() == 2;
        LoadedChunkWorkQueue.Chunk first = queue.poll();
        assert first.x() == -12 && first.z() == 7;
        assert queue.offer(-12, 7); // polling releases the de-duplication key
        LoadedChunkWorkQueue.Chunk second = queue.poll();
        assert second.x() == 3 && second.z() == -9;
        queue.clear();
        assert queue.size() == 0;
        assert queue.poll() == null;
        System.out.println("LoadedChunkWorkQueueSelfTest passed");
    }
}
