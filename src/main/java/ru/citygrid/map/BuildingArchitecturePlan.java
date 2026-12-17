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
    public enum RoofMaterial { DEFAULT, RED, BROWN, ORANGE, GRAY, GREEN, BLUE, BLACK, METAL }
    public enum WallMaterial { DEFAULT, BRICK, WOOD, STONE, CONCRETE, METAL, GLASS,
        WHITE, LIGHT_GRAY, GRAY, BLACK, RED, ORANGE, YELLOW, GREEN, BLUE, BROWN }

    public record Style(Facade facade, Roof roof, RoofMaterial roofMaterial, WallMaterial wallMaterial,
                        int levels, int heightBlocks, int roofHeightBlocks, boolean windows, int windowPhase,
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

        if ("yes".equals(building)) {
            double footprintArea = footprintArea(feature);
            double width = Math.max(1.0, feature.bounds().maxX() - feature.bounds().minX());
            double depth = Math.max(1.0, feature.bounds().maxZ() - feature.bounds().minZ());
            double elongation = Math.max(width, depth) / Math.min(width, depth);
            if (footprintArea >= 180.0 && elongation < 3.2) facade = Facade.APARTMENT;
            else if (footprintArea >= 350.0 && elongation >= 3.2) facade = Facade.INDUSTRIAL;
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
        // Explicit construction material wins over colour. OSM colour tags are
        // still useful when no material was mapped, especially for residential facades.
        WallMaterial wallMaterial = switch (lower(feature.tag("building:material"))) {
            case "brick", "bricks" -> WallMaterial.BRICK;
            case "wood", "timber" -> WallMaterial.WOOD;
            case "stone", "masonry" -> WallMaterial.STONE;
            case "concrete" -> WallMaterial.CONCRETE;
            case "metal", "steel", "corrugated_steel" -> WallMaterial.METAL;
            case "glass" -> WallMaterial.GLASS;
            default -> WallMaterial.DEFAULT;
        };
        if (wallMaterial == WallMaterial.DEFAULT) {
            wallMaterial = wallColour(feature.tag("building:colour"), feature.tag("colour"));
        }
        RoofMaterial roofMaterial = roofMaterial(feature.tag("roof:colour"), feature.tag("roof:material"));

        int defaultLevels = switch (facade) {
            case APARTMENT -> 5;
            case COMMERCIAL, PUBLIC -> 2;
            case RELIGIOUS -> 3;
            default -> 1;
        };
        // A large share of the imported city is mapped only as building=yes.
        // Infer a cautious storey count from its real OSM footprint instead of
        // rendering every untagged apartment block as a one-storey shed.
        if ("yes".equals(building)) {
            // Preserve semantic defaults when a more specific OSM tag identifies
            // a shop or public building. Footprint-based inference is reserved for
            // generic buildings whose use is otherwise unknown (and residences).
            defaultLevels = switch (facade) {
                case COMMERCIAL, PUBLIC -> 2;
                case RELIGIOUS -> 3;
                case INDUSTRIAL, UTILITY -> 1;
                case APARTMENT, RESIDENTIAL -> inferGenericBuildingLevels(feature);
            };
        }
        int levels = parseLevels(feature.tag("building:levels"), feature.tag("levels"), defaultLevels);
        // OSM `height` describes the whole building, including its roof. Keep
        // wall height and roof rise separate so pitched roofs do not inflate the
        // mapped building height a second time.
        int defaultRoofHeight = roof == Roof.FLAT ? 0 : 2;
        int roofHeight = parseRoofHeight(feature.tag("roof:height"), defaultRoofHeight);
        roofHeight = roof == Roof.FLAT ? 0 : Math.max(1, Math.min(6, roofHeight));
        int totalHeight = parseHeight(feature.tag("height"), levels * 3 + roofHeight);
        int heightBlocks = Math.max(3, totalHeight - roofHeight);
        boolean windows = !containsAny(building, "garage", "garages", "shed", "hut", "roof", "carport", "storage_tank")
                && !"shelter".equals(amenity);
        int phase = Math.floorMod((feature.osmType() + ":" + feature.osmId()).hashCode(), 4);
        int[] door = doorAnchor(feature.geometry());
        return new Style(facade, roof, roofMaterial, wallMaterial, levels, heightBlocks, roofHeight, windows, phase, door[0], door[1]);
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



    private static int inferGenericBuildingLevels(ChunkFeatureIndex.Feature feature) {
        double area = footprintArea(feature);
        if (area >= 1200.0) return 5;
        if (area >= 700.0) return 4;
        if (area >= 350.0) return 3;
        if (area >= 180.0) return 2;
        return 1;
    }

    private static double footprintArea(ChunkFeatureIndex.Feature feature) {
        double area = 0.0;
        List<List<ChunkFeatureIndex.Point>> rings = feature.outerRings();
        if (!rings.isEmpty()) {
            for (List<ChunkFeatureIndex.Point> ring : rings) area += Math.abs(polygonArea(ring));
        } else {
            area = Math.abs(polygonArea(feature.geometry()));
        }
        return area;
    }

    private static double polygonArea(List<ChunkFeatureIndex.Point> points) {
        if (points == null || points.size() < 3) return 0.0;
        double twiceArea = 0.0;
        for (int i = 0; i < points.size(); i++) {
            ChunkFeatureIndex.Point a = points.get(i);
            ChunkFeatureIndex.Point b = points.get((i + 1) % points.size());
            twiceArea += a.x() * b.z() - b.x() * a.z();
        }
        return twiceArea * 0.5;
    }

    private static WallMaterial wallColour(String primary, String fallback) {
        WallMaterial parsed = parseWallColour(primary);
        return parsed != WallMaterial.DEFAULT ? parsed : parseWallColour(fallback);
    }

    private static WallMaterial parseWallColour(String raw) {
        String value = lower(raw).replace(" ", "").replace("_", "");
        if (value.isEmpty()) return WallMaterial.DEFAULT;
        if (value.startsWith("#")) {
            int rgb = parseHexColour(value);
            if (rgb >= 0) {
                int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
                if (r < 55 && g < 55 && b < 55) return WallMaterial.BLACK;
                if (r > 215 && g > 215 && b > 215) return WallMaterial.WHITE;
                if (r > g * 1.35 && r > b * 1.25) return g > 90 ? WallMaterial.ORANGE : WallMaterial.RED;
                if (g > r * 1.2 && g > b * 1.15) return WallMaterial.GREEN;
                if (b > r * 1.2 && b > g * 1.1) return WallMaterial.BLUE;
                if (r > 125 && g > 90 && b < 100) return WallMaterial.BROWN;
                if (r > 170 && g > 150 && b > 120) return WallMaterial.LIGHT_GRAY;
                return WallMaterial.GRAY;
            }
        }
        return switch (value) {
            case "white", "ivory", "beige", "cream" -> WallMaterial.WHITE;
            case "silver", "lightgray", "lightgrey" -> WallMaterial.LIGHT_GRAY;
            case "gray", "grey", "darkgray", "darkgrey" -> WallMaterial.GRAY;
            case "black" -> WallMaterial.BLACK;
            case "red", "maroon" -> WallMaterial.RED;
            case "orange" -> WallMaterial.ORANGE;
            case "yellow" -> WallMaterial.YELLOW;
            case "green", "darkgreen" -> WallMaterial.GREEN;
            case "blue", "navy" -> WallMaterial.BLUE;
            case "brown", "tan" -> WallMaterial.BROWN;
            default -> WallMaterial.DEFAULT;
        };
    }

    private static RoofMaterial roofMaterial(String colour, String material) {
        String value = lower(colour).replace(" ", "").replace("_", "");
        if (!value.isEmpty()) {
            if (value.startsWith("#")) {
                int rgb = parseHexColour(value);
                if (rgb >= 0) {
                    int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
                    if (r < 55 && g < 55 && b < 55) return RoofMaterial.BLACK;
                    if (r > g * 1.35 && r > b * 1.25) return g > 90 ? RoofMaterial.ORANGE : RoofMaterial.RED;
                    if (g > r * 1.2 && g > b * 1.15) return RoofMaterial.GREEN;
                    if (b > r * 1.2 && b > g * 1.1) return RoofMaterial.BLUE;
                    if (r > 125 && g > 90 && b < 100) return RoofMaterial.BROWN;
                    return RoofMaterial.GRAY;
                }
            }
            switch (value) {
                case "red", "terracotta", "maroon" -> { return RoofMaterial.RED; }
                case "brown", "brow", "tan" -> { return RoofMaterial.BROWN; }
                case "orange" -> { return RoofMaterial.ORANGE; }
                case "green" -> { return RoofMaterial.GREEN; }
                case "blue" -> { return RoofMaterial.BLUE; }
                case "black" -> { return RoofMaterial.BLACK; }
                case "grey", "gray", "silver", "white" -> { return RoofMaterial.GRAY; }
            }
        }
        return switch (lower(material)) {
            case "metal", "steel", "corrugated_steel" -> RoofMaterial.METAL;
            default -> RoofMaterial.DEFAULT;
        };
    }

    private static int parseHexColour(String value) {
        try {
            String hex = value.substring(1);
            if (hex.length() == 3) {
                hex = "" + hex.charAt(0) + hex.charAt(0) + hex.charAt(1)
                    + hex.charAt(1) + hex.charAt(2) + hex.charAt(2);
            }
            if (hex.length() != 6) return -1;
            return Integer.parseInt(hex, 16);
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    private static int parseRoofHeight(String raw, int fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try {
            String normalized = raw.trim().toLowerCase(Locale.ROOT).replace(',', '.');
            double multiplier = 1.0;
            if (normalized.endsWith("ft") || normalized.endsWith("feet")) {
                multiplier = 0.3048;
                normalized = normalized.replace("feet", "").replace("ft", "").trim();
            } else if (normalized.endsWith("m")) {
                normalized = normalized.substring(0, normalized.length() - 1).trim();
            }
            double metres = Double.parseDouble(normalized) * multiplier;
            if (!Double.isFinite(metres) || metres < 0.5 || metres > 20.0) return fallback;
            return Math.max(1, Math.min(6, (int) Math.round(metres)));
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static int parseHeight(String raw, int fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try {
            String normalized = raw.trim().toLowerCase(Locale.ROOT).replace(',', '.');
            double multiplier = 1.0;
            if (normalized.endsWith("ft") || normalized.endsWith("feet")) {
                multiplier = 0.3048;
                normalized = normalized.replace("feet", "").replace("ft", "").trim();
            } else if (normalized.endsWith("m")) {
                normalized = normalized.substring(0, normalized.length() - 1).trim();
            }
            double metres = Double.parseDouble(normalized) * multiplier;
            if (!Double.isFinite(metres) || metres < 2.5 || metres > 150.0) return fallback;
            return Math.max(3, Math.min(48, (int) Math.round(metres)));
        } catch (NumberFormatException ignored) {
            return fallback;
        }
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
