#!/usr/bin/env python3
"""Convert an OSM XML extract into deterministic, tiled CityGrid features.

Uses only the Python standard library. Coordinates are local Minecraft block
coordinates: X east, Z south. The source OSM data remains untouched.
"""
from __future__ import annotations

import argparse
import json
import math
import sys
import xml.etree.ElementTree as ET
from collections import defaultdict
from pathlib import Path

DEFAULT_LON = 42.0270
DEFAULT_LAT = 45.1310
DEFAULT_SCALE = 0.5
DEFAULT_TILE = 256

GREEN_LANDUSE = {"grass", "forest", "meadow", "recreation_ground", "village_green", "allotments"}
GREEN_LEISURE = {"park", "garden", "pitch", "golf_course", "nature_reserve"}
GREEN_NATURAL = {"wood", "grassland", "heath", "scrub"}
WATER_NATURAL = {"water", "wetland"}
ROAD_KEYS = {"motorway", "trunk", "primary", "secondary", "tertiary", "unclassified",
             "residential", "living_street", "service", "track", "road", "pedestrian",
             "footway", "cycleway", "path", "steps", "bridleway", "motorway_link",
             "trunk_link", "primary_link", "secondary_link", "tertiary_link"}


def classify(tags: dict[str, str]) -> str | None:
    if "building" in tags and tags["building"] not in {"no", "false"}:
        return "building"
    if tags.get("highway") in ROAD_KEYS:
        return "road"
    if tags.get("landuse") in GREEN_LANDUSE or tags.get("leisure") in GREEN_LEISURE:
        return "green"
    if tags.get("natural") in GREEN_NATURAL:
        return "green"
    if tags.get("natural") in WATER_NATURAL or "waterway" in tags or "water" in tags:
        return "water"
    return None


def district_for(tags: dict[str, str]) -> str:
    fields = ("name", "name:ru", "addr:suburb", "addr:neighbourhood",
              "neighbourhood", "suburb", "place")
    text = " ".join(tags.get(k, "") for k in fields).casefold()
    if "гармони" in text or "harmony" in text:
        return "harmony"
    return "mikhaylovsk"


def project(lon: float, lat: float, lon0: float, lat0: float, scale: float) -> tuple[float, float]:
    # Equirectangular local projection is sufficiently accurate for this city-sized area.
    metres_per_degree = 111320.0
    x = (lon - lon0) * metres_per_degree * math.cos(math.radians(lat0)) * scale
    z = -(lat - lat0) * metres_per_degree * scale
    return round(x, 2), round(z, 2)



def _relation_rings(members):
    pending = [(role, refs[:]) for role, refs in members if len(refs) >= 2]
    rings, failed = [], 0
    while pending:
        role, chain = pending.pop(0)
        changed = True
        while chain[0] != chain[-1] and changed:
            changed = False
            for i, (other_role, refs) in enumerate(pending):
                if role != other_role:
                    continue
                if chain[-1] == refs[0]:
                    chain.extend(refs[1:])
                elif chain[-1] == refs[-1]:
                    chain.extend(reversed(refs[:-1]))
                elif chain[0] == refs[-1]:
                    chain = refs[:-1] + chain
                elif chain[0] == refs[0]:
                    chain = list(reversed(refs[1:])) + chain
                else:
                    continue
                pending.pop(i)
                changed = True
                break
        if chain[0] == chain[-1]:
            rings.append(chain)
        else:
            failed += 1
    return rings, failed


def _add_multipolygons(source, nodes, features, lon0, lat0, scale):
    """Second pass: assemble tagged OSM multipolygon relations into real polygon rings."""
    ways, relations = {}, []
    for _, elem in ET.iterparse(source, events=("end",)):
        if elem.tag == "way":
            ways[elem.attrib.get("id", "")] = [n.attrib["ref"] for n in elem.findall("nd")]
            elem.clear()
        elif elem.tag == "relation":
            tags = {t.attrib["k"]: t.attrib["v"] for t in elem.findall("tag")}
            if tags.get("type") == "multipolygon":
                members = [(m.attrib.get("role", "outer"), m.attrib["ref"])
                           for m in elem.findall("member")
                           if m.attrib.get("type") == "way" and m.attrib.get("role", "outer") in {"outer", "inner"}]
                relations.append((elem.attrib.get("id", ""), tags, members))
            elem.clear()

    absorbed, added, unclosed = set(), [], 0
    for rel_id, tags, members in relations:
        kind = classify(tags)
        if not kind or kind == "road":
            continue
        member_rings = [(role, ways[wid]) for role, wid in members if wid in ways]
        outer, bad_outer = _relation_rings([x for x in member_rings if x[0] == "outer"])
        inner, bad_inner = _relation_rings([x for x in member_rings if x[0] == "inner"])
        unclosed += bad_outer + bad_inner
        if not outer or any(ref not in nodes for ring in outer + inner for ref in ring):
            continue

        def point_inside(point, ring):
            x, y = point
            pts = [nodes[r] for r in ring]
            inside, j = False, len(pts) - 1
            for i in range(len(pts)):
                xi, yi = pts[i]; xj, yj = pts[j]
                if (yi > y) != (yj > y) and x < (xj - xi) * (y - yi) / ((yj - yi) or 1e-30) + xi:
                    inside = not inside
                j = i
            return inside

        polygons = [{"outer": ring, "inner": []} for ring in outer]
        for hole in inner:
            candidates = [p for p in polygons if point_inside(nodes[hole[0]], p["outer"])]
            if candidates:
                def ring_area(ring):
                    pts = [nodes[r] for r in ring]
                    return abs(sum(pts[i][0] * pts[i + 1][1] - pts[i + 1][0] * pts[i][1]
                                   for i in range(len(pts) - 1))) / 2
                min(candidates, key=lambda p: ring_area(p["outer"]))["inner"].append(hole)
        coordinates = []
        for polygon in polygons:
            rings = [polygon["outer"], *polygon["inner"]]
            coordinates.append([
                [list(project(*nodes[ref], lon0, lat0, scale)) for ref in ring]
                for ring in rings
            ])
        added.append({
            "id": f"relation/{rel_id}", "kind": kind, "district": district_for(tags),
            "geometry": "MultiPolygon", "coordinates": coordinates,
            "tags": {k: v for k, v in tags.items() if k in {
                "building", "building:levels", "building:part", "name", "name:ru",
                "landuse", "leisure", "natural", "water", "amenity", "shop", "office"
            }}
        })
        absorbed.update(wid for _, wid in members)
    if absorbed:
        features[:] = [f for f in features if not (
            f["id"].startswith("way/") and f["id"].split("/", 1)[1] in absorbed
        )]
    features.extend(added)
    return {"multipolygon_relations_seen": len(relations),
            "multipolygons_converted": len(added),
            "multipolygon_rings_unclosed": unclosed,
            "multipolygon_member_ways_absorbed": len(absorbed)}


def convert(source: Path, destination: Path, lon0: float, lat0: float,
            scale: float, tile_size: int) -> dict:
    nodes: dict[str, tuple[float, float]] = {}
    features: list[dict] = []
    counts = defaultdict(int)
    bounds = [math.inf, math.inf, -math.inf, -math.inf]

    # OSM XML stores nodes before ways in normal extracts. Keep only node coordinates.
    for event, elem in ET.iterparse(source, events=("end",)):
        if elem.tag == "node":
            node_id = elem.attrib.get("id")
            if node_id:
                nodes[node_id] = (float(elem.attrib["lon"]), float(elem.attrib["lat"]))
            elem.clear()
        elif elem.tag == "way":
            tags = {t.attrib["k"]: t.attrib["v"] for t in elem.findall("tag")}
            kind = classify(tags)
            if kind:
                refs = [nd.attrib["ref"] for nd in elem.findall("nd")]
                raw = [nodes[r] for r in refs if r in nodes]
                if len(raw) >= (2 if kind == "road" else 3):
                    is_closed = len(raw) >= 4 and refs[0] == refs[-1] and raw[0] == raw[-1]
                    if kind != "road" and not is_closed:
                        elem.clear()
                        continue
                    coords = [project(lon, lat, lon0, lat0, scale) for lon, lat in raw]
                    if kind == "road" and len(coords) < 2:
                        elem.clear()
                        continue
                    xs = [p[0] for p in coords]
                    zs = [p[1] for p in coords]
                    bounds[0] = min(bounds[0], min(xs))
                    bounds[1] = min(bounds[1], min(zs))
                    bounds[2] = max(bounds[2], max(xs))
                    bounds[3] = max(bounds[3], max(zs))
                    keep_tags = {k: v for k, v in tags.items() if k in {
                        "building", "building:levels", "building:part", "name", "name:ru",
                        "highway", "surface", "width", "lanes", "landuse", "leisure",
                        "natural", "water", "waterway", "amenity", "shop", "office",
                        "addr:street", "addr:housenumber", "addr:suburb", "addr:neighbourhood",
                        "bridge", "tunnel", "layer", "junction"
                    }}
                    features.append({
                        "id": f"way/{elem.attrib.get('id', '')}",
                        "kind": kind,
                        "district": district_for(tags),
                        "geometry": "LineString" if kind == "road" else "Polygon",
                        "coordinates": coords,
                        "tags": keep_tags
                    })
                    counts[kind] += 1
            elem.clear()

    multipolygon_diagnostics = _add_multipolygons(
        source, nodes, features, lon0, lat0, scale
    )
    if not features:
        raise ValueError("No supported OSM way or multipolygon features found. Check the input extract and its tags.")

    # Recount after relation member ways have been absorbed, so statistics match
    # the actual output features rather than the pre-merge OSM ways.
    counts.clear()
    for feature in features:
        counts[feature["kind"]] += 1

    def iter_points(feature):
        geometry = feature["geometry"]
        coordinates = feature["coordinates"]
        if geometry in {"LineString", "Polygon"}:
            yield from coordinates
        elif geometry == "MultiPolygon":
            for polygon in coordinates:
                for ring in polygon:
                    yield from ring

    tiles: dict[str, list[dict]] = defaultdict(list)
    for feature in features:
        points = list(iter_points(feature))
        if not points:
            continue
        xs = [p[0] for p in points]
        zs = [p[1] for p in points]
        # Assign by feature centroid to keep each feature in exactly one tile.
        tx = math.floor((sum(xs) / len(xs)) / tile_size)
        tz = math.floor((sum(zs) / len(zs)) / tile_size)
        tiles[f"{tx},{tz}"].append(feature)
        bounds[0] = min(bounds[0], min(xs))
        bounds[1] = min(bounds[1], min(zs))
        bounds[2] = max(bounds[2], max(xs))
        bounds[3] = max(bounds[3], max(zs))

    output = {
        "format": "citygrid-osm-v2",
        "projection": "local-equirectangular",
        "origin": {"longitude": lon0, "latitude": lat0},
        "scale_blocks_per_metre": scale,
        "axes": {"x": "east", "z": "south"},
        "tile_size_blocks": tile_size,
        "bounds_blocks": [round(v, 2) for v in bounds],
        "counts": dict(sorted(counts.items())),
        "multipolygon_diagnostics": multipolygon_diagnostics,
        "tile_count": len(tiles),
        "tiles": {
            key: sorted(items, key=lambda f: (f["kind"], f["id"]))
            for key, items in sorted(tiles.items())
        }
    }
    destination.parent.mkdir(parents=True, exist_ok=True)
    destination.write_text(json.dumps(output, ensure_ascii=False, separators=(",", ":")) + "\n",
                           encoding="utf-8")
    return output


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("input", type=Path, help="OSM XML file (.osm or .osm.xml)")
    parser.add_argument("output", type=Path, help="Output CityGrid JSON file")
    parser.add_argument("--origin-lon", type=float, default=DEFAULT_LON)
    parser.add_argument("--origin-lat", type=float, default=DEFAULT_LAT)
    parser.add_argument("--scale", type=float, default=DEFAULT_SCALE,
                        help="Minecraft blocks per metre (default: 0.5)")
    parser.add_argument("--tile-size", type=int, default=DEFAULT_TILE)
    args = parser.parse_args()
    if not (-180 <= args.origin_lon <= 180 and -90 <= args.origin_lat <= 90):
        parser.error("origin coordinates are outside valid longitude/latitude ranges")
    if args.scale <= 0 or args.tile_size <= 0:
        parser.error("--scale and --tile-size must be positive")
    try:
        result = convert(args.input, args.output, args.origin_lon, args.origin_lat,
                         args.scale, args.tile_size)
    except (OSError, ET.ParseError, KeyError, ValueError) as exc:
        print(f"CityGrid OSM conversion failed: {exc}", file=sys.stderr)
        return 2
    print(json.dumps({"output": str(args.output), "counts": result["counts"],
                      "tiles": result["tile_count"], "bounds_blocks": result["bounds_blocks"]},
                     ensure_ascii=False))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
