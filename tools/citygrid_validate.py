#!/usr/bin/env python3
"""Validate a CityGrid OSM v2 intermediate JSON file."""
from __future__ import annotations

import argparse
import json
import math
from pathlib import Path


def validate_data(data: dict) -> list[str]:
    errors: list[str] = []
    if data.get("format") != "citygrid-osm-v2":
        return ["unsupported or missing format (expected citygrid-osm-v2)"]
    tile_size = data.get("tile_size_blocks")
    if not isinstance(tile_size, int) or tile_size <= 0:
        return ["tile_size_blocks must be a positive integer"]
    tiles = data.get("tiles")
    if not isinstance(tiles, dict):
        return ["tiles must be an object"]

    seen_ids: set[str] = set()
    actual_counts: dict[str, int] = {}
    all_points: list[tuple[float, float]] = []
    actual_tile_count = 0

    def parse_point(point, context):
        if not isinstance(point, list) or len(point) != 2:
            errors.append(f"{context}: point must be [x,z]")
            return None
        try:
            x, z = float(point[0]), float(point[1])
        except (TypeError, ValueError):
            errors.append(f"{context}: point coordinates must be numeric")
            return None
        if not math.isfinite(x) or not math.isfinite(z):
            errors.append(f"{context}: point coordinates must be finite")
            return None
        all_points.append((x, z))
        return x, z

    for tile_key, features in tiles.items():
        try:
            tx_text, tz_text = tile_key.split(",", 1)
            tx, tz = int(tx_text), int(tz_text)
        except (ValueError, AttributeError):
            errors.append(f"invalid tile key: {tile_key!r}")
            continue
        if not isinstance(features, list):
            errors.append(f"tile {tile_key}: features must be a list")
            continue
        if features:
            actual_tile_count += 1
        for feature in features:
            if not isinstance(feature, dict):
                errors.append(f"tile {tile_key}: feature must be an object")
                continue
            feature_id = feature.get("id")
            kind = feature.get("kind")
            geometry = feature.get("geometry")
            coords = feature.get("coordinates")
            if not isinstance(feature_id, str) or not feature_id:
                errors.append(f"tile {tile_key}: feature has no string id")
            elif feature_id in seen_ids:
                errors.append(f"duplicate feature id: {feature_id}")
            else:
                seen_ids.add(feature_id)
            if not isinstance(kind, str) or not kind:
                errors.append(f"{feature_id}: missing kind")
            else:
                actual_counts[kind] = actual_counts.get(kind, 0) + 1

            rings: list[tuple[str, list]] = []
            if geometry == "LineString":
                if not isinstance(coords, list) or len(coords) < 2:
                    errors.append(f"{feature_id}: LineString needs at least two points")
                    continue
                points = [parse_point(p, feature_id) for p in coords]
                points = [p for p in points if p is not None]
                if len(points) < 2:
                    errors.append(f"{feature_id}: invalid LineString coordinates")
                    continue
            elif geometry == "Polygon":
                if not isinstance(coords, list) or len(coords) < 4:
                    errors.append(f"{feature_id}: Polygon ring needs at least four points")
                    continue
                # CityGrid v2 stores a single Polygon as a point ring. Only
                # MultiPolygon adds the extra polygon -> ring nesting level.
                rings = [("ring", coords)]
            elif geometry == "MultiPolygon":
                if not isinstance(coords, list) or not coords:
                    errors.append(f"{feature_id}: MultiPolygon needs at least one polygon")
                    continue
                for polygon_index, polygon in enumerate(coords):
                    if not isinstance(polygon, list) or not polygon:
                        errors.append(f"{feature_id}: polygon {polygon_index} has no rings")
                        continue
                    rings.extend((f"polygon {polygon_index} ring", ring) for ring in polygon)
            else:
                errors.append(f"{feature_id}: unsupported geometry {geometry!r}")
                continue

            for ring_name, ring in rings:
                if not isinstance(ring, list) or len(ring) < 4:
                    errors.append(f"{feature_id}: {ring_name} needs at least four points")
                    continue
                parsed = [parse_point(p, f"{feature_id} {ring_name}") for p in ring]
                parsed = [p for p in parsed if p is not None]
                if len(parsed) >= 4 and parsed[0] != parsed[-1]:
                    errors.append(f"{feature_id}: {ring_name} is not closed")

            feature_points = []
            if geometry == "LineString":
                feature_points = [tuple(map(float, p)) for p in coords if isinstance(p, list) and len(p) == 2]
            elif geometry == "Polygon":
                feature_points = [tuple(map(float, p)) for p in coords if isinstance(p, list) and len(p) == 2]
            elif geometry == "MultiPolygon":
                feature_points = [tuple(map(float, p)) for polygon in coords for ring in polygon for p in ring if isinstance(p, list) and len(p) == 2]
            if feature_points:
                cx = sum(p[0] for p in feature_points) / len(feature_points)
                cz = sum(p[1] for p in feature_points) / len(feature_points)
                expected_tile = f"{math.floor(cx / tile_size)},{math.floor(cz / tile_size)}"
                if expected_tile != tile_key:
                    errors.append(f"{feature_id}: stored in {tile_key}, expected {expected_tile}")

    if actual_tile_count != data.get("tile_count"):
        errors.append(f"tile_count mismatch: metadata={data.get('tile_count')}, actual={actual_tile_count}")
    if actual_counts != data.get("counts"):
        errors.append(f"counts mismatch: metadata={data.get('counts')}, actual={actual_counts}")
    return errors


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("input", type=Path, help="CityGrid OSM v2 JSON file")
    args = parser.parse_args()
    try:
        data = json.loads(args.input.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as exc:
        parser.error(str(exc))
    errors = validate_data(data)
    if errors:
        for error in errors:
            print(f"ERROR: {error}")
        return 1
    print(f"CityGrid validation OK: {sum(len(v) for v in data['tiles'].values())} features in {data['tile_count']} tiles")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
