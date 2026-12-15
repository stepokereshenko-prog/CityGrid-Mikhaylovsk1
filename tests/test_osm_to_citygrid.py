import json
import tempfile
import unittest
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))
from osm_to_citygrid import convert, project, classify, district_for
from citygrid_validate import validate_data
from citygrid_quarters import plan, build_planar_graph, extract_faces, index_quarters, point_in_ring
from osm_to_lostcities_predefined import export_predefined_city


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
            self.assertEqual(result["format"], "citygrid-osm-v2")
            features = [f for group in result["tiles"].values() for f in group]
            self.assertTrue(any(f["district"] == "harmony" for f in features))
            self.assertTrue(dst.exists())
            self.assertEqual(json.loads(dst.read_text())["tile_count"], result["tile_count"])

    def test_validator_accepts_converter_output_and_detects_bad_counts(self):
        xml = """<?xml version="1.0"?>
        <osm version="0.6">
          <node id="1" lat="45.1310" lon="42.0270"/>
          <node id="2" lat="45.1310" lon="42.0272"/>
          <node id="3" lat="45.1312" lon="42.0272"/>
          <node id="4" lat="45.1312" lon="42.0270"/>
          <way id="77"><nd ref="1"/><nd ref="2"/><nd ref="3"/><nd ref="4"/><nd ref="1"/>
            <tag k="building" v="yes"/></way>
        </osm>"""
        with tempfile.TemporaryDirectory() as td:
            src = Path(td) / "validator.osm"
            dst = Path(td) / "validator.json"
            src.write_text(xml, encoding="utf-8")
            convert(src, dst, 42.0270, 45.1310, 0.5, 256)
            exported = json.loads(dst.read_text(encoding="utf-8"))
            self.assertEqual(validate_data(exported), [])
            exported["counts"]["building"] = 99
            self.assertTrue(any("counts mismatch" in e for e in validate_data(exported)))

    def test_quarter_planner_extracts_blocks_and_orders_outskirts_first(self):
        def road(fid, coords):
            return {"id": fid, "kind": "road", "geometry": "LineString",
                    "coordinates": coords, "tags": {"highway": "residential"}}
        def building(fid, x, z):
            return {"id": fid, "kind": "building", "geometry": "Polygon",
                    "coordinates": [[x, z], [x + 10, z], [x + 10, z + 10],
                                    [x, z + 10], [x, z]],
                    "district": "mikhaylovsk", "tags": {"building": "yes"}}
        roads = [
            road("r1", [[0, 0], [100, 0]]),
            road("r2", [[100, 0], [100, 100]]),
            road("r3", [[100, 100], [0, 100]]),
            road("r4", [[0, 100], [0, 0]]),
            road("r5", [[200, 0], [300, 0]]),
            road("r6", [[300, 0], [300, 100]]),
            road("r7", [[300, 100], [200, 100]]),
            road("r8", [[200, 100], [200, 0]])
        ]
        data = {"format": "citygrid-osm-v2",
                "tiles": {"0,0": roads + [building("b1", 20, 20)]}}
        result = plan(data, min_area=100, max_area=50000)
        self.assertEqual(result["diagnostics"]["bounded_quarters"], 2)
        self.assertEqual(result["diagnostics"]["buildings_assigned"], 1)
        self.assertEqual(result["quarters"][0]["zone"], "outskirts")
        self.assertEqual(result["quarters"][0]["centroid"], [250.0, 50.0])
        self.assertEqual(result["quarters"][1]["zone"], "center")
        self.assertEqual(result["quarters"][1]["building_count"], 1)
        self.assertEqual(result["generation_direction"], "outskirts_to_center")

    def test_quarter_output_contains_lossless_building_placement_records(self):
        def road(fid, coords):
            return {"id": fid, "kind": "road", "geometry": "LineString",
                    "coordinates": coords, "tags": {"highway": "residential"}}
        roads = [
            road("r1", [[0, 0], [100, 0]]),
            road("r2", [[100, 0], [100, 100]]),
            road("r3", [[100, 100], [0, 100]]),
            road("r4", [[0, 100], [0, 0]])
        ]
        house = {"id": "house/1", "kind": "building", "geometry": "Polygon",
                 "coordinates": [[20, 20], [40, 20], [40, 35], [20, 35], [20, 20]],
                 "district": "mikhaylovsk",
                 "tags": {"building": "house", "building:levels": "2", "name": "Дом"}}
        result = plan({"format": "citygrid-osm-v2",
                       "tiles": {"0,0": roads + [house]}},
                      min_area=100, max_area=50000)
        placement = result["quarters"][0]["building_placements"][0]
        self.assertEqual(placement["id"], "house/1")
        self.assertEqual(placement["building_type"], "house")
        self.assertEqual(placement["levels"], 2)
        self.assertEqual(placement["footprint_area_blocks2"], 300.0)
        self.assertEqual(placement["coordinates"], house["coordinates"])
        self.assertEqual(placement["bounds"], [20, 20, 40, 35])

    def test_road_clearance_and_building_overlap_assessments(self):
        def road(fid, coords):
            return {"id": fid, "kind": "road", "geometry": "LineString",
                    "coordinates": coords, "tags": {"highway": "residential"}}
        def house(fid, x1, z1, x2, z2):
            return {"id": fid, "kind": "building", "geometry": "Polygon",
                    "coordinates": [[x1, z1], [x2, z1], [x2, z2],
                                    [x1, z2], [x1, z1]],
                    "district": "mikhaylovsk",
                    "tags": {"building": "house"}}
        roads = [
            road("r1", [[0, 0], [100, 0]]),
            road("r2", [[100, 0], [100, 100]]),
            road("r3", [[100, 100], [0, 100]]),
            road("r4", [[0, 100], [0, 0]])
        ]
        data = {"format": "citygrid-osm-v2", "tiles": {"0,0": roads + [
            house("near-road", 2, 20, 12, 30),
            house("overlap", 8, 24, 18, 34)
        ]}}
        result = plan(data, min_area=100, max_area=50000)
        placements = result["quarters"][0]["building_placements"]
        by_id = {item["id"]: item for item in placements}
        self.assertEqual(by_id["near-road"]["road_clearance"]["status"],
                         "road_clearance_conflict")
        self.assertEqual(by_id["near-road"]["footprint_status"], "overlap_conflict")
        self.assertIn("overlap", by_id["near-road"]["overlapping_building_ids"])
        self.assertEqual(result["diagnostics"]["building_footprint_overlap_conflicts"], 2)

    def test_quarter_exports_buffered_road_corridors(self):
        def road(fid, coords):
            return {"id": fid, "kind": "road", "geometry": "LineString",
                    "coordinates": coords, "tags": {"highway": "residential"}}
        roads = [
            road("r1", [[0, 0], [100, 0]]),
            road("r2", [[100, 0], [100, 100]]),
            road("r3", [[100, 100], [0, 100]]),
            road("r4", [[0, 100], [0, 0]])
        ]
        result = plan({"format": "citygrid-osm-v2",
                       "tiles": {"0,0": roads}},
                      min_area=100, max_area=50000)
        quarter = result["quarters"][0]
        corridors = quarter["road_corridors"]
        self.assertEqual(len(corridors), 4)
        self.assertEqual(result["diagnostics"]["road_corridor_segments"], 4)
        self.assertTrue(all(c["geometry"] == "Polygon" for c in corridors))
        self.assertTrue(all(c["estimated_width_blocks"] == 6.0 for c in corridors))
        self.assertTrue(all(c["coordinates"][0][0] == c["coordinates"][0][-1]
                            for c in corridors))

    def test_open_space_candidates_exclude_buildings_and_road_corridors(self):
        def inside_ring(point, ring):
            x, z = point
            inside = False
            j = len(ring) - 1
            for i, current in enumerate(ring):
                xi, zi = current
                xj, zj = ring[j]
                if (zi > z) != (zj > z):
                    crossing = (xj - xi) * (z - zi) / ((zj - zi) or 1e-9) + xi
                    if x < crossing:
                        inside = not inside
                j = i
            return inside
        def road(fid, coords):
            return {"id": fid, "kind": "road", "geometry": "LineString",
                    "coordinates": coords, "tags": {"highway": "residential"}}
        house = {"id": "house/centre", "kind": "building", "geometry": "Polygon",
                 "coordinates": [[20, 20], [40, 20], [40, 40],
                                 [20, 40], [20, 20]],
                 "district": "mikhaylovsk", "tags": {"building": "house"}}
        roads = [
            road("r1", [[0, 0], [100, 0]]),
            road("r2", [[100, 0], [100, 100]]),
            road("r3", [[100, 100], [0, 100]]),
            road("r4", [[0, 100], [0, 0]])
        ]
        result = plan({"format": "citygrid-osm-v2",
                       "tiles": {"0,0": roads + [house]}},
                      min_area=100, max_area=50000)
        candidates = result["quarters"][0]["open_space_candidates"]
        self.assertTrue(candidates)
        self.assertTrue(any("yard" in c["recommended_uses"] for c in candidates))
        garage_candidates = [c for c in candidates
                             if c["garage_pad_options"]]
        self.assertTrue(garage_candidates)
        for candidate in garage_candidates:
            runs = candidate["grid"]["cell_runs_z_xstart_xend"]
            occupied = set()
            for gz, x_start, x_end in runs:
                occupied.update((gx, gz) for gx in range(x_start, x_end + 1))
            for pad in candidate["garage_pad_options"]:
                route = pad["driveway_access"]
                self.assertEqual(route["status"], "connected")
                self.assertLessEqual(route["length_blocks"], 48.0)
                for gx, gz in route["grid_cells"]:
                    self.assertIn((gx, gz), occupied)
                for (ax, az), (bx, bz) in zip(
                    route["grid_cells"], route["grid_cells"][1:]
                ):
                    self.assertEqual(abs(ax - bx) + abs(az - bz), 1)
                x1, z1, x2, z2 = pad["bounds"]
                cell = candidate["grid"]["cell_size_blocks"]
                self.assertEqual((x2 - x1) % cell, 0)
                self.assertEqual((z2 - z1) % cell, 0)
                for gx in range(round(x1 / cell), round(x2 / cell)):
                    for gz in range(round(z1 / cell), round(z2 / cell)):
                        self.assertIn((gx, gz), occupied)
                self.assertIn(pad["road_alignment"],
                              {"east_west", "north_south", "unoriented"})
        for candidate in candidates:
            grid = candidate["grid"]
            cell = grid["cell_size_blocks"]
            for gz, x_start, x_end in grid["cell_runs_z_xstart_xend"]:
                for gx in range(x_start, x_end + 1):
                    point = ((gx + 0.5) * cell, (gz + 0.5) * cell)
                    self.assertFalse(inside_ring(point, house["coordinates"]))
                    for corridor in result["quarters"][0]["road_corridors"]:
                        self.assertFalse(inside_ring(
                            point, corridor["coordinates"][0]
                        ))

    def test_quarter_spatial_index_covers_faces_across_cells(self):
        faces = [{"ring": [[-10, -10], [300, -10], [300, 300],
                           [-10, 300], [-10, -10]]}]
        index = index_quarters(faces, cell_size=128)
        self.assertIn(0, index[(0, 0)])
        self.assertIn(0, index[(2, 2)])
        self.assertNotIn((4, 4), index)

    def test_grade_separated_roads_do_not_split_quarter_faces(self):
        def road(fid, coords, tags=None):
            return {"id": fid, "kind": "road", "geometry": "LineString",
                    "coordinates": coords,
                    "tags": {"highway": "residential", **(tags or {})}}
        roads = [
            road("a", [[0, 0], [100, 0]]),
            road("b", [[100, 0], [100, 100]]),
            road("c", [[100, 100], [0, 100]]),
            road("d", [[0, 100], [0, 0]]),
            road("bridge", [[0, 0], [100, 100]], {"bridge": "yes", "layer": "1"})
        ]
        vertices, adjacency, diagnostics = build_planar_graph(roads)
        faces = extract_faces(vertices, adjacency, min_area=100, max_area=50000)
        self.assertEqual(len(faces), 1)
        self.assertEqual(faces[0]["area_blocks2"], 10000.0)

    def test_multipolygon_outer_segments_and_inner_hole(self):
        xml = """<?xml version="1.0"?>
        <osm version="0.6">
          <node id="1" lat="45.1310" lon="42.0270"/>
          <node id="2" lat="45.1310" lon="42.0280"/>
          <node id="3" lat="45.1320" lon="42.0280"/>
          <node id="4" lat="45.1320" lon="42.0270"/>
          <node id="5" lat="45.1313" lon="42.0273"/>
          <node id="6" lat="45.1313" lon="42.0275"/>
          <node id="7" lat="45.1315" lon="42.0275"/>
          <node id="8" lat="45.1315" lon="42.0273"/>
          <way id="101"><nd ref="1"/><nd ref="2"/><nd ref="3"/></way>
          <way id="102"><nd ref="3"/><nd ref="4"/><nd ref="1"/></way>
          <way id="103"><nd ref="5"/><nd ref="6"/><nd ref="7"/><nd ref="8"/><nd ref="5"/></way>
          <relation id="900">
            <member type="way" ref="101" role="outer"/>
            <member type="way" ref="102" role="outer"/>
            <member type="way" ref="103" role="inner"/>
            <tag k="type" v="multipolygon"/>
            <tag k="building" v="yes"/>
            <tag k="name" v="Сложный корпус"/>
          </relation>
        </osm>"""
        with tempfile.TemporaryDirectory() as td:
            src = Path(td) / "multipolygon.osm"
            dst = Path(td) / "out.json"
            src.write_text(xml, encoding="utf-8")
            result = convert(src, dst, 42.0270, 45.1310, 0.5, 256)
            features = [f for group in result["tiles"].values() for f in group]
            self.assertEqual(len(features), 1)
            feature = features[0]
            self.assertEqual(feature["id"], "relation/900")
            self.assertEqual(feature["geometry"], "MultiPolygon")
            self.assertEqual(len(feature["coordinates"]), 1)
            self.assertEqual(len(feature["coordinates"][0]), 2)
            self.assertEqual(result["counts"], {"building": 1})
            self.assertEqual(result["multipolygon_diagnostics"]["multipolygons_converted"], 1)
            self.assertEqual(result["multipolygon_diagnostics"]["multipolygon_member_ways_absorbed"], 3)
            self.assertEqual(result["multipolygon_diagnostics"]["multipolygon_rings_unclosed"], 0)

    def test_lostcities_predefined_export_maps_osm_to_chunk_assets(self):
        road = {"id": "road/1", "kind": "road", "geometry": "LineString",
                "coordinates": [[-20, 8], [40, 8]],
                "tags": {"highway": "residential"}}
        bridge = {"id": "road/bridge", "kind": "road", "geometry": "LineString",
                  "coordinates": [[0, 40], [80, 40]],
                  "tags": {"highway": "primary", "bridge": "yes", "layer": "1"}}
        small = {"id": "building/small", "kind": "building", "geometry": "Polygon",
                 "coordinates": [[17, 20], [21, 20], [21, 24],
                                 [17, 24], [17, 20]],
                 "tags": {"building": "house"}}
        large = {"id": "building/large", "kind": "building", "geometry": "Polygon",
                 "coordinates": [[18, 20], [26, 20], [26, 28],
                                 [18, 28], [18, 20]],
                 "tags": {"building": "house"}}
        data = {"format": "citygrid-osm-v2",
                "tiles": {"0,0": [road, bridge, small, large]}}
        asset, diagnostics = export_predefined_city(
            data, center_chunk_x=10, center_chunk_z=-4
        )
        self.assertEqual(asset["dimension"], "minecraft:overworld")
        self.assertEqual((asset["chunkx"], asset["chunkz"]), (10, -4))
        self.assertEqual(asset["citystyle"], "citygrid:mikhaylovsk")
        self.assertEqual(asset["buildings"], [
            {"building": "citygrid:mikhaylovsk_house", "chunkx": 1, "chunkz": 1}
        ])
        self.assertEqual(
            {(s["chunkx"], s["chunkz"]) for s in asset["streets"]},
            {(-2, 0), (-1, 0), (0, 0), (1, 0), (2, 0)}
        )
        self.assertEqual(diagnostics["source_buildings"], 2)
        self.assertEqual(diagnostics["unique_building_chunks"], 1)
        self.assertEqual(diagnostics["building_chunk_collisions"], 1)
        self.assertEqual(diagnostics["street_chunks"], 5)
        self.assertEqual(asset["radius"], 128)
        self.assertGreaterEqual(diagnostics["source_extent_blocks_from_origin"], 40)


    def test_lostcities_export_accepts_archived_citygrid_v1_map(self):
        data = {
            "schema": "citygrid.city.v1",
            "features": [
                {"osm_type": "way", "osm_id": "house-1", "kind": "building",
                 "geometry": [[17, 20], [25, 20], [25, 28], [17, 28], [17, 20]],
                 "closed": True, "tags": {"building": "house"}},
                {"osm_type": "way", "osm_id": "road-1", "kind": "road",
                 "geometry": [[-20, 8], [40, 8]],
                 "closed": False, "tags": {"highway": "residential"}}
            ]
        }
        asset, diagnostics = export_predefined_city(data)
        self.assertEqual(len(asset["buildings"]), 1)
        self.assertEqual(asset["buildings"][0]["building"],
                         "citygrid:mikhaylovsk_house")
        self.assertEqual(diagnostics["source_buildings"], 1)
        self.assertEqual(diagnostics["source_road_features"], 1)
        self.assertEqual(diagnostics["street_chunks"], 5)
        self.assertEqual(asset["radius"], 128)

    def test_lostcities_export_rejects_wrong_input_schema(self):
        with self.assertRaises(ValueError):
            export_predefined_city({"format": "unknown", "tiles": {}})


if __name__ == "__main__":
    unittest.main()
