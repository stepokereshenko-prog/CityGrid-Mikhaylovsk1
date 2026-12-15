import sys
import tempfile
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))
from merge_osm_extracts import merge


class MergeOsmTests(unittest.TestCase):
    def write(self, folder, name, xml):
        path = Path(folder) / name
        path.write_text(xml, encoding="utf-8")
        return path

    def test_merges_and_deduplicates_identical_elements_and_bounds(self):
        with tempfile.TemporaryDirectory() as folder:
            a = self.write(folder, "a.osm",
                '<osm version="0.6"><bounds minlat="1" minlon="2" maxlat="3" maxlon="4"/>'
                '<node id="1" lat="1" lon="2"/></osm>')
            b = self.write(folder, "b.osm",
                '<osm version="0.6"><bounds minlat="0" minlon="3" maxlat="2" maxlon="5"/>'
                '<node id="1" lat="1" lon="2"/><way id="7"><nd ref="1"/><nd ref="1"/>'
                '<tag k="highway" v="residential"/></way></osm>')
            output = Path(folder) / "merged.osm"
            report = merge([a, b], output)
            root = ET.parse(output).getroot()
            self.assertEqual(len(root.findall("node")), 1)
            self.assertEqual(len(root.findall("way")), 1)
            self.assertEqual(report["identical_duplicates_removed"]["node"], 1)
            self.assertEqual(report["bounds"]["minlat"], 0.0)
            self.assertEqual(report["bounds"]["maxlon"], 5.0)
            self.assertEqual(report["missing_way_node_references"], 0)

    def test_conflicting_duplicate_ids_fail_closed(self):
        with tempfile.TemporaryDirectory() as folder:
            a = self.write(folder, "a.osm",
                '<osm><node id="1" lat="1" lon="2"/></osm>')
            b = self.write(folder, "b.osm",
                '<osm><node id="1" lat="1" lon="3"/></osm>')
            with self.assertRaisesRegex(ValueError, "Conflicting duplicate node id=1"):
                merge([a, b], Path(folder) / "merged.osm")

    def test_reports_missing_node_refs_and_incomplete_multipolygons_only(self):
        with tempfile.TemporaryDirectory() as folder:
            source = self.write(folder, "a.osm",
                '<osm><node id="1" lat="1" lon="2"/>'
                '<way id="2"><nd ref="1"/><nd ref="99"/></way>'
                '<relation id="3"><member type="way" ref="88" role="outer"/>'
                '<tag k="type" v="multipolygon"/></relation>'
                '<relation id="4"><member type="way" ref="77" role=""/>'
                '<tag k="type" v="route"/></relation></osm>')
            report = merge([source], Path(folder) / "merged.osm")
            self.assertEqual(report["missing_way_node_references"], 1)
            self.assertEqual(report["missing_multipolygon_way_members"], 1)
            self.assertEqual(
                [item["id"] for item in report["incomplete_multipolygon_relations"]],
                ["3"])


if __name__ == "__main__":
    unittest.main()
