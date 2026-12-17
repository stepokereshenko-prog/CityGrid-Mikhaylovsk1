#!/usr/bin/env python3
"""Small deterministic test for the CityGrid spatial region index."""
import importlib.util
from pathlib import Path

MODULE = Path(__file__).resolve().parents[1] / "tools" / "build_region_index.py"
spec = importlib.util.spec_from_file_location("build_region_index", MODULE)
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)

sample = {
    "schema": "citygrid.city.v1",
    "city": "test",
    "projection": {"type": "test"},
    "features": [
        {"kind": "building", "geometry": [[1, 1], [4, 1], [4, 4], [1, 4]]},
        {"kind": "road", "geometry": [[250, 10], [270, 10]]},
        {"kind": "water", "polygons": [{"role": "outer", "geometry": [[-5, -5], [5, -5], [5, 5]]}]},
    ],
}
result = module.build(sample, 256)
assert result["feature_count"] == 3
assert result["indexed_feature_count"] == 3
assert result["features_without_geometry"] == 0
by_id = {region["id"]: region for region in result["regions"]}
assert 0 in by_id["0:0"]["feature_indices"]
assert 1 in by_id["0:0"]["feature_indices"]
assert 1 in by_id["1:0"]["feature_indices"]
assert 2 in by_id["-1:-1"]["feature_indices"]
print("region index test: PASS")
