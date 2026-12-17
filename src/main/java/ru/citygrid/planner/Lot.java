package ru.citygrid.planner;

/** A rectangular buildable lot in world coordinates. Max coordinates are exclusive. */
public record Lot(
        int id,
        int minX,
        int minZ,
        int maxX,
        int maxZ,
        DistrictType district,
        int rotation,
        long placementSeed
) {
    public int width() { return maxX - minX; }
    public int depth() { return maxZ - minZ; }
    public int centerX() { return minX + width() / 2; }
    public int centerZ() { return minZ + depth() / 2; }
}
