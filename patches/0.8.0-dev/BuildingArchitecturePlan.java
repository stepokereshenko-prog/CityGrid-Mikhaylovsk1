package ru.citygrid.map;

import java.util.List;
import java.util.Locale;

/**
 * Deterministic, Minecraft-independent architectural interpretation of OSM building tags.
 * It intentionally uses conservative fallbacks because most imported buildings have sparse tags.
 */
public final class BuildingArchitecturePlan {
    public enum Facade { RESIDENTIAL, APARTMENT, COMMERCIAL, PUBLIC, INDUSTRIAL, RELIGIOUS, UTILITY }
    public enum Roof { FLAT, GABLED, HIPPED, MANSARD }
    public enum RoofMaterial { DEFAULT, RED, BROWN, METAL }
    public enum WallMaterial { DEFAULT, BRICK, WOOD, STONE, CONCRETE, METAL, GLASS }

    public record Style(Facade facade, Roof roof, RoofMaterial roofMaterial, WallMaterial wallMaterial,
                        int levels, boolean windows, int windowPhase,
                        int doorX, int doorZ) {
        public boolean isDoorCell(int worldX, int worldZ) {
            return doorX != Integer.MIN_VALUE && worldX == doorX && worldZ == doorZ;
        }

        /** 0..2 block roof rise; a stepped approximation suitable for chunk-local placement. */
        public int roofRiseAt(int worldX, int worldZ, ChunkFeatureIndex.Bounds bounds) {
            if (roof == Roof.FLAT) return 0;
            double width = Math.max(1.0, bounds.maxX() - bounds.minX());
            double depth = Math.max(1.0, bounds.maxZ() - bounds.minZ());
            double nx = normalizedDistance(worldX + 0.5, bounds.minX(), bounds.maxX());
            double nz = normalizedDistance(worldZ + 0.5, bounds.minZ(), bounds.maxZ());
            double rise;
            if (roof == Roof.GABLED) {
                rise = (depth <= width) ? nz : nx;
            } else {
                rise = Math.min(nx, nz);
            }
            return Math.max(0, Math.min(2, (int) Math.round(rise * 2.0)));
        }
    }

    private BuildingArchitecturePlan() { }

    public static Style from(ChunkFeatureIndex.Feature feature) {
        String building = lower(feature.tag("building"));
        String amenity = lower(feature.tag("amenity"));
        String shop = lower(feature.tag("shop"));
        String office = lower(feature.tag("office"));
        String industrial = lower(feature.tag("industrial"));
        String roofShape = lower(feature.tag("roof:shape"));

        Facade facade;
        if ("place_of_worship".equals(amenity) || "church".equals(building)) {
            facade = Facade.RELIGIOUS;
        } else if (containsAny(building, "industrial", "warehouse", "factory") || !industrial.isEmpty()) {
            facade = Facade.INDUSTRIAL;
        } else if (containsAny(building, "school", "hospital", "civic", "public", "kindergarten")
                || containsAny(amenity, "school", "college", "clinic", "hospital", "library", "cinema", "kindergarten", "public_building")
                || !office.isEmpty()) {
            facade = Facade.PUBLIC;
        } else if (containsAny(building, "commercial", "retail", "office") || !shop.isEmpty()) {
            facade = Facade.COMMERCIAL;
        } else if (containsAny(building, "apartments", "residential", "terrace", "semidetached_house")) {
            facade = Facade.APARTMENT;
        } else if (containsAny(building, "house", "detached", "bungalow", "cabin", "yes")) {
            facade = Facade.RESIDENTIAL;
        } else {
            facade = Facade.UTILITY;
        }

        Roof roof = switch (roofShape) {
            case "hipped" -> Roof.HIPPED;
            case "mansard" -> Roof.MANSARD;
            case "gabled", "pyramidal", "saltbox" -> Roof.GABLED;
            case "flat" -> Roof.FLAT;
            default -> switch (facade) {
                case RESIDENTIAL, RELIGIOUS -> Roof.GABLED;
                case APARTMENT, COMMERCIAL, PUBLIC, INDUSTRIAL, UTILITY -> Roof.FLAT;
            };
        };
        WallMaterial wallMaterial = switch (lower(feature.tag("building:material"))) {
            case "brick", "bricks" -> WallMaterial.BRICK;
            case "wood", "timber" -> WallMaterial.WOOD;
            case "stone", "masonry" -> WallMaterial.STONE;
            case "concrete" -> WallMaterial.CONCRETE;
            case "metal", "steel", "corrugated_steel" -> WallMaterial.METAL;
            case "glass" -> WallMaterial.GLASS;
            default -> WallMaterial.DEFAULT;
        };
        RoofMaterial roofMaterial = switch (lower(feature.tag("roof:colour"))) {
            case "red", "terracotta" -> RoofMaterial.RED;
            case "brown", "brow" -> RoofMaterial.BROWN;
            case "grey", "gray", "metal", "silver" -> RoofMaterial.METAL;
            default -> switch (lower(feature.tag("roof:material"))) {
                case "metal", "steel", "corrugated_steel" -> RoofMaterial.METAL;
                default -> RoofMaterial.DEFAULT;
            };
        };

        int defaultLevels = switch (facade) {
            case APARTMENT -> 5;
            case COMMERCIAL, PUBLIC -> 2;
            case RELIGIOUS -> 3;
            default -> 1;
        };
        int levels = parseLevels(feature.tag("building:levels"), feature.tag("levels"), defaultLevels);
        boolean windows = !containsAny(building, "garage", "garages", "shed", "hut", "roof", "carport", "storage_tank")
                && !"shelter".equals(amenity);
        int phase = Math.floorMod((feature.osmType() + ":" + feature.osmId()).hashCode(), 4);
        int[] door = doorAnchor(feature.geometry());
        return new Style(facade, roof, roofMaterial, wallMaterial, levels, windows, phase, door[0], door[1]);
    }

    private static int[] doorAnchor(List<ChunkFeatureIndex.Point> geometry) {
        if (geometry == null || geometry.size() < 4) return new int[]{Integer.MIN_VALUE, Integer.MIN_VALUE};
        double longest = -1;
        ChunkFeatureIndex.Point edgeA = null;
        ChunkFeatureIndex.Point edgeB = null;
        double areaTwice = 0;
        for (int i = 0; i < geometry.size(); i++) {
            ChunkFeatureIndex.Point a = geometry.get(i);
            ChunkFeatureIndex.Point b = geometry.get((i + 1) % geometry.size());
            double dx = b.x() - a.x();
            double dz = b.z() - a.z();
            double lengthSquared = dx * dx + dz * dz;
            if (lengthSquared > longest) {
                longest = lengthSquared;
                edgeA = a;
                edgeB = b;
            }
            areaTwice += a.x() * b.z() - b.x() * a.z();
        }
        if (edgeA == null || longest <= 0) return new int[]{Integer.MIN_VALUE, Integer.MIN_VALUE};

        double dx = edgeB.x() - edgeA.x();
        double dz = edgeB.z() - edgeA.z();
        double length = Math.sqrt(longest);
        // Move half a block inward from the longest exterior edge, then snap to a
        // real boundary cell. This avoids doors landing outside diagonal footprints.
        double normalX = areaTwice >= 0 ? -dz / length : dz / length;
        double normalZ = areaTwice >= 0 ? dx / length : -dx / length;
        double targetX = (edgeA.x() + edgeB.x()) * 0.5 + normalX * 0.5;
        double targetZ = (edgeA.z() + edgeB.z()) * 0.5 + normalZ * 0.5;
        int baseX = (int) Math.round(targetX - 0.5);
        int baseZ = (int) Math.round(targetZ - 0.5);
        double bestDistance = Double.POSITIVE_INFINITY;
        int bestX = Integer.MIN_VALUE;
        int bestZ = Integer.MIN_VALUE;
        for (int z = baseZ - 2; z <= baseZ + 2; z++) {
            for (int x = baseX - 2; x <= baseX + 2; x++) {
                if (!inside(geometry, x + 0.5, z + 0.5)) continue;
                boolean boundary = !inside(geometry, x - 0.5, z + 0.5)
                    || !inside(geometry, x + 1.5, z + 0.5)
                    || !inside(geometry, x + 0.5, z - 0.5)
                    || !inside(geometry, x + 0.5, z + 1.5);
                if (!boundary) continue;
                double ddx = x + 0.5 - targetX;
                double ddz = z + 0.5 - targetZ;
                double distance = ddx * ddx + ddz * ddz;
                if (distance < bestDistance) {
                    bestDistance = distance;
                    bestX = x;
                    bestZ = z;
                }
            }
        }
        if (bestX != Integer.MIN_VALUE) return new int[]{bestX, bestZ};
        return new int[]{(int) Math.floor((edgeA.x() + edgeB.x()) * 0.5),
            (int) Math.floor((edgeA.z() + edgeB.z()) * 0.5)};
    }

    private static boolean inside(List<ChunkFeatureIndex.Point> polygon, double x, double z) {
        boolean result = false;
        for (int i = 0, j = polygon.size() - 1; i < polygon.size(); j = i++) {
            ChunkFeatureIndex.Point a = polygon.get(i);
            ChunkFeatureIndex.Point b = polygon.get(j);
            if ((a.z() > z) != (b.z() > z)
                    && x < (b.x() - a.x()) * (z - a.z()) / (b.z() - a.z()) + a.x()) {
                result = !result;
            }
        }
        return result;
    }

    private static int parseLevels(String first, String second, int fallback) {
        for (String raw : new String[]{first, second}) {
            if (raw == null) continue;
            try {
                String normalized = raw.trim().replace(',', '.');
                if (normalized.contains("|")) normalized = normalized.substring(0, normalized.indexOf('|'));
                double value = Double.parseDouble(normalized);
                if (Double.isFinite(value) && value >= 1 && value <= 100) {
                    return Math.max(1, Math.min(12, (int) Math.round(value)));
                }
            } catch (NumberFormatException ignored) { }
        }
        return fallback;
    }

    private static double normalizedDistance(double value, double min, double max) {
        double half = Math.max(0.5, (max - min) * 0.5);
        double center = (min + max) * 0.5;
        return Math.max(0, Math.min(1, 1.0 - Math.abs(value - center) / half));
    }

    private static boolean containsAny(String value, String... candidates) {
        for (String candidate : candidates) if (candidate.equals(value)) return true;
        return false;
    }

    private static String lower(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }
}
