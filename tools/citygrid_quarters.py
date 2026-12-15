#!/usr/bin/env python3
"""Derive road-bounded urban quarters from CityGrid OSM v2 data.

The planner is a development-time geometry stage. It does not place Minecraft
blocks. It splits road centre lines at intersections, extracts bounded planar
faces, assigns building footprints, and orders quarters from outskirts inward.
"""
from __future__ import annotations

import argparse
import json
import math
from collections import defaultdict, deque
from pathlib import Path

EXCLUDED_ROADS = {"footway", "cycleway", "path", "steps", "bridleway", "track"}
EPS = 1e-9


def point_in_ring(point, ring):
    x, z = point
    inside = False
    j = len(ring) - 1
    for i, current in enumerate(ring):
        xi, zi = current
        xj, zj = ring[j]
        if (zi > z) != (zj > z):
            crossing_x = (xj - xi) * (z - zi) / ((zj - zi) or EPS) + xi
            if x < crossing_x:
                inside = not inside
        j = i
    return inside


def ring_centroid(ring):
    area2 = cx = cz = 0.0
    for i in range(len(ring) - 1):
        x1, z1 = ring[i]
        x2, z2 = ring[i + 1]
        cross = x1 * z2 - x2 * z1
        area2 += cross
        cx += (x1 + x2) * cross
        cz += (z1 + z2) * cross
    if abs(area2) < EPS:
        points = ring[:-1] if len(ring) > 1 else ring
        return (sum(p[0] for p in points) / len(points),
                sum(p[1] for p in points) / len(points))
    return cx / (3 * area2), cz / (3 * area2)


def polygon_area(ring):
    return abs(sum(ring[i][0] * ring[i + 1][1] -
                   ring[i + 1][0] * ring[i][1]
                   for i in range(len(ring) - 1))) / 2.0


def _cross(ax, az, bx, bz):
    return ax * bz - az * bx


def segment_intersection(a, b, c, d):
    """Return (t,u) for a proper or endpoint intersection; ignore collinear overlaps."""
    rx, rz = b[0] - a[0], b[1] - a[1]
    sx, sz = d[0] - c[0], d[1] - c[1]
    den = _cross(rx, rz, sx, sz)
    if abs(den) < EPS:
        return None
    qpx, qpz = c[0] - a[0], c[1] - a[1]
    t = _cross(qpx, qpz, sx, sz) / den
    u = _cross(qpx, qpz, rx, rz) / den
    if -EPS <= t <= 1 + EPS and -EPS <= u <= 1 + EPS:
        return max(0.0, min(1.0, t)), max(0.0, min(1.0, u))
    return None


def _segment_cells(a, b, cell_size):
    min_x, max_x = sorted((a[0], b[0]))
    min_z, max_z = sorted((a[1], b[1]))
    for gx in range(math.floor(min_x / cell_size), math.floor(max_x / cell_size) + 1):
        for gz in range(math.floor(min_z / cell_size), math.floor(max_z / cell_size) + 1):
            yield gx, gz


def build_planar_graph(roads, cell_size=128.0):
    """Split road segments at intersections and return an undirected planar graph."""
    segments = []
    for feature in roads:
        tags = feature.get("tags", {})
        if tags.get("highway") in EXCLUDED_ROADS:
            continue
        # Grade-separated crossings must not create false at-grade junctions.
        if tags.get("bridge", "no") not in {"no", "false", "0", ""}:
            continue
        if tags.get("tunnel", "no") not in {"no", "false", "0", ""}:
            continue
        try:
            if int(tags.get("layer", "0")) != 0:
                continue
        except ValueError:
            continue
        coords = feature.get("coordinates", [])
        for a, b in zip(coords, coords[1:]):
            if math.dist(a, b) > 0.05:
                segments.append((tuple(a), tuple(b)))

    cuts = [[0.0, 1.0] for _ in segments]
    buckets = defaultdict(list)
    for index, (a, b) in enumerate(segments):
        for cell in _segment_cells(a, b, cell_size):
            buckets[cell].append(index)

    candidate_pairs = set()
    for indices in buckets.values():
        unique = sorted(set(indices))
        for i, left in enumerate(unique):
            for right in unique[i + 1:]:
                candidate_pairs.add((left, right))

    intersection_count = 0
    for left, right in sorted(candidate_pairs):
        a, b = segments[left]
        c, d = segments[right]
        hit = segment_intersection(a, b, c, d)
        if hit is None:
            continue
        t, u = hit
        cuts[left].append(t)
        cuts[right].append(u)
        if EPS < t < 1 - EPS or EPS < u < 1 - EPS:
            intersection_count += 1

    adjacency = defaultdict(set)
    vertices = {}

    def vertex_id(point):
        key = (round(point[0], 2), round(point[1], 2))
        vertices[key] = key
        return key

    edge_count = 0
    for (a, b), values in zip(segments, cuts):
        values = sorted(set(round(v, 10) for v in values))
        points = [(a[0] + (b[0] - a[0]) * t,
                   a[1] + (b[1] - a[1]) * t) for t in values]
        ids = [vertex_id(p) for p in points]
        for u, v in zip(ids, ids[1:]):
            if u != v and v not in adjacency[u]:
                adjacency[u].add(v)
                adjacency[v].add(u)
                edge_count += 1
    return vertices, adjacency, {"road_segments": len(segments),
                                 "candidate_segment_pairs": len(candidate_pairs),
                                 "intersections_split": intersection_count,
                                 "graph_edges": edge_count,
                                 "graph_vertices": len(vertices)}


def extract_faces(vertices, adjacency, min_area=400.0, max_area=2_000_000.0):
    """Walk directed half-edges; positive signed faces are bounded left-hand faces."""
    ordered = {
        vertex: sorted(neighbours,
                       key=lambda n: math.atan2(n[1] - vertex[1], n[0] - vertex[0]))
        for vertex, neighbours in adjacency.items()
    }
    visited = set()
    faces = []
    for start_u in sorted(ordered):
        for start_v in ordered[start_u]:
            if (start_u, start_v) in visited:
                continue
            u, v = start_u, start_v
            ring = []
            closed = False
            for _ in range(max(8, len(ordered) * 4)):
                if (u, v) in visited:
                    closed = (u, v) == (start_u, start_v)
                    break
                visited.add((u, v))
                ring.append(u)
                neighbours = ordered.get(v, [])
                try:
                    reverse_index = neighbours.index(u)
                except ValueError:
                    break
                # Previous CCW neighbour keeps the traversed face on the left.
                w = neighbours[(reverse_index - 1) % len(neighbours)]
                u, v = v, w
                if (u, v) == (start_u, start_v):
                    closed = True
                    break
            if not closed or len(ring) < 3:
                continue
            closed_ring = ring + [ring[0]]
            signed_area = sum(closed_ring[i][0] * closed_ring[i + 1][1] -
                              closed_ring[i + 1][0] * closed_ring[i][1]
                              for i in range(len(closed_ring) - 1)) / 2.0
            area = abs(signed_area)
            if signed_area <= EPS or not (min_area <= area <= max_area):
                continue
            centroid = ring_centroid(closed_ring)
            faces.append({"ring": [[round(x, 2), round(z, 2)] for x, z in closed_ring],
                          "area_blocks2": round(area, 2),
                          "centroid": [round(centroid[0], 2), round(centroid[1], 2)]})
    faces.sort(key=lambda f: (f["centroid"][0], f["centroid"][1], f["area_blocks2"]))
    return faces


def feature_centroid(feature):
    geometry = feature.get("geometry")
    coords = feature.get("coordinates", [])
    if geometry == "Polygon":
        return ring_centroid(coords)
    if geometry == "MultiPolygon":
        weighted = []
        for polygon in coords:
            if not polygon:
                continue
            outer = polygon[0]
            area = polygon_area(outer)
            if area > EPS:
                weighted.append((ring_centroid(outer), area))
        if weighted:
            total = sum(a for _, a in weighted)
            return (sum(c[0] * a for c, a in weighted) / total,
                    sum(c[1] * a for c, a in weighted) / total)
    points = coords if geometry == "LineString" else []
    if points:
        return (sum(p[0] for p in points) / len(points),
                sum(p[1] for p in points) / len(points))
    return None


def building_inside(building, point):
    geometry = building.get("geometry")
    coords = building.get("coordinates", [])
    if geometry == "Polygon":
        return point_in_ring(point, coords)
    if geometry == "MultiPolygon":
        for polygon in coords:
            if not polygon or not point_in_ring(point, polygon[0]):
                continue
            if not any(point_in_ring(point, hole) for hole in polygon[1:]):
                return True
    return False


def ring_bounds(ring):
    return (min(p[0] for p in ring), min(p[1] for p in ring),
            max(p[0] for p in ring), max(p[1] for p in ring))


def building_placement_record(building):
    """Return a deterministic, lossless footprint record for later runtime placement."""
    geometry = building.get("geometry")
    coords = building.get("coordinates", [])
    # CityGrid v2 stores Polygon as a single flat ring and MultiPolygon
    # as a list of polygons, each containing an outer ring and optional holes.
    polygons = [[coords]] if geometry == "Polygon" else coords if geometry == "MultiPolygon" else []
    valid = [polygon for polygon in polygons
             if polygon and len(polygon[0]) >= 4 and
             all(len(ring) >= 4 for ring in polygon)]
    if not valid:
        return None
    all_outer_points = [point for polygon in valid for point in polygon[0]]
    bounds = ring_bounds(all_outer_points)
    area = 0.0
    for polygon in valid:
        area += polygon_area(polygon[0])
        area -= sum(polygon_area(hole) for hole in polygon[1:])
    center = feature_centroid(building)
    tags = building.get("tags", {})
    try:
        levels = max(1, min(80, int(tags.get("building:levels", "0"))))
    except (TypeError, ValueError):
        levels = None
    return {
        "id": building["id"],
        "geometry": geometry,
        "coordinates": coords,
        "centroid": [round(center[0], 2), round(center[1], 2)] if center else None,
        "bounds": [round(value, 2) for value in bounds],
        "footprint_area_blocks2": round(max(0.0, area), 2),
        "district": building.get("district", "mikhaylovsk"),
        "building_type": tags.get("building", "yes"),
        "levels": levels,
        "name": tags.get("name") or tags.get("name:ru")
    }


ROAD_HALF_WIDTH_BLOCKS = {
    "motorway": 7.0, "trunk": 6.0, "primary": 5.0,
    "secondary": 4.0, "tertiary": 3.5, "residential": 3.0,
    "unclassified": 2.5, "service": 2.0, "living_street": 2.0,
    "road": 3.0
}
DEFAULT_ROAD_HALF_WIDTH_BLOCKS = 3.0
BUILDING_CLEARANCE_BLOCKS = 1.5
ROAD_SEARCH_RADIUS_BLOCKS = 32.0


def point_segment_distance(point, a, b):
    dx, dz = b[0] - a[0], b[1] - a[1]
    length2 = dx * dx + dz * dz
    if length2 < EPS:
        return math.dist(point, a)
    t = max(0.0, min(1.0, ((point[0] - a[0]) * dx +
                           (point[1] - a[1]) * dz) / length2))
    projection = (a[0] + t * dx, a[1] + t * dz)
    return math.dist(point, projection)


def segment_distance(a, b, c, d):
    if segment_intersection(a, b, c, d) is not None:
        return 0.0
    return min(point_segment_distance(a, c, d),
               point_segment_distance(b, c, d),
               point_segment_distance(c, a, b),
               point_segment_distance(d, a, b))


def _feature_polygons(geometry, coords):
    if geometry == "Polygon":
        return [[coords]] if coords else []
    if geometry == "MultiPolygon":
        return coords
    return []


def _ring_edges(ring):
    return zip(ring, ring[1:])


def _point_in_polygon(point, polygon):
    if not polygon or not point_in_ring(point, polygon[0]):
        return False
    return not any(point_in_ring(point, hole) for hole in polygon[1:])


def footprints_overlap(left, right):
    """Check footprint intersection/containment, respecting polygon holes."""
    left_polys = _feature_polygons(left["geometry"], left["coordinates"])
    right_polys = _feature_polygons(right["geometry"], right["coordinates"])
    for lp in left_polys:
        if not lp:
            continue
        for rp in right_polys:
            if not rp:
                continue
            if any(segment_distance(a, b, c, d) < EPS
                   for a, b in _ring_edges(lp[0])
                   for c, d in _ring_edges(rp[0])):
                return True
            if any(_point_in_polygon(point, rp) for point in lp[0][:-1]):
                return True
            if any(_point_in_polygon(point, lp) for point in rp[0][:-1]):
                return True
    return False


def build_road_width_index(roads, cell_size=128.0):
    """Index at-grade road centre-line segments with conservative width estimates."""
    buckets = defaultdict(list)
    segments = []
    for feature in roads:
        tags = feature.get("tags", {})
        highway = tags.get("highway", "road")
        if highway in EXCLUDED_ROADS:
            continue
        if tags.get("bridge", "no") not in {"no", "false", "0", ""}:
            continue
        if tags.get("tunnel", "no") not in {"no", "false", "0", ""}:
            continue
        try:
            if int(tags.get("layer", "0")) != 0:
                continue
        except (TypeError, ValueError):
            continue
        half_width = ROAD_HALF_WIDTH_BLOCKS.get(highway, DEFAULT_ROAD_HALF_WIDTH_BLOCKS)
        coords = feature.get("coordinates", [])
        for segment_index, (a, b) in enumerate(zip(coords, coords[1:])):
            if math.dist(a, b) <= 0.05:
                continue
            record = {
                "id": feature.get("id", "road/unknown"),
                "segment_index": segment_index,
                "a": tuple(a), "b": tuple(b),
                "highway": highway, "half_width_blocks": half_width
            }
            index = len(segments)
            segments.append(record)
            for cell in _segment_cells(a, b, cell_size):
                buckets[cell].append(index)
    return {"segments": segments, "buckets": buckets, "cell_size": cell_size}


def road_corridor_ring(a, b, half_width):
    """Build a square-capped rectangle around one road centre-line segment."""
    dx, dz = b[0] - a[0], b[1] - a[1]
    length = math.hypot(dx, dz)
    if length < EPS:
        return None
    ux, uz = dx / length, dz / length
    nx, nz = -uz * half_width, ux * half_width
    start = (a[0] - ux * half_width, a[1] - uz * half_width)
    end = (b[0] + ux * half_width, b[1] + uz * half_width)
    points = [
        (start[0] + nx, start[1] + nz),
        (end[0] + nx, end[1] + nz),
        (end[0] - nx, end[1] - nz),
        (start[0] - nx, start[1] - nz)
    ]
    ring = [[round(x, 2), round(z, 2)] for x, z in points]
    ring.append(ring[0])
    return ring


def road_corridors_for_quarter(face, road_index, tolerance=0.5):
    """Return buffered road-segment strips coincident with a quarter boundary."""
    ring = face["ring"]
    bounds = ring_bounds(ring)
    candidate_ids = set()
    for cell in _bounds_cells(bounds, road_index["cell_size"]):
        candidate_ids.update(road_index["buckets"].get(cell, []))
    boundary_edges = list(_ring_edges(ring))
    corridors = []
    for segment_id in sorted(candidate_ids):
        road = road_index["segments"][segment_id]
        distance = min((segment_distance(a, b, road["a"], road["b"])
                        for a, b in boundary_edges), default=float("inf"))
        if distance > tolerance:
            continue
        polygon = road_corridor_ring(road["a"], road["b"],
                                     road["half_width_blocks"])
        if polygon:
            corridors.append({
                "road_id": road["id"],
                "road_segment_index": road["segment_index"],
                "highway": road["highway"],
                "estimated_width_blocks": round(
                    road["half_width_blocks"] * 2, 2
                ),
                "geometry": "Polygon",
                "coordinates": [polygon],
                "centerline": [
                    [round(road["a"][0], 2), round(road["a"][1], 2)],
                    [round(road["b"][0], 2), round(road["b"][1], 2)]
                ]
            })
    return corridors


def _garage_access_field(component, cell_size, road_corridors):
    """Build one multi-source shortest-path field from free cells beside roads."""
    available = set(component)
    targets = {}
    for cell in available:
        center = ((cell[0] + 0.5) * cell_size,
                  (cell[1] + 0.5) * cell_size)
        for corridor in road_corridors:
            centerline = corridor.get("centerline")
            if not centerline or len(centerline) != 2:
                continue
            distance = point_segment_distance(center, centerline[0], centerline[1])
            road_half_width = corridor["estimated_width_blocks"] / 2.0
            if distance <= road_half_width + cell_size * 1.5:
                previous = targets.get(cell)
                if previous is None or distance < previous["distance_blocks"]:
                    targets[cell] = {
                        "road_id": corridor["road_id"],
                        "distance_blocks": distance
                    }
    parents = {}
    queue = deque()
    for cell in sorted(targets, key=lambda item: (item[1], item[0])):
        parents[cell] = None
        queue.append(cell)
    while queue:
        cell = queue.popleft()
        for neighbour in ((cell[0] - 1, cell[1]), (cell[0] + 1, cell[1]),
                          (cell[0], cell[1] - 1), (cell[0], cell[1] + 1)):
            if neighbour in available and neighbour not in parents:
                parents[neighbour] = cell
                queue.append(neighbour)
    return {"parents": parents, "targets": targets}


def _garage_access_route(pad_cells, access_field, cell_size,
                         max_distance_blocks=48.0):
    """Trace the shortest unobstructed path from a pad edge to the road field."""
    parents = access_field["parents"]
    pad_edge = []
    for gx, gz in pad_cells:
        if any(neighbour not in pad_cells for neighbour in (
            (gx - 1, gz), (gx + 1, gz), (gx, gz - 1), (gx, gz + 1)
        )):
            pad_edge.append((gx, gz))
    reachable = [cell for cell in pad_edge if cell in parents]
    if not reachable:
        return None
    start = min(reachable, key=lambda cell: (
        self_distance(cell, parents, cell_size), cell[1], cell[0]
    ))
    length = self_distance(start, parents, cell_size)
    if length > max_distance_blocks:
        return None
    path = []
    cursor = start
    while cursor is not None:
        path.append(cursor)
        cursor = parents[cursor]
    target_cell = path[-1]
    target = access_field["targets"].get(target_cell)
    if target is None:
        return None
    return {
        "road_id": target["road_id"],
        "length_blocks": round(length, 2),
        "grid_cells": [[gx, gz] for gx, gz in path],
        "status": "connected"
    }


def self_distance(cell, parents, cell_size):
    steps = 0
    cursor = cell
    while parents[cursor] is not None:
        steps += 1
        cursor = parents[cursor]
    return steps * cell_size


def _garage_pad_options(component, cell_size, road_corridors, limit=8):
    """Fit deterministic rectangular garage pads wholly inside a free-cell component."""
    occupied = set(component)
    if not occupied:
        return []
    min_x = min(cell[0] for cell in occupied)
    max_x = max(cell[0] for cell in occupied)
    min_z = min(cell[1] for cell in occupied)
    max_z = max(cell[1] for cell in occupied)

    # Candidate dimensions are expressed in 4-block raster cells.
    # Include compact single-bay and larger two-bay footprints.
    dimensions = [(2, 2), (2, 3), (3, 2), (2, 4),
                  (4, 2), (3, 3), (3, 4), (4, 3)]
    access_field = _garage_access_field(occupied, cell_size, road_corridors)
    options = []
    for width_cells, depth_cells in dimensions:
        for x in range(min_x, max_x - width_cells + 2):
            for z in range(min_z, max_z - depth_cells + 2):
                cells = {(gx, gz)
                         for gx in range(x, x + width_cells)
                         for gz in range(z, z + depth_cells)}
                if not cells.issubset(occupied):
                    continue
                center = ((x + width_cells / 2) * cell_size,
                          (z + depth_cells / 2) * cell_size)
                access_route = _garage_access_route(
                    cells, access_field, cell_size
                )
                if access_route is None:
                    continue
                nearest = None
                for corridor in road_corridors:
                    centerline = corridor.get("centerline")
                    if not centerline or len(centerline) != 2:
                        continue
                    a, b = centerline
                    distance = point_segment_distance(center, a, b)
                    if nearest is None or distance < nearest["distance_blocks"]:
                        dx, dz = b[0] - a[0], b[1] - a[1]
                        nearest = {
                            "road_id": corridor["road_id"],
                            "distance_blocks": distance,
                            "alignment": "east_west" if abs(dx) >= abs(dz)
                                         else "north_south"
                        }
                options.append({
                    "bounds": [round(x * cell_size, 2),
                               round(z * cell_size, 2),
                               round((x + width_cells) * cell_size, 2),
                               round((z + depth_cells) * cell_size, 2)],
                    "width_blocks": round(width_cells * cell_size, 2),
                    "depth_blocks": round(depth_cells * cell_size, 2),
                    "area_blocks2": round(width_cells * depth_cells *
                                          cell_size * cell_size, 2),
                    "nearest_road_id": nearest["road_id"] if nearest else None,
                    "distance_to_road_blocks": round(nearest["distance_blocks"], 2)
                        if nearest else None,
                    "road_alignment": nearest["alignment"] if nearest else "unoriented",
                    "driveway_access": access_route
                })
    options.sort(key=lambda item: (
        item["distance_to_road_blocks"] is None,
        item["distance_to_road_blocks"] if item["distance_to_road_blocks"] is not None
        else float("inf"),
        -item["area_blocks2"], item["bounds"][0], item["bounds"][1]
    ))
    # Remove heavily overlapping alternatives: retain a compact shortlist.
    selected = []
    for option in options:
        x1, z1, x2, z2 = option["bounds"]
        overlaps = False
        for prior in selected:
            a1, b1, a2, b2 = prior["bounds"]
            if x1 < a2 and a1 < x2 and z1 < b2 and b1 < z2:
                overlaps = True
                break
        if not overlaps:
            selected.append(option)
        if len(selected) >= limit:
            break
    for index, option in enumerate(selected, start=1):
        option["id"] = f"garage-pad/{index:02d}"
    return selected


def find_open_space_candidates(quarter, cell_size=4.0, minimum_area=64.0):
    """Raster-sample quarter interiors and group unoccupied cells into usable patches."""
    ring = quarter["coordinates"][0]
    min_x, min_z, max_x, max_z = ring_bounds(ring)
    x_start, z_start = math.floor(min_x / cell_size), math.floor(min_z / cell_size)
    x_end, z_end = math.floor(max_x / cell_size), math.floor(max_z / cell_size)
    free = set()
    buildings = [
        _feature_polygons(item["geometry"], item["coordinates"])
        for item in quarter["building_placements"]
    ]
    road_rings = [
        corridor["coordinates"][0]
        for corridor in quarter["road_corridors"]
    ]
    for gx in range(x_start, x_end + 1):
        cx = (gx + 0.5) * cell_size
        for gz in range(z_start, z_end + 1):
            cz = (gz + 0.5) * cell_size
            point = (cx, cz)
            if not point_in_ring(point, ring):
                continue
            blocked = False
            for polygons in buildings:
                for polygon in polygons:
                    if not polygon:
                        continue
                    if _point_in_polygon(point, polygon):
                        blocked = True
                        break
                    if any(point_segment_distance(point, a, b) <
                           BUILDING_CLEARANCE_BLOCKS
                           for a, b in _ring_edges(polygon[0])):
                        blocked = True
                        break
                if blocked:
                    break
            if blocked or any(point_in_ring(point, road_ring)
                              for road_ring in road_rings):
                continue
            free.add((gx, gz))

    candidates = []
    remaining = set(free)
    while remaining:
        seed = min(remaining, key=lambda cell: (cell[1], cell[0]))
        remaining.remove(seed)
        stack = [seed]
        component = []
        while stack:
            cell = stack.pop()
            component.append(cell)
            gx, gz = cell
            for neighbour in ((gx - 1, gz), (gx + 1, gz),
                              (gx, gz - 1), (gx, gz + 1)):
                if neighbour in remaining:
                    remaining.remove(neighbour)
                    stack.append(neighbour)
        area = len(component) * cell_size * cell_size
        if area < minimum_area:
            continue
        xs = [cell[0] for cell in component]
        zs = [cell[1] for cell in component]
        min_gx, max_gx = min(xs), max(xs)
        min_gz, max_gz = min(zs), max(zs)
        width = (max_gx - min_gx + 1) * cell_size
        depth = (max_gz - min_gz + 1) * cell_size
        recommended_uses = []
        if area >= 64.0:
            recommended_uses.append("yard")
        garage_options = _garage_pad_options(
            component, cell_size, quarter["road_corridors"]
        )
        if garage_options:
            recommended_uses.append("garage_pad")
        rows = defaultdict(list)
        for gx, gz in component:
            rows[gz].append(gx)
        cell_runs = []
        for gz in sorted(rows):
            row_x = sorted(rows[gz])
            run_start = previous = row_x[0]
            for gx in row_x[1:]:
                if gx != previous + 1:
                    cell_runs.append([gz, run_start, previous])
                    run_start = gx
                previous = gx
            cell_runs.append([gz, run_start, previous])
        candidates.append({
            "area_blocks2": round(area, 2),
            "bounds": [round(min_gx * cell_size, 2),
                       round(min_gz * cell_size, 2),
                       round((max_gx + 1) * cell_size, 2),
                       round((max_gz + 1) * cell_size, 2)],
            "width_blocks": round(width, 2),
            "depth_blocks": round(depth, 2),
            "recommended_uses": recommended_uses,
            "garage_pad_options": garage_options,
            "grid": {"cell_size_blocks": cell_size,
                     "cell_runs_z_xstart_xend": cell_runs}
        })
    candidates.sort(key=lambda item: (
        -item["area_blocks2"], item["bounds"][0], item["bounds"][1]
    ))
    for index, candidate in enumerate(candidates, start=1):
        candidate["id"] = f'{quarter["id"]}/open-space/{index:03d}'
    return candidates


def assess_road_clearance(placement, road_index):
    bounds = placement["bounds"]
    radius = ROAD_SEARCH_RADIUS_BLOCKS
    search_bounds = (bounds[0] - radius, bounds[1] - radius,
                     bounds[2] + radius, bounds[3] + radius)
    candidate_ids = set()
    for cell in _bounds_cells(search_bounds, road_index["cell_size"]):
        candidate_ids.update(road_index["buckets"].get(cell, []))
    polygons = _feature_polygons(placement["geometry"], placement["coordinates"])
    edges = [(a, b) for polygon in polygons if polygon
             for a, b in _ring_edges(polygon[0])]
    best = None
    for segment_id in sorted(candidate_ids):
        road = road_index["segments"][segment_id]
        distance = min((segment_distance(a, b, road["a"], road["b"])
                        for a, b in edges), default=float("inf"))
        if best is None or distance < best["distance_blocks"]:
            best = {"road_id": road["id"], "road_segment_index": road["segment_index"],
                    "highway": road["highway"], "distance_blocks": distance,
                    "half_width_blocks": road["half_width_blocks"]}
    if best is None:
        return {"status": "no_road_within_search_radius",
                "search_radius_blocks": radius}
    required = best["half_width_blocks"] + BUILDING_CLEARANCE_BLOCKS
    return {
        "status": "clear" if best["distance_blocks"] >= required else "road_clearance_conflict",
        "nearest_road_id": best["road_id"],
        "nearest_road_segment_index": best["road_segment_index"],
        "nearest_road_type": best["highway"],
        "distance_to_road_centerline_blocks": round(best["distance_blocks"], 2),
        "estimated_road_half_width_blocks": best["half_width_blocks"],
        "additional_building_clearance_blocks": BUILDING_CLEARANCE_BLOCKS,
        "required_distance_blocks": round(required, 2)
    }


def _bounds_cells(bounds, cell_size):
    min_x, min_z, max_x, max_z = bounds
    for gx in range(math.floor(min_x / cell_size), math.floor(max_x / cell_size) + 1):
        for gz in range(math.floor(min_z / cell_size), math.floor(max_z / cell_size) + 1):
            yield gx, gz


def index_quarters(faces, cell_size=256.0):
    """Index quarter bounding boxes so each building tests only nearby faces."""
    buckets = defaultdict(list)
    for index, face in enumerate(faces):
        for cell in _bounds_cells(ring_bounds(face["ring"]), cell_size):
            buckets[cell].append(index)
    return buckets


def plan(data, min_area=400.0, max_area=2_000_000.0, core_fraction=0.18,
         middle_fraction=0.55, spatial_cell_size=256.0):
    if data.get("format") != "citygrid-osm-v2":
        raise ValueError("Expected citygrid-osm-v2 input")
    features = [f for tile in data.get("tiles", {}).values() for f in tile]
    roads = [f for f in features if f.get("kind") == "road"]
    buildings = [f for f in features if f.get("kind") == "building"]
    vertices, adjacency, diagnostics = build_planar_graph(roads)
    faces = extract_faces(vertices, adjacency, min_area, max_area)

    city_extent = max((max(abs(p[0]), abs(p[1])) for f in faces
                       for p in f["ring"]), default=0.0)
    core_limit = city_extent * core_fraction
    middle_limit = city_extent * middle_fraction

    quarters = []
    assigned_buildings = set()
    quarter_index = index_quarters(faces, spatial_cell_size)
    road_width_index = build_road_width_index(roads)
    quarter_members = [[] for _ in faces]
    quarter_placements = [[] for _ in faces]
    quarter_harmony = [0 for _ in faces]
    for building in buildings:
        center = feature_centroid(building)
        if center is None:
            continue
        cell = (math.floor(center[0] / spatial_cell_size),
                math.floor(center[1] / spatial_cell_size))
        for face_index in quarter_index.get(cell, []):
            ring = faces[face_index]["ring"]
            if building_inside({"geometry": "Polygon", "coordinates": ring}, center):
                quarter_members[face_index].append(building["id"])
                placement = building_placement_record(building)
                if placement:
                    placement["road_clearance"] = assess_road_clearance(
                        placement, road_width_index
                    )
                    quarter_placements[face_index].append(placement)
                assigned_buildings.add(building["id"])
                if building.get("district") == "harmony":
                    quarter_harmony[face_index] += 1

    for index, face in enumerate(faces, start=1):
        ring = face["ring"]
        centroid = face["centroid"]
        members = quarter_members[index - 1]
        harmony_count = quarter_harmony[index - 1]
        radius = max(abs(centroid[0]), abs(centroid[1]))
        if radius <= core_limit:
            zone = "center"
        elif radius <= middle_limit:
            zone = "inner"
        else:
            zone = "outskirts"
        district = "harmony" if members and harmony_count > len(members) / 2 else "mikhaylovsk"
        quarters.append({
            "id": f"quarter/{index:05d}",
            "geometry": "Polygon",
            "coordinates": [ring],
            "centroid": centroid,
            "area_blocks2": face["area_blocks2"],
            "zone": zone,
            "district": district,
            "building_count": len(members),
            "building_ids": sorted(members),
            "building_placements": sorted(
                quarter_placements[index - 1], key=lambda item: item["id"]
            ),
            "road_corridors": road_corridors_for_quarter(face, road_width_index)
        })

    # Find candidate yard/garage areas from unoccupied quarter-interior cells.
    for quarter in quarters:
        quarter["open_space_candidates"] = find_open_space_candidates(quarter)

    # Detect footprint intersections within each quarter before runtime placement.
    for quarter in quarters:
        placements = quarter["building_placements"]
        overlap_map = {item["id"]: [] for item in placements}
        for left_index, left in enumerate(placements):
            for right in placements[left_index + 1:]:
                lb, rb = left["bounds"], right["bounds"]
                if (lb[0] > rb[2] or rb[0] > lb[2] or
                    lb[1] > rb[3] or rb[1] > lb[3]):
                    continue
                if footprints_overlap(left, right):
                    overlap_map[left["id"]].append(right["id"])
                    overlap_map[right["id"]].append(left["id"])
        for placement in placements:
            placement["overlapping_building_ids"] = sorted(
                overlap_map[placement["id"]]
            )
            placement["footprint_status"] = (
                "overlap_conflict" if overlap_map[placement["id"]] else "clear"
            )

    # Explicit generation sequence: outermost quarters first, central square last.
    quarters.sort(key=lambda q: (
        -max(abs(q["centroid"][0]), abs(q["centroid"][1])),
        q["centroid"][0], q["centroid"][1], q["id"]
    ))
    for order, quarter in enumerate(quarters, start=1):
        quarter["generation_order"] = order

    return {
        "format": "citygrid-quarters-v1",
        "source_format": data["format"],
        "center": {"x": 0.0, "z": 0.0, "basis": "configured OSM projection origin"},
        "layout": "road_bounded_quarters",
        "center_shape": "square",
        "generation_direction": "outskirts_to_center",
        "generation_order": [q["id"] for q in quarters],
        "parameters": {"minimum_quarter_area_blocks2": min_area,
                       "maximum_quarter_area_blocks2": max_area,
                       "spatial_index_cell_size_blocks": spatial_cell_size,
                       "center_square_half_extent_blocks": round(core_limit, 2),
                       "inner_zone_limit_blocks": round(middle_limit, 2)},
        "diagnostics": {
            **diagnostics,
            "bounded_quarters": len(quarters),
            "buildings_total": len(buildings),
            "buildings_assigned": len(assigned_buildings),
            "buildings_unassigned": len(buildings) - len(assigned_buildings),
            "roads_indexed_for_clearance": len(road_width_index["segments"]),
            "road_corridor_segments": sum(len(q["road_corridors"]) for q in quarters),
            "open_space_candidates": sum(
                len(q["open_space_candidates"]) for q in quarters
            ),
            "building_road_clearance_conflicts": sum(
                item["road_clearance"]["status"] == "road_clearance_conflict"
                for quarter in quarters for item in quarter["building_placements"]
            ),
            "building_footprint_overlap_conflicts": sum(
                item["footprint_status"] == "overlap_conflict"
                for quarter in quarters for item in quarter["building_placements"]
            )
        },
        "quarters": quarters
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("input", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--min-area", type=float, default=400.0)
    parser.add_argument("--max-area", type=float, default=2_000_000.0)
    parser.add_argument("--core-fraction", type=float, default=0.18)
    parser.add_argument("--middle-fraction", type=float, default=0.55)
    parser.add_argument("--spatial-cell-size", type=float, default=256.0)
    args = parser.parse_args()
    if args.min_area <= 0 or args.max_area <= args.min_area:
        parser.error("area limits must be positive and max-area must exceed min-area")
    if not (0 < args.core_fraction < args.middle_fraction < 1):
        parser.error("fractions must satisfy 0 < core-fraction < middle-fraction < 1")
    if args.spatial_cell_size <= 0:
        parser.error("spatial-cell-size must be positive")
    data = json.loads(args.input.read_text(encoding="utf-8"))
    result = plan(data, args.min_area, args.max_area,
                  args.core_fraction, args.middle_fraction, args.spatial_cell_size)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(result, ensure_ascii=False, separators=(",", ":")) + "\n",
                           encoding="utf-8")
    print(json.dumps({"output": str(args.output), **result["diagnostics"],
                      "zones": {z: sum(q["zone"] == z for q in result["quarters"])
                                for z in ("outskirts", "inner", "center")}},
                     ensure_ascii=False))


if __name__ == "__main__":
    main()
