#!/usr/bin/env python3
"""Export CityGrid OSM v2 features as a Lost Cities predefined-city asset.

Lost Cities predefined buildings and streets occupy whole 16x16 chunks. This
exporter therefore creates a chunk-level approximation; it does not preserve
OSM building footprints or exact road geometry in-game.
"""
from __future__ import annotations

import argparse
import json
import math
from pathlib import Path

ROAD_HALF_WIDTH = {
    "motorway": 7.0, "trunk": 6.0, "primary": 5.0,
    "secondary": 4.0, "tertiary": 3.5, "residential": 3.0,
    "unclassified": 2.5, "service": 2.0, "living_street": 2.0,
    "road": 3.0,
}
DEFAULT_ROAD_HALF_WIDTH = 3.0
CHUNK_BLOCKS = 16
EXCLUDED_ROADS = {"footway", "cycleway", "path", "steps", "bridleway", "track"}


def _rings(feature):
    geometry = feature.get("geometry")
    coords = feature.get("coordinates", [])
    if geometry == "Polygon":
        return [coords] if coords else []
    if geometry == "MultiPolygon":
        return [poly[0] for poly in coords if poly]
    return []


def _ring_centroid(ring):
    area2 = cx = cz = 0.0
    for a, b in zip(ring, ring[1:]):
        cross = a[0] * b[1] - b[0] * a[1]
        area2 += cross
        cx += (a[0] + b[0]) * cross
        cz += (a[1] + b[1]) * cross
    if abs(area2) < 1e-9:
        pts = ring[:-1] if len(ring) > 1 else ring
        return (sum(p[0] for p in pts) / len(pts),
                sum(p[1] for p in pts) / len(pts))
    return cx / (3.0 * area2), cz / (3.0 * area2)


def _feature_area(feature):
    return sum(abs(sum(ring[i][0] * ring[i + 1][1] -
                       ring[i + 1][0] * ring[i][1]
                       for i in range(len(ring) - 1))) / 2.0
               for ring in _rings(feature))


def _feature_centroid(feature):
    rings = _rings(feature)
    if rings:
        weighted = []
        for ring in rings:
            area = abs(sum(ring[i][0] * ring[i + 1][1] -
                           ring[i + 1][0] * ring[i][1]
                           for i in range(len(ring) - 1))) / 2.0
            if area > 1e-9:
                weighted.append((_ring_centroid(ring), area))
        if weighted:
            total = sum(area for _, area in weighted)
            return (sum(point[0] * area for point, area in weighted) / total,
                    sum(point[1] * area for point, area in weighted) / total)
    coords = feature.get("coordinates", [])
    if coords and feature.get("geometry") == "LineString":
        return (sum(p[0] for p in coords) / len(coords),
                sum(p[1] for p in coords) / len(coords))
    return None


def _cross(a, b, c):
    return (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0])


def _on_segment(a, b, p):
    return (min(a[0], b[0]) - 1e-9 <= p[0] <= max(a[0], b[0]) + 1e-9 and
            min(a[1], b[1]) - 1e-9 <= p[1] <= max(a[1], b[1]) + 1e-9)


def _segments_intersect(a, b, c, d):
    o1, o2, o3, o4 = _cross(a, b, c), _cross(a, b, d), _cross(c, d, a), _cross(c, d, b)
    if ((o1 > 0 > o2 or o2 > 0 > o1) and
            (o3 > 0 > o4 or o4 > 0 > o3)):
        return True
    return ((abs(o1) <= 1e-9 and _on_segment(a, b, c)) or
            (abs(o2) <= 1e-9 and _on_segment(a, b, d)) or
            (abs(o3) <= 1e-9 and _on_segment(c, d, a)) or
            (abs(o4) <= 1e-9 and _on_segment(c, d, b)))


def _point_segment_distance(p, a, b):
    dx, dz = b[0] - a[0], b[1] - a[1]
    length2 = dx * dx + dz * dz
    if length2 < 1e-9:
        return math.dist(p, a)
    t = max(0.0, min(1.0, ((p[0] - a[0]) * dx + (p[1] - a[1]) * dz) / length2))
    q = (a[0] + t * dx, a[1] + t * dz)
    return math.dist(p, q)


def _segment_distance(a, b, c, d):
    if _segments_intersect(a, b, c, d):
        return 0.0
    return min(_point_segment_distance(a, c, d),
               _point_segment_distance(b, c, d),
               _point_segment_distance(c, a, b),
               _point_segment_distance(d, a, b))


def _segment_hits_chunk(a, b, gx, gz, half_width):
    x0, z0 = gx * CHUNK_BLOCKS, gz * CHUNK_BLOCKS
    x1, z1 = x0 + CHUNK_BLOCKS, z0 + CHUNK_BLOCKS
    if (max(a[0], b[0]) + half_width < x0 or
            min(a[0], b[0]) - half_width > x1 or
            max(a[1], b[1]) + half_width < z0 or
            min(a[1], b[1]) - half_width > z1):
        return False
    if x0 <= a[0] <= x1 and z0 <= a[1] <= z1:
        return True
    if x0 <= b[0] <= x1 and z0 <= b[1] <= z1:
        return True
    corners = [(x0, z0), (x1, z0), (x1, z1), (x0, z1)]
    edges = list(zip(corners, corners[1:] + corners[:1]))
    return min(_segment_distance(a, b, c, d) for c, d in edges) <= half_width


def _all_features(data):
    """Normalize both current OSM v2 tiles and the preserved v0.5 citygrid.city.v1 map."""
    if data.get("format") == "citygrid-osm-v2":
        source = (feature for tile in data.get("tiles", {}).values() for feature in tile)
    elif data.get("schema") == "citygrid.city.v1" and isinstance(data.get("features"), list):
        normalized = []
        for feature in data["features"]:
            kind = feature.get("kind")
            raw_geometry = feature.get("geometry")
            if kind not in {"building", "road"} or not raw_geometry:
                continue
            normalized.append({
                "id": f'{feature.get("osm_type", "osm")}/{feature.get("osm_id", "unknown")}',
                "kind": kind,
                "geometry": "Polygon" if kind == "building" else "LineString",
                "coordinates": raw_geometry,
                "tags": feature.get("tags", {}),
                "footprint_area_blocks2": feature.get("footprint_area_blocks2"),
            })
        source = iter(normalized)
    else:
        raise ValueError("Expected 'citygrid-osm-v2' or 'citygrid.city.v1' input")

    seen = set()
    for feature in source:
        fid = feature.get("id")
        key = (feature.get("kind"), fid) if fid is not None else (feature.get("kind"), id(feature))
        if key in seen:
            continue
        seen.add(key)
        yield feature


def export_predefined_city(data, center_chunk_x=0, center_chunk_z=0,
                           radius=None, city_style="citygrid:mikhaylovsk",
                           building_asset="citygrid:mikhaylovsk_house"):
    """Return (Lost Cities asset, diagnostics) from a CityGrid OSM v2 object."""
    features = list(_all_features(data))
    building_by_chunk = {}
    road_chunks = set()
    max_distance = 0.0
    building_count = road_count = 0

    for feature in features:
        geometry = feature.get("geometry")
        coords = feature.get("coordinates", [])
        if geometry == "LineString":
            for point in coords:
                max_distance = max(max_distance, math.hypot(point[0], point[1]))
        else:
            for ring in _rings(feature):
                for point in ring:
                    max_distance = max(max_distance, math.hypot(point[0], point[1]))

        if feature.get("kind") == "building":
            center = _feature_centroid(feature)
            if center is None:
                continue
            cx = center_chunk_x + math.floor(center[0] / CHUNK_BLOCKS)
            cz = center_chunk_z + math.floor(center[1] / CHUNK_BLOCKS)
            tags = feature.get("tags", {})
            # Keep one deterministic representative per Lost Cities chunk.
            area = float(feature.get("footprint_area_blocks2") or _feature_area(feature))
            candidate = (area, str(feature.get("id", "")), feature)
            previous = building_by_chunk.get((cx, cz))
            if previous is None or candidate[:2] > previous[:2]:
                building_by_chunk[(cx, cz)] = candidate
            building_count += 1

        elif feature.get("kind") == "road" and geometry == "LineString":
            tags = feature.get("tags", {})
            highway = tags.get("highway", "road")
            if highway in EXCLUDED_ROADS:
                continue
            if tags.get("bridge", "no") not in {"no", "false", "0", ""}:
                continue
            if tags.get("tunnel", "no") not in {"no", "false", "0", ""}:
                continue
            try:
                if int(tags.get("layer", "0")) != 0:
                    continue
            except (TypeError, ValueError):
                continue
            half_width = ROAD_HALF_WIDTH.get(highway, DEFAULT_ROAD_HALF_WIDTH)
            for a, b in zip(coords, coords[1:]):
                min_gx = math.floor((min(a[0], b[0]) - half_width) / CHUNK_BLOCKS)
                max_gx = math.floor((max(a[0], b[0]) + half_width) / CHUNK_BLOCKS)
                min_gz = math.floor((min(a[1], b[1]) - half_width) / CHUNK_BLOCKS)
                max_gz = math.floor((max(a[1], b[1]) + half_width) / CHUNK_BLOCKS)
                for gx in range(min_gx, max_gx + 1):
                    for gz in range(min_gz, max_gz + 1):
                        if _segment_hits_chunk(a, b, gx, gz, half_width):
                            road_chunks.add((center_chunk_x + gx, center_chunk_z + gz))
            road_count += 1

    buildings = [
        {"building": building_asset, "chunkx": cx - center_chunk_x,
         "chunkz": cz - center_chunk_z}
        for (cx, cz), _ in sorted(building_by_chunk.items())
    ]
    building_chunks = set(building_by_chunk)
    streets = [
        {"chunkx": cx - center_chunk_x, "chunkz": cz - center_chunk_z}
        for cx, cz in sorted(road_chunks - building_chunks, key=lambda p: (p[1], p[0]))
    ]
    # The radius controls Lost Cities' circular urban influence, not the map's
    # geographic bounds. Every exported building/street chunk is forced urban
    # independently, so using the full OSM extent here would fill parks and
    # empty blocks with random city generation. Keep the influence local.
    final_radius = int(radius) if radius is not None else 128
    if final_radius <= 0:
        raise ValueError("City radius must be positive")

    asset = {
        "dimension": "minecraft:overworld",
        "chunkx": int(center_chunk_x),
        "chunkz": int(center_chunk_z),
        "radius": final_radius,
        "citystyle": city_style,
        "buildings": buildings,
        "streets": streets,
    }
    diagnostics = {
        "source_features": len(features),
        "source_buildings": building_count,
        "unique_building_chunks": len(buildings),
        "building_chunk_collisions": building_count - len(buildings),
        "source_road_features": road_count,
        "street_chunks": len(streets),
        "radius_blocks": final_radius,
        "source_extent_blocks_from_origin": math.ceil(max_distance),
        "chunk_size_blocks": CHUNK_BLOCKS,
        "precision": "chunk-level approximation",
    }
    return asset, diagnostics


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("input", type=Path, help="citygrid-osm-v2 JSON")
    parser.add_argument("output", type=Path, help="Lost Cities predefined-city JSON")
    parser.add_argument("--center-chunk-x", type=int, default=0)
    parser.add_argument("--center-chunk-z", type=int, default=0)
    parser.add_argument("--radius", type=int, default=128, help="Local city-influence radius in blocks (default: 128; not the OSM map extent)")
    args = parser.parse_args()
    data = json.loads(args.input.read_text(encoding="utf-8"))
    asset, diagnostics = export_predefined_city(
        data, args.center_chunk_x, args.center_chunk_z, args.radius
    )
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(asset, ensure_ascii=False, indent=2) + "\n",
                           encoding="utf-8")
    print(json.dumps(diagnostics, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
