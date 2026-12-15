import json
import tempfile
import unittest
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))
from osm_to_citygrid import convert, project, classify, district_for


class OSMConverterTests(unittest.TestCase):
    def test_projection_scale_and_axis_direction(self):
        x, z = project(42.0270, 45.1310, 42.0270, 45.1310, 0.5)
        self.assertEqual((x, z), (0.0, 0.0))
        east, _ = project(42.0280, 45.1310, 42.0270, 45.1310, 0.5)
        _, south = project(42.0270, 45.1320, 42.0270, 45.1310, 0.5)
        self.assertGreater(east, 0)
        self.assertLess(south, 0)

    def test_classification_and_harmony(self):
        self.assertEqual(classify({"building": "yes"}), "building")
        self.assertEqual(classify({"highway": "residential"}), "road")
        self.assertEqual(classify({"leisure": "park"}), "green")
        self.assertEqual(district_for({"name": "микрорайон Гармония"}), "harmony")

    def test_convert_tiles_and_feature_types(self):
        xml = """<?xml version="1.0"?>
        <osm version="0.6">
          <node id="1" lat="45.1310" lon="42.0270"/>
          <node id="2" lat="45.1310" lon="42.0272"/>
          <node id="3" lat="45.1312" lon="42.0272"/>
          <node id="4" lat="45.1312" lon="42.0270"/>
          <way id="10"><nd ref="1"/><nd ref="2"/><nd ref="3"/><nd ref="4"/><nd ref="1"/><tag k="building" v="yes"/>
            <tag k="name" v="Дом"/></way>
          <way id="11"><nd ref="1"/><nd ref="2"/><tag k="highway" v="residential"/></way>
          <way id="12"><nd ref="1"/><nd ref="2"/><nd ref="3"/><nd ref="4"/><nd ref="1"/>
            <tag k="leisure" v="park"/><tag k="name" v="Гармония"/></way>
        </osm>"""
        with tempfile.TemporaryDirectory() as td:
            src = Path(td) / "test.osm"
            dst = Path(td) / "out.json"
            src.write_text(xml, encoding="utf-8")
            result = convert(src, dst, 42.0270, 45.1310, 0.5, 256)
            self.assertEqual(result["counts"], {"building": 1, "green": 1, "road": 1})
            self.assertEqual(result["format"], "citygrid-osm-v1")
            features = [f for group in result["tiles"].values() for f in group]
            self.assertTrue(any(f["district"] == "harmony" for f in features))
            self.assertTrue(dst.exists())
            self.assertEqual(json.loads(dst.read_text())["tile_count"], result["tile_count"])


if __name__ == "__main__":
    unittest.main()
