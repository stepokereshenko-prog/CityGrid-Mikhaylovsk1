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
                        "addr:street", "addr:housenumber", "addr:suburb", "addr:neighbourhood"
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

    if not features:
        raise ValueError("No supported OSM way features found. Check the input extract and its tags.")

    tiles: dict[str, list[dict]] = defaultdict(list)
    for feature in features:
        xs = [p[0] for p in feature["coordinates"]]
        zs = [p[1] for p in feature["coordinates"]]
        # Assign by feature centroid to keep each feature in exactly one tile.
        tx = math.floor((sum(xs) / len(xs)) / tile_size)
        tz = math.floor((sum(zs) / len(zs)) / tile_size)
        tiles[f"{tx},{tz}"].append(feature)

    output = {
        "format": "citygrid-osm-v1",
        "projection": "local-equirectangular",
        "origin": {"longitude": lon0, "latitude": lat0},
        "scale_blocks_per_metre": scale,
        "axes": {"x": "east", "z": "south"},
        "tile_size_blocks": tile_size,
        "bounds_blocks": [round(v, 2) for v in bounds],
        "counts": dict(sorted(counts.items())),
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
