package ru.citygrid.planner;

import java.util.ArrayList;
import java.util.List;

/**
 * Creates deterministic yard dressing plans using registry IDs from SBM 3.x.
 * Coordinates are world X/Z positions; Y is an offset above the sampled terrain.
 * A Forge adapter must resolve the block IDs and validate placement against
 * each block's actual shape/state before placing anything.
 */
public final class SbmYardPlanner {
    public record BlockPlacement(int x, int y, int z, String blockId,
                                 String facing, String role) {}

    private SbmYardPlanner() {}

    /** Terrain-aware courtyard plan; rejected slopes produce no placements. */
    public static List<BlockPlacement> greenCourtyard(Lot lot, TerrainAdapter.Assessment terrain) {
        if (terrain.lotId() != lot.id() || !terrain.buildable()) return List.of();
        return greenCourtyard(lot, terrain.targetY());
    }

    /** Terrain-aware garage yard plan; rejected slopes produce no placements. */
    public static List<BlockPlacement> garageYard(Lot lot, TerrainAdapter.Assessment terrain) {
        if (terrain.lotId() != lot.id() || !terrain.buildable()) return List.of();
        return garageYard(lot, terrain.targetY());
    }

    /** A small shared courtyard for green-buffer / residential pocket lots. */
    public static List<BlockPlacement> greenCourtyard(Lot lot, int groundY) {
        int w = lot.width(), d = lot.depth();
        if (w < 24 || d < 24) return List.of();
        List<BlockPlacement> out = new ArrayList<>();
        int x0 = lot.minX(), z0 = lot.minZ();
        int x1 = lot.maxX() - 1, z1 = lot.maxZ() - 1;
        int cx = lot.centerX(), cz = lot.centerZ();

        // Metal fence perimeter, leaving a four-block pedestrian entrance on the south.
        for (int x = x0 + 2; x <= x1 - 2; x += 2) {
            add(out, x, groundY, z0 + 1, "sbm:metal_zabor", "south", "courtyard_fence");
            if (Math.abs(x - cx) > 2)
                add(out, x, groundY, z1 - 1, "sbm:metal_zabor", "north", "courtyard_fence");
        }
        for (int z = z0 + 3; z <= z1 - 3; z += 2) {
            add(out, x0 + 1, groundY, z, "sbm:metal_zabor", "west", "courtyard_fence");
            add(out, x1 - 1, groundY, z, "sbm:metal_zabor", "east", "courtyard_fence");
        }

        // A short paved approach from the entrance; leave the central green area open.
        int pathEnd = Math.min(z1 - 5, z0 + Math.max(8, d / 2));
        for (int z = z0 + 2; z <= pathEnd; z++) {
            add(out, cx - 1, groundY, z, "sbm:asfalt_1", "none", "pedestrian_drive");
            add(out, cx, groundY, z, "sbm:asfalt_1", "none", "pedestrian_drive");
        }

        // Four lights and two benches; keep them away from the access opening.
        add(out, x0 + 4, groundY, z0 + 4, "sbm:fonarstolb", "north", "courtyard_light");
        add(out, x1 - 4, groundY, z0 + 4, "sbm:fonarstolb", "north", "courtyard_light");
        add(out, x0 + 4, groundY, z1 - 4, "sbm:fonarstolb", "north", "courtyard_light");
        add(out, x1 - 4, groundY, z1 - 4, "sbm:fonarstolb", "north", "courtyard_light");
        add(out, cx - 5, groundY, cz, "sbm:skamya", "east", "courtyard_bench");
        add(out, cx + 4, groundY, cz, "sbm:skamya", "west", "courtyard_bench");
        add(out, x1 - 4, groundY, z0 + 5, "sbm:musornykonteyner", "south", "waste_point");
        return List.copyOf(out);
    }

    /** Fenced service yard with an asphalt apron for the future garage row. */
    public static List<BlockPlacement> garageYard(Lot lot, int groundY) {
        int w = lot.width(), d = lot.depth();
        if (w < 32 || d < 32) return List.of();
        List<BlockPlacement> out = new ArrayList<>();
        int x0 = lot.minX(), z0 = lot.minZ();
        int x1 = lot.maxX() - 1, z1 = lot.maxZ() - 1;
        int cx = lot.centerX();

        // Side and rear security fence; front edge is open for vehicle access.
        for (int z = z0 + 2; z <= z1 - 2; z += 2) {
            add(out, x0 + 1, groundY, z, "sbm:metal_zabor", "west", "garage_yard_fence");
            add(out, x1 - 1, groundY, z, "sbm:metal_zabor", "east", "garage_yard_fence");
        }
        for (int x = x0 + 2; x <= x1 - 2; x += 2) {
            add(out, x, groundY, z1 - 1, "sbm:metal_zabor", "north", "garage_yard_fence");
        }

        // Wide apron in front of the planned garage line.
        int apronDepth = Math.min(7, Math.max(4, d / 8));
        for (int x = x0 + 3; x <= x1 - 3; x++) {
            for (int z = z0 + 2; z < z0 + 2 + apronDepth; z++) {
                add(out, x, groundY, z, "sbm:asfalt_1", "none", "garage_drive_apron");
            }
        }

        add(out, x0 + 4, groundY, z1 - 5, "sbm:fonarstolb", "north", "garage_yard_light");
        add(out, x1 - 4, groundY, z1 - 5, "sbm:fonarstolb", "north", "garage_yard_light");
        add(out, x1 - 4, groundY, z0 + apronDepth + 4, "sbm:musornykonteyner", "south", "garage_waste_point");
        return List.copyOf(out);
    }

    private static void add(List<BlockPlacement> out, int x, int y, int z,
                            String id, String facing, String role) {
        out.add(new BlockPlacement(x, y, z, id, facing, role));
    }
}
