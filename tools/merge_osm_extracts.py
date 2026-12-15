#!/usr/bin/env python3
"""Merge several OSM XML extracts without silently overwriting duplicate IDs.

Nodes are emitted before ways and relations so downstream streaming converters
can resolve references in one pass. Identical duplicate elements are retained
once; conflicting duplicate IDs stop the merge with a useful diagnostic.
"""
from __future__ import annotations
import argparse
import json
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ORDER = {"node": 0, "way": 1, "relation": 2}


def canonical(element: ET.Element) -> bytes:
    return ET.tostring(element, encoding="utf-8")


def merge(inputs: list[Path], output: Path) -> dict:
    root_attrs = None
    bounds = [float("inf"), float("inf"), float("-inf"), float("-inf")]
    elements: dict[str, dict[str, ET.Element]] = {k: {} for k in ORDER}
    duplicates = {k: 0 for k in ORDER}
    for path in inputs:
        root = ET.parse(path).getroot()
        if root.tag != "osm":
            raise ValueError(f"{path}: expected <osm> root, got <{root.tag}>")
        if root_attrs is None:
            root_attrs = dict(root.attrib)
        b = root.find("bounds")
        if b is not None:
            bounds[0] = min(bounds[0], float(b.attrib["minlat"]))
            bounds[1] = min(bounds[1], float(b.attrib["minlon"]))
            bounds[2] = max(bounds[2], float(b.attrib["maxlat"]))
            bounds[3] = max(bounds[3], float(b.attrib["maxlon"]))
        for el in root:
            if el.tag not in ORDER:
                continue
            ident = el.attrib.get("id")
            if ident is None:
                raise ValueError(f"{path}: <{el.tag}> without id")
            previous = elements[el.tag].get(ident)
            if previous is None:
                elements[el.tag][ident] = el
            else:
                duplicates[el.tag] += 1
                if canonical(previous) != canonical(el):
                    raise ValueError(f"Conflicting duplicate {el.tag} id={ident} in {path}")
    outroot = ET.Element("osm", root_attrs or {"version": "0.6"})
    if bounds[0] != float("inf"):
        ET.SubElement(outroot, "bounds", {
            "minlat": f"{bounds[0]:.7f}", "minlon": f"{bounds[1]:.7f}",
            "maxlat": f"{bounds[2]:.7f}", "maxlon": f"{bounds[3]:.7f}"})
    for kind in ORDER:
        for ident in sorted(elements[kind], key=lambda x: (
                not x.lstrip("-").isdigit(),
                int(x) if x.lstrip("-").isdigit() else x)):
            outroot.append(elements[kind][ident])
    output.parent.mkdir(parents=True, exist_ok=True)
    ET.indent(outroot, space="  ")
    ET.ElementTree(outroot).write(output, encoding="utf-8", xml_declaration=True)

    counts = {kind: len(values) for kind, values in elements.items()}
    missing_node_refs = missing_multipolygon_members = 0
    incomplete_multipolygons = []
    node_ids = set(elements["node"])
    way_ids = set(elements["way"])
    for way in elements["way"].values():
        missing_node_refs += sum(
            1 for nd in way.findall("nd") if nd.attrib.get("ref") not in node_ids)
    for rel in elements["relation"].values():
        tags = {tag.attrib.get("k"): tag.attrib.get("v")
                for tag in rel.findall("tag")}
        if tags.get("type") != "multipolygon":
            continue
        missing = [m.attrib.get("ref") for m in rel.findall("member")
                   if m.attrib.get("type") == "way"
                   and m.attrib.get("ref") not in way_ids]
        missing_multipolygon_members += len(missing)
        if missing:
            incomplete_multipolygons.append({
                "id": rel.attrib.get("id"), "missing_way_ids": missing})
    return {
        "inputs": [str(p) for p in inputs],
        "output": str(output),
        "counts": counts,
        "identical_duplicates_removed": duplicates,
        "missing_way_node_references": missing_node_refs,
        "missing_multipolygon_way_members": missing_multipolygon_members,
        "incomplete_multipolygon_relations": incomplete_multipolygons,
        "bounds": None if bounds[0] == float("inf") else {
            "minlat": bounds[0], "minlon": bounds[1],
            "maxlat": bounds[2], "maxlon": bounds[3]}
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path)
    parser.add_argument("inputs", nargs="+", type=Path)
    args = parser.parse_args()
    try:
        print(json.dumps(merge(args.inputs, args.output),
                         ensure_ascii=False, indent=2))
    except (OSError, ET.ParseError, KeyError, ValueError) as exc:
        print(f"OSM merge failed: {exc}", file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
