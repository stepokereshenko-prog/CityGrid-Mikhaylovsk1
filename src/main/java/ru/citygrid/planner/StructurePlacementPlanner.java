package ru.citygrid.planner;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Converts rectangular lots into deterministic NBT placement proposals; it does not edit chunks. */
public final class StructurePlacementPlanner {
    private StructurePlacementPlanner() { }

    public static StructurePlacement planLot(Lot lot, StructureCatalog catalog,
                                             int maxHeight, int diversityWindow) {
        if (lot == null || catalog == null) throw new IllegalArgumentException("lot and catalog are required");
        if (maxHeight <= 0 || diversityWindow <= 0) throw new IllegalArgumentException("limits must be positive");
        List<StructureCatalog.FitCandidate> candidates = catalog.rankFits(lot, lot.rotation(), maxHeight);
        if (candidates.isEmpty()) return null;
        int window = Math.min(diversityWindow, candidates.size());
        int selected = new java.util.SplittableRandom(lot.placementSeed()).nextInt(window);
        return toPlacement(lot, candidates.get(selected));
    }

    /**
     * Plans placements in stable lot order. If a candidate collides with an earlier
     * proposal, the next ranked candidate is tried. Lots without a collision-free
     * fit are deliberately left empty rather than forcing an overlap.
     */
    public static List<StructurePlacement> planCity(List<Lot> lots, StructureCatalog catalog,
                                                     int maxHeight, int diversityWindow) {
        if (lots == null || catalog == null) throw new IllegalArgumentException("lots and catalog are required");
        if (maxHeight <= 0 || diversityWindow <= 0) throw new IllegalArgumentException("limits must be positive");
        List<Lot> ordered = new ArrayList<>(lots);
        ordered.sort(Comparator.comparingInt(Lot::id));
        List<StructurePlacement> accepted = new ArrayList<>();
        for (Lot lot : ordered) {
            List<StructureCatalog.FitCandidate> candidates = catalog.rankFits(lot, lot.rotation(), maxHeight);
            if (candidates.isEmpty()) continue;
            int window = Math.min(diversityWindow, candidates.size());
            int start = new java.util.SplittableRandom(lot.placementSeed()).nextInt(window);
            for (int offset = 0; offset < window; offset++) {
                StructurePlacement proposal = toPlacement(lot, candidates.get((start + offset) % window));
                boolean collision = accepted.stream().anyMatch(proposal::intersects);
                if (!collision) { accepted.add(proposal); break; }
            }
        }
        return List.copyOf(accepted);
    }

    private static StructurePlacement toPlacement(Lot lot, StructureCatalog.FitCandidate fit) {
        StructureTemplate t = fit.template();
        int width = t.footprintX(fit.rotation());
        int depth = t.footprintZ(fit.rotation());
        int x = lot.minX() + (lot.width() - width) / 2;
        int z = lot.minZ() + (lot.depth() - depth) / 2;
        return new StructurePlacement(lot.id(), t.structureId(), t.sourceMod(), x, z,
                fit.rotation(), t.sizeX(), t.sizeY(), t.sizeZ(), lot.district(), lot.placementSeed());
    }
}
