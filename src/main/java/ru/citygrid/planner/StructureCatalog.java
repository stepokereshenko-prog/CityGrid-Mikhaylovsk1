package ru.citygrid.planner;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;

/** Loads NBT metadata only; actual template bytes remain in the original mods. */
public final class StructureCatalog {
    /** A deterministic fit candidate; footprint waste is measured in square blocks. */
    public record FitCandidate(StructureTemplate template, int rotation,
                               int footprintArea, int unusedLotArea) { }
    private static final String RESOURCE = "/data/citygrid/catalog/structures_metadata.csv";
    private final List<StructureTemplate> templates;

    private StructureCatalog(List<StructureTemplate> templates) { this.templates = List.copyOf(templates); }

    public static StructureCatalog loadDefault() throws IOException {
        InputStream stream = StructureCatalog.class.getResourceAsStream(RESOURCE);
        if (stream == null) throw new IOException("Missing resource " + RESOURCE);
        try (stream) { return load(new InputStreamReader(stream, StandardCharsets.UTF_8)); }
    }

    public static StructureCatalog load(java.io.Reader source) throws IOException {
        List<StructureTemplate> result = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(source)) {
            String line = reader.readLine();
            if (line == null) throw new IOException("Empty structure catalog");
            while ((line = reader.readLine()) != null) {
                String[] c = line.split(",", -1);
                if (c.length < 11 || !"ok".equals(c[10])) continue;
                try {
                    int x = Integer.parseInt(c[4]), y = Integer.parseInt(c[5]), z = Integer.parseInt(c[6]);
                    int blocks = Integer.parseInt(c[7]);
                    if (x <= 0 || y <= 0 || z <= 0) continue;
                    result.add(new StructureTemplate(c[0], c[1], c[2], c[3], x, y, z, blocks, c[9]));
                } catch (NumberFormatException ignored) {
                    // A malformed row is skipped rather than breaking world generation.
                }
            }
        }
        return new StructureCatalog(result);
    }

    public List<StructureTemplate> all() { return templates; }

    /**
     * Returns all district-compatible templates that fit, ranked by the amount of
     * unused lot area, then by height and stable structure ID. Both quarter-turn
     * orientations are considered when they differ. This is a geometric shortlist,
     * not proof that the NBT template can be safely placed in the world.
     */
    public List<FitCandidate> rankFits(Lot lot, int preferredRotation, int maxHeight) {
        if (lot == null || maxHeight <= 0) throw new IllegalArgumentException("Lot and positive maxHeight are required");
        int baseRotation = Math.floorMod(preferredRotation, 360);
        if (baseRotation % 90 != 0) throw new IllegalArgumentException("Rotation must be a multiple of 90 degrees");
        List<FitCandidate> result = new ArrayList<>();
        int lotArea = Math.multiplyExact(lot.width(), lot.depth());
        for (StructureTemplate template : templates) {
            if (!districtAllows(lot.district(), template) || template.sizeY() > maxHeight) continue;
            int[] rotations = {baseRotation, (baseRotation + 90) % 360};
            int previousX = -1, previousZ = -1;
            for (int rotation : rotations) {
                int width = template.footprintX(rotation), depth = template.footprintZ(rotation);
                if (width <= 0 || depth <= 0 || width > lot.width() || depth > lot.depth()) continue;
                if (width == previousX && depth == previousZ) continue;
                int area = Math.multiplyExact(width, depth);
                result.add(new FitCandidate(template, rotation, area, lotArea - area));
                previousX = width; previousZ = depth;
            }
        }
        result.sort((a, b) -> {
            int waste = Integer.compare(a.unusedLotArea(), b.unusedLotArea());
            if (waste != 0) return waste;
            int height = Integer.compare(a.template().sizeY(), b.template().sizeY());
            if (height != 0) return height;
            int id = a.template().structureId().compareTo(b.template().structureId());
            return id != 0 ? id : Integer.compare(a.rotation(), b.rotation());
        });
        return List.copyOf(result);
    }

    /**
     * Chooses a deterministic candidate that fits the lot. Returns empty when the
     * catalog has no honest match; callers must not force an oversized template.
     */
    public Optional<StructureTemplate> choose(Lot lot, int rotation, long seed, int maxHeight) {
        List<StructureTemplate> candidates = new ArrayList<>();
        for (StructureTemplate t : templates) {
            if (!districtAllows(lot.district(), t)) continue;
            if (t.fits(lot, rotation, maxHeight)) candidates.add(t);
        }
        if (candidates.isEmpty()) return Optional.empty();
        candidates.sort((a, b) -> a.structureId().compareTo(b.structureId()));
        return Optional.of(candidates.get(new SplittableRandom(seed).nextInt(candidates.size())));
    }

    private static boolean districtAllows(DistrictType district, StructureTemplate t) {
        String id = t.structureId().toLowerCase();
        return switch (district) {
            case PUBLIC, CENTRAL_PUBLIC -> t.roleHint().equals("civic_candidate")
                    || (t.roleHint().equals("building_candidate") && (id.contains("shop") || id.contains("hospital")));
            case RESIDENTIAL -> t.roleHint().equals("building_candidate");
            case INDUSTRIAL -> t.roleHint().equals("industrial_candidate");
            case GARAGE_STORAGE -> id.contains("garage") || id.contains("warehouse") || id.contains("storage") || id.contains("depot");
            case GREEN_BUFFER -> t.roleHint().equals("landmark_or_decoration") || t.roleHint().equals("decoration_candidate");
        };
    }
}
