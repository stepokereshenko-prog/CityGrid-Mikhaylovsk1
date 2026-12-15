import sys, tempfile, unittest
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))
from osm_coverage_audit import audit

class CoverageAuditTests(unittest.TestCase):
    def write(self, folder, name, xml):
        path = Path(folder) / name
        path.write_text(xml, encoding="utf-8")
        return path

    def test_reports_separate_extract_extents_and_gap(self):
        with tempfile.TemporaryDirectory() as td:
            a = self.write(td, "a.osm", '<osm><bounds minlat="45" minlon="42" maxlat="45.01" maxlon="42.01"/><node id="1" lat="45" lon="42"/></osm>')
            b = self.write(td, "b.osm", '<osm><bounds minlat="45" minlon="42.02" maxlat="45.01" maxlon="42.03"/><node id="2" lat="45" lon="42.02"/></osm>')
            result = audit([a, b])
            self.assertEqual(result["unique_node_ids"], 2)
            self.assertGreater(result["pairwise_extent_gaps"][0]["bounding_box_gap_metres"], 700)

    def test_cross_extract_way_references_are_resolved(self):
        with tempfile.TemporaryDirectory() as td:
            a = self.write(td, "a.osm", '<osm><node id="1" lat="45" lon="42"/><way id="10"><nd ref="1"/><nd ref="2"/><tag k="highway" v="residential"/></way></osm>')
            b = self.write(td, "b.osm", '<osm><node id="2" lat="45.001" lon="42.001"/></osm>')
            self.assertEqual(audit([a, b])["missing_way_node_references"], 0)

    def test_reports_missing_multipolygon_members_and_harmony_tags(self):
        with tempfile.TemporaryDirectory() as td:
            a = self.write(td, "a.osm", '<osm><node id="1" lat="45" lon="42"/><relation id="7"><member type="way" ref="99" role="outer"/><tag k="type" v="multipolygon"/><tag k="name" v="Микрорайон Гармония"/></relation></osm>')
            result = audit([a])
            self.assertEqual(result["incomplete_multipolygon_relations"][0]["missing_way_ids"], ["99"])
            self.assertEqual(result["harmony_tag_matches"][0]["id"], "7")

if __name__ == "__main__": unittest.main()
