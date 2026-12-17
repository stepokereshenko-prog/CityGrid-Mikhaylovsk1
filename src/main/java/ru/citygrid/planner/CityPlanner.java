package ru.citygrid.planner;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Deterministic city-grid layout planner. It only plans lots; a Forge worldgen adapter
 * must later validate terrain and place the selected structure templates.
 */
public final class CityPlanner {
    public record Config(int citySize, int blockSize, int roadWidth, int plazaSize,
                         int lotInset, int minLotSize, int maxLotSize) {
        public Config {
            if (citySize < 512 || citySize > 4096) throw new IllegalArgumentException("citySize must be 512..4096");
            if (blockSize < 64 || roadWidth < 8) throw new IllegalArgumentException("blockSize/roadWidth too small");
            if (plazaSize <= 0 || lotInset < 0 || minLotSize <= 0 || maxLotSize < minLotSize)
                throw new IllegalArgumentException("Invalid plaza/lot dimensions");
            if (blockSize + roadWidth > citySize) throw new IllegalArgumentException("Grid period exceeds city size");
        }
        public static Config defaultCity() {
            return new Config(2048, 192, 32, 224, 10, 48, 86);
        }
        int period() { return blockSize + roadWidth; }
    }

    private CityPlanner() {}

    public static CityPlan create(long seed, int centerX, int centerZ, Config cfg) {
        List<Lot> lots = new ArrayList<>();
        SplittableRandom random = new SplittableRandom(mix(seed, centerX, centerZ));
        int half = cfg.citySize() / 2;
        int minX = centerX - half;
        int minZ = centerZ - half;
        int maxX = minX + cfg.citySize();
        int maxZ = minZ + cfg.citySize();
        int id = 0;

        // Grid origins are aligned relative to the city center, not chunk boundaries.
        int firstGridX = Math.floorDiv(minX - centerX, cfg.period()) * cfg.period() + centerX;
        int firstGridZ = Math.floorDiv(minZ - centerZ, cfg.period()) * cfg.period() + centerZ;

        for (int gx = firstGridX; gx < maxX; gx += cfg.period()) {
            for (int gz = firstGridZ; gz < maxZ; gz += cfg.period()) {
                int bx0 = gx + cfg.roadWidth();
                int bz0 = gz + cfg.roadWidth();
                int bx1 = gx + cfg.period();
                int bz1 = gz + cfg.period();
                int x0 = Math.max(bx0, minX) + cfg.lotInset();
                int z0 = Math.max(bz0, minZ) + cfg.lotInset();
                int x1 = Math.min(bx1, maxX) - cfg.lotInset();
                int z1 = Math.min(bz1, maxZ) - cfg.lotInset();
                if (x1 - x0 < cfg.minLotSize() || z1 - z0 < cfg.minLotSize()) continue;

                // Keep a full 224x224 central civic square clear of ordinary lots.
                if (intersects(x0, z0, x1, z1,
                        centerX - cfg.plazaSize()/2, centerZ - cfg.plazaSize()/2,
                        centerX + cfg.plazaSize()/2, centerZ + cfg.plazaSize()/2)) continue;

                DistrictType district = districtFor(centerX, centerZ, x0, z0, x1, z1, cfg.citySize());
                int width = x1 - x0;
                int depth = z1 - z0;
                int targetW = clamp(cfg.minLotSize(), cfg.maxLotSize(), width - random.nextInt(0, Math.max(1, width / 5)));
                int targetD = clamp(cfg.minLotSize(), cfg.maxLotSize(), depth - random.nextInt(0, Math.max(1, depth / 5)));
                int px = x0 + Math.max(0, (width - targetW) / 2);
                int pz = z0 + Math.max(0, (depth - targetD) / 2);
                int rotation = random.nextInt(4) * 90;
                long lotSeed = random.nextLong();
                lots.add(new Lot(id++, px, pz, px + targetW, pz + targetD, district, rotation, lotSeed));
            }
        }
        return new CityPlan(seed, centerX, centerZ, cfg.citySize(), cfg.blockSize(),
                cfg.roadWidth(), cfg.plazaSize(), lots);
    }

    private static DistrictType districtFor(int cx, int cz, int x0, int z0, int x1, int z1, int citySize) {
        double nx = Math.abs(((x0 + x1) / 2.0) - cx) / (citySize / 2.0);
        double nz = Math.abs(((z0 + z1) / 2.0) - cz) / (citySize / 2.0);
        double edge = Math.max(nx, nz);
        double radius = Math.hypot(nx, nz);
        if (radius < 0.42) return DistrictType.PUBLIC;
        if (edge > 0.80) return ((Math.floorDiv(x0, 224) + Math.floorDiv(z0, 224)) & 1) == 0
                ? DistrictType.INDUSTRIAL : DistrictType.GARAGE_STORAGE;
        if (edge > 0.68 && ((Math.floorDiv(x0, 224) + 2 * Math.floorDiv(z0, 224)) & 3) == 0)
            return DistrictType.GREEN_BUFFER;
        return DistrictType.RESIDENTIAL;
    }

    private static boolean intersects(int ax0, int az0, int ax1, int az1,
                                      int bx0, int bz0, int bx1, int bz1) {
        return ax0 < bx1 && ax1 > bx0 && az0 < bz1 && az1 > bz0;
    }

    private static int clamp(int min, int max, int value) { return Math.max(min, Math.min(max, value)); }

    private static long mix(long seed, int x, int z) {
        long v = seed ^ ((long) x * 0x9E3779B97F4A7C15L) ^ ((long) z * 0xC2B2AE3D27D4EB4FL);
        v ^= v >>> 30; v *= 0xBF58476D1CE4E5B9L;
        v ^= v >>> 27; v *= 0x94D049BB133111EBL;
        return v ^ (v >>> 31);
    }
}
