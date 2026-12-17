import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
source = ROOT / "city-data/mikhaylovsk"
runtime = ROOT / "src/main/resources/data/citygrid/map"

osm = json.loads((runtime / "mikhaylovsk-osm.json").read_text(encoding="utf-8"))
index = json.loads((runtime / "region-index.json").read_text(encoding="utf-8"))
source_osm = json.loads((source / "mikhaylovsk-osm.json").read_text(encoding="utf-8"))
source_index = json.loads((source / "region-index.json").read_text(encoding="utf-8"))

assert osm["schema"] == "citygrid.city.v1"
assert index["schema"] == "citygrid.region-index.v1"
assert len(osm["features"]) == index["indexed_feature_count"]
assert len(osm["features"]) == len(index["feature_bounds"])
assert osm == source_osm
assert index == source_index

feature_count = len(osm["features"])
for region in index["regions"]:
    assert all(0 <= i < feature_count for i in region["feature_indices"])

kinds = {kind: sum(f["kind"] == kind for f in osm["features"])
         for kind in ("building", "road", "green_area", "water")}
assert kinds == {"building": 25629, "road": 1718, "green_area": 57, "water": 4}
# Multipolygon relations carry role-tagged rings rather than a single geometry array.
multipolygons = [f for f in osm["features"] if "polygons" in f]
assert multipolygons
assert all(all(ring.get("role") in ("outer", "inner") and len(ring.get("geometry", [])) >= 4
               for ring in f["polygons"]) for f in multipolygons)
print("runtime OSM resources test: PASS;", feature_count, "features;", len(index["regions"]),
      "regions;", len(multipolygons), "multipolygon features")
