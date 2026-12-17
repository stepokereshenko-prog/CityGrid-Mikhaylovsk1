package ru.citygrid.planner;

/** A deterministic, axis-aligned proposal for placing an existing NBT template. */
public record StructurePlacement(
        int lotId,
        String structureId,
        String sourceMod,
        int originX,
        int originZ,
        int rotation,
        int sizeX,
        int sizeY,
        int sizeZ,
        DistrictType district,
        long seed
) {
    public StructurePlacement {
        if (structureId == null || structureId.isBlank()) throw new IllegalArgumentException("structureId is required");
        if (sourceMod == null || sourceMod.isBlank()) throw new IllegalArgumentException("sourceMod is required");
        if (rotation % 90 != 0) throw new IllegalArgumentException("rotation must be a multiple of 90 degrees");
        if (sizeX <= 0 || sizeY <= 0 || sizeZ <= 0) throw new IllegalArgumentException("template dimensions must be positive");
        if (district == null) throw new IllegalArgumentException("district is required");
        rotation = Math.floorMod(rotation, 360);
    }

    public int footprintWidth() { return rotation == 90 || rotation == 270 ? sizeZ : sizeX; }
    public int footprintDepth() { return rotation == 90 || rotation == 270 ? sizeX : sizeZ; }
    public int maxXExclusive() { return Math.addExact(originX, footprintWidth()); }
    public int maxZExclusive() { return Math.addExact(originZ, footprintDepth()); }

    public boolean intersects(StructurePlacement other) {
        return originX < other.maxXExclusive() && maxXExclusive() > other.originX
                && originZ < other.maxZExclusive() && maxZExclusive() > other.originZ;
    }
}
