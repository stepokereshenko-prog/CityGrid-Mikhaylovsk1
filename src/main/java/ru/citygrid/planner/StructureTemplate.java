package ru.citygrid.planner;

/** Metadata for an NBT structure kept in its original dependency mod JAR. */
public record StructureTemplate(
        String sourceMod,
        String structureId,
        String category,
        String jarPath,
        int sizeX,
        int sizeY,
        int sizeZ,
        int blockEntries,
        String roleHint
) {
    public int footprintX(int rotation) { return (rotation == 90 || rotation == 270) ? sizeZ : sizeX; }
    public int footprintZ(int rotation) { return (rotation == 90 || rotation == 270) ? sizeX : sizeZ; }
    public boolean fits(Lot lot, int rotation, int maxHeight) {
        return sizeY <= maxHeight && footprintX(rotation) <= lot.width() && footprintZ(rotation) <= lot.depth();
    }
}
