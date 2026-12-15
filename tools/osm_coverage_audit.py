#!/usr/bin/env python3
"""Audit coverage and cross-extract OSM references before CityGrid conversion."""
from __future__ import annotations
import argparse, json, math, xml.etree.ElementTree as ET
from collections import Counter
from pathlib import Path

HARMONY_TERMS = ("гармони", "harmony")
FEATURE_KEYS = ("building", "highway", "landuse", "leisure", "natural", "waterway", "amenity", "shop", "office")

def _bounds(root):
    b = root.find("bounds")
    if b is not None:
        return {k: float(b.attrib[k]) for k in ("minlat", "minlon", "maxlat", "maxlon")}
    coords = [(float(n.attrib["lat"]), float(n.attrib["lon"])) for n in root.findall("node")]
    if not coords: return None
    return {"minlat": min(x[0] for x in coords), "minlon": min(x[1] for x in coords),
            "maxlat": max(x[0] for x in coords), "maxlon": max(x[1] for x in coords)}

def _tags(el):
    return {t.attrib["k"]: t.attrib["v"] for t in el.findall("tag")}

def _bbox_gap_metres(a, b):
    lat_gap = max(0.0, a["minlat"] - b["maxlat"], b["minlat"] - a["maxlat"])
    lon_gap = max(0.0, a["minlon"] - b["maxlon"], b["minlon"] - a["maxlon"])
    midlat = (a["minlat"] + a["maxlat"] + b["minlat"] + b["maxlat"]) / 4
    north, east = lat_gap * 111320.0, lon_gap * 111320.0 * math.cos(math.radians(midlat))
    return round(math.hypot(north, east), 1)

def audit(inputs: list[Path]) -> dict:
    files, all_nodes, all_ways, all_relations = [], set(), set(), {}
    global_counts = Counter(); harmony = []; per_file_bounds = []
    for path in inputs:
        root = ET.parse(path).getroot()
        if root.tag != "osm": raise ValueError(f"{path}: expected <osm>")
        bounds = _bounds(root); per_file_bounds.append((path.name, bounds))
        counts = Counter(); local_harmony = []
        nodes, ways, relations = root.findall("node"), root.findall("way"), root.findall("relation")
        all_nodes.update(n.attrib["id"] for n in nodes)
        all_ways.update(w.attrib["id"] for w in ways)
        for el in ways + relations:
            tags = _tags(el)
            for key in FEATURE_KEYS:
                if key in tags: counts[key] += 1
            searchable = " ".join(tags.get(k, "") for k in ("name", "name:ru", "addr:suburb", "addr:neighbourhood", "neighbourhood", "suburb", "place")).casefold()
            if any(term in searchable for term in HARMONY_TERMS):
                item = {"type": el.tag, "id": el.attrib.get("id"), "name": tags.get("name") or tags.get("name:ru"), "tags": tags}
                local_harmony.append(item); harmony.append({"file": path.name, **item})
        for rel in relations:
            all_relations.setdefault(rel.attrib.get("id"), (path.name, rel))
        global_counts.update(counts)
        files.append({"file": path.name, "nodes": len(nodes), "ways": len(ways), "relations": len(relations),
                      "bounds": bounds, "feature_tag_counts": dict(counts), "harmony_matches": local_harmony})
    unique_way_elements = {}
    for path in inputs:
        root = ET.parse(path).getroot()
        for way in root.findall("way"): unique_way_elements.setdefault(way.attrib["id"], way)
    missing_node_refs = sum(1 for way in unique_way_elements.values() for nd in way.findall("nd") if nd.attrib.get("ref") not in all_nodes)
    missing_multi = []
    for rid, (filename, rel) in all_relations.items():
        if _tags(rel).get("type") != "multipolygon": continue
        missing = [m.attrib.get("ref") for m in rel.findall("member") if m.attrib.get("type") == "way" and m.attrib.get("ref") not in all_ways]
        if missing: missing_multi.append({"relation_id": rid, "source_file": filename, "name": _tags(rel).get("name"), "missing_way_ids": missing})
    valid = [b for _, b in per_file_bounds if b]
    combined = None
    if valid:
        combined = {"minlat": min(b["minlat"] for b in valid), "minlon": min(b["minlon"] for b in valid),
                    "maxlat": max(b["maxlat"] for b in valid), "maxlon": max(b["maxlon"] for b in valid)}
    gaps = []
    for i, (name_a, a) in enumerate(per_file_bounds):
        for name_b, b in per_file_bounds[i+1:]:
            if a and b: gaps.append({"files": [name_a, name_b], "bounding_box_gap_metres": _bbox_gap_metres(a, b)})
    return {"input_files": [str(p) for p in inputs], "files": files, "combined_bounds": combined,
            "unique_node_ids": len(all_nodes), "unique_way_ids": len(all_ways), "unique_relation_ids": len(all_relations),
            "feature_tag_counts_across_files": dict(global_counts), "pairwise_extent_gaps": gaps,
            "missing_way_node_references": missing_node_refs, "incomplete_multipolygon_relations": missing_multi,
            "harmony_tag_matches": harmony}

def main():
    parser = argparse.ArgumentParser(description=__doc__); parser.add_argument("inputs", nargs="+", type=Path); parser.add_argument("--output", type=Path)
    args = parser.parse_args()
    try:
        result = audit(args.inputs); rendered = json.dumps(result, ensure_ascii=False, indent=2)
        if args.output: args.output.write_text(rendered + "\\n", encoding="utf-8")
        print(rendered)
    except (OSError, ET.ParseError, KeyError, ValueError) as exc:
        parser.exit(2, f"OSM coverage audit failed: {exc}\\n")
if __name__ == "__main__": main()
