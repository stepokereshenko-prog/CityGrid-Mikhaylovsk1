#!/usr/bin/env python3
"""Build a lightweight 256-block spatial index for CityGrid OSM features."""
from __future__ import annotations
import argparse, json, math
from collections import Counter
from pathlib import Path


def iter_points(feature):
    geom = feature.get("geometry")
    if geom:
        yield from geom
    for polygon in feature.get("polygons", []) or []:
        yield from polygon.get("geometry", []) or []


def build(data: dict, region_size: int = 256) -> dict:
    if region_size <= 0:
        raise ValueError("region_size must be positive")
    features = data.get("features", [])
    cells: dict[tuple[int, int], list[int]] = {}
    feature_bounds = []
    min_x = min_z = float("inf")
    max_x = max_z = float("-inf")
    empty = 0

    for index, feature in enumerate(features):
        points = list(iter_points(feature))
        if not points:
            empty += 1
            feature_bounds.append(None)
            continue
        xs = [float(p[0]) for p in points]
        zs = [float(p[1]) for p in points]
        x0, x1, z0, z1 = min(xs), max(xs), min(zs), max(zs)
        feature_bounds.append([round(x0, 2), round(z0, 2), round(x1, 2), round(z1, 2)])
        min_x, max_x = min(min_x, x0), max(max_x, x1)
        min_z, max_z = min(min_z, z0), max(max_z, z1)
        rx0, rx1 = math.floor(x0 / region_size), math.floor(x1 / region_size)
        rz0, rz1 = math.floor(z0 / region_size), math.floor(z1 / region_size)
        for rz in range(rz0, rz1 + 1):
            for rx in range(rx0, rx1 + 1):
                cells.setdefault((rx, rz), []).append(index)

    if not cells:
        raise ValueError("No features with usable geometry")

    regions = []
    for (rx, rz), indices in sorted(cells.items(), key=lambda item: (item[0][1], item[0][0])):
        kinds = Counter(features[i].get("kind", "unknown") for i in indices)
        regions.append({
            "id": f"{rx}:{rz}", "region_x": rx, "region_z": rz,
            "min_x": rx * region_size, "min_z": rz * region_size,
            "max_x": (rx + 1) * region_size, "max_z": (rz + 1) * region_size,
            "feature_indices": indices,
            "feature_count": len(indices), "kind_counts": dict(sorted(kinds.items()))
        })

    return {
        "schema": "citygrid.region-index.v1",
        "city": data.get("city"),
        "source_schema": data.get("schema"),
        "region_size_blocks": region_size,
        "coordinate_system": data.get("projection", {}),
        "extent": {
            "min_x": round(min_x, 2), "min_z": round(min_z, 2),
            "max_x": round(max_x, 2), "max_z": round(max_z, 2),
            "min_region_x": math.floor(min_x / region_size),
            "min_region_z": math.floor(min_z / region_size),
            "max_region_x": math.floor(max_x / region_size),
            "max_region_z": math.floor(max_z / region_size)
        },
        "feature_count": len(features),
        "indexed_feature_count": len(features) - empty,
        "features_without_geometry": empty,
        "regions": regions,
        "feature_bounds": feature_bounds
    }


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("input", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--region-size", type=int, default=256)
    args = parser.parse_args()
    data = json.loads(args.input.read_text(encoding="utf-8"))
    result = build(data, args.region_size)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(result, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    print(f"Indexed {result['indexed_feature_count']}/{result['feature_count']} features into {len(result['regions'])} regions")

if __name__ == "__main__":
    main()
