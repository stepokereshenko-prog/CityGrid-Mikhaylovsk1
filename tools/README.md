# CityGrid development tools

These Python tools prepare map geometry for the Mikhaylovsk CityGrid pipeline.
They use only the Python standard library and are not loaded by Minecraft or
included in the low-code addon JAR.

## Coordinate system

- Origin: longitude 42.0270, latitude 45.1310
- Scale: 0.5 Minecraft blocks per metre
- Local X increases east; local Z increases south
- Intermediate map tile size: 256 Minecraft blocks

## 1. Convert OSM XML

```bash
python tools/osm_to_citygrid.py input.osm build/mikhaylovsk-osm.json
```

The converter retains roads, closed building footprints, green areas and water.
It assembles tagged multipolygon relations with outer rings and inner holes,
absorbs relation member ways to avoid duplicates, and records diagnostics.
Features are stored intact in centroid-assigned tiles. Harmony is currently
recognised from name/address fields only; it is not yet a surveyed district
boundary.

## 2. Validate the intermediate map

```bash
python tools/citygrid_validate.py build/mikhaylovsk-osm.json
```

The validator checks geometry shape, finite coordinates, closed rings, duplicate
feature IDs, centroid-to-tile assignment, and feature/tile counts.

## 3. Derive road-bounded quarters

```bash
python tools/citygrid_quarters.py build/mikhaylovsk-osm.json build/mikhaylovsk-quarters.json
```

The quarter planner:
- splits road centre-line segments at at-grade intersections;
- ignores footpaths and grade-separated bridge/tunnel/layer crossings;
- walks the resulting planar graph to extract bounded road faces;
- filters faces by configurable area limits;
- assigns building footprints to containing quarter polygons using a configurable spatial bucket index, avoiding a full buildings × quarters scan;
- emits per-building placement records with original Polygon/MultiPolygon rings (including holes), bounds, centroid, footprint area, district, building type, and known level count;
- estimates road half-widths by OSM highway class, exports square-capped corridor strips along quarter boundaries, checks each footprint's clearance from nearby road centre-lines, and reports conflicts without moving source geometry;
- detects overlapping building footprints within each quarter, respecting inner holes in multipolygons;
- samples the remaining quarter interior and exports connected open-space patches as compressed grid runs for yard planning; fits a deterministic shortlist of rectangular garage-pad candidates wholly inside those patches, recording dimensions, nearest road and cardinal road alignment;
- labels centre, inner and outskirts zones using the configured projection
  origin as the city-centre reference, with a square central zone;
- sorts generation order from the outermost quarters toward the centre.

Useful options include `--min-area`, `--max-area`, `--core-fraction`, and
`--middle-fraction`. Areas are measured in Minecraft block squared.

## Limitations and next work

- The road-face algorithm is a geometric first pass. Missing road links,
  disconnected streets, complex roundabouts, overlapping/collinear segments and
  bridges not tagged in OSM can leave gaps or create imperfect quarter outlines.
- Road corridor strips are independent buffered segments; they can overlap at
  junctions and are not yet unioned into a single watertight road surface. Road
  widths are conservative class-based estimates in Minecraft blocks, not surveyed
  widths. Clearance reports are diagnostics only: source buildings are not shifted,
  clipped, or automatically repaired. A fixed search radius can leave distant roads
  unreported for isolated buildings.
- Open-space patches are coarse 4-block grid candidates, not final structure footprints.
  They exclude known building footprints, a small building clearance and estimated
  road corridors, but do not yet account for trees, terrain slope, utilities,
  property boundaries or exact garage dimensions.
- Building assignment is centroid-based; unusual concave footprints can be
  misassigned if their centroid falls outside the footprint. Placement records
  preserve source footprints but do not yet rotate, resize, or place structures.
- Harmony labels are tag-derived, not boundary-polygon-derived.
- The full seven-part Mikhaylovsk extract still needs a fresh conversion and
  geometry audit. No full-city quarter count is claimed until that run succeeds.
- This stage does not generate Minecraft chunks, choose Y levels, or alter the
  Terralith/Tectonic Overworld. Runtime terrain sampling and Lost Cities placement
  integration remain separate stages.


## 5. Export a Lost Cities predefined-city asset

```bash
python tools/osm_to_lostcities_predefined.py \
  build/mikhaylovsk-osm.json \
  addon/data/citygrid/lostcities/predefinedcities/mikhaylovsk.json
```

The exporter accepts both the current `citygrid-osm-v2` intermediate and the
preserved `citygrid.city.v1` map bundled with earlier CityGrid source archives.
It targets the actual Lost Cities `predefinedcities` data-pack registry and
places the city centre at chunk (0, 0) by default, matching the OSM projection
origin; `--center-chunk-x` and `--center-chunk-z` can shift
that anchor. The Lost Cities city radius defaults to 128 blocks and can be supplied with
`--radius`. This radius controls the circular urban-influence area around the
city centre; it is deliberately not derived from the full OSM map bounds. Every
exported building and street chunk is forced urban independently, including
chunks outside that small central influence radius. Keeping the radius local
prevents Lost Cities from randomly filling parks and unplanned gaps across the
whole Mikhaylovsk map. The exporter reports the source extent separately.

Important limitation: Lost Cities predefined streets and buildings are
16x16-chunk occupancy overrides, not arbitrary OSM geometry. Road corridors
are rasterized to whole street chunks; each chunk can contain only one selected
single-chunk building. When several OSM buildings fall in one chunk, the largest
footprint is selected deterministically and the collision is reported. The
export does not yet reproduce exact building footprints, road widths, terrain
elevations, yards or garages. It is an intermediate runtime bridge, not a
finished map-faithful city.

## Tests

```bash
python -m unittest discover -s tests -p 'test_*.py' -v
```

GitHub Actions runs the unit tests and packages the compatibility/resource
prototype JAR. That JAR is not yet a complete Mikhaylovsk generator.


## 4. Lost Cities profile

The low-code addon JAR provides data assets but cannot register a Lost Cities profile.
A separate template is kept at
`distribution/config/lostcities/profiles/citygrid_mikhaylovsk.json`.
Copy it into the Minecraft instance's `config/lostcities/profiles/` folder,
restart the game, and select the CityGrid Mikhaylovsk profile in Lost Cities
world customization. The CI publishes this profile bundle separately from the
addon JAR. This selects the custom world style; it does not yet activate the
OSM-driven city placement runtime.


## Merge multiple OSM extracts

When the city is split across several OSM XML files, merge them before conversion:

```bash
python tools/merge_osm_extracts.py build/mikhaylovsk-merged.osm part-1.osm part-2.osm part-3.osm
python tools/osm_to_citygrid.py build/mikhaylovsk-merged.osm build/mikhaylovsk-osm.json
```

The merger keeps nodes, ways and relations, emits them in reference-safe order,
unions the input bounds, removes byte-identical duplicate elements, and stops
if the same OSM element ID has conflicting content. Its report includes missing
way-to-node references and incomplete multipolygon relations. Missing members
of non-multipolygon route relations are not treated as geometry errors because
those relations are not used by the CityGrid map converter.


## Audit OSM extract coverage before merging

```bash
python tools/osm_coverage_audit.py part-1.osm part-2.osm part-3.osm --output build/osm-coverage-audit.json
```

This reports each extract's bounds and feature tags, pairwise bounding-box gaps,
cross-extract node/way reference integrity, incomplete multipolygon relations,
and features whose name/address tags mention Harmony. The bounding-box gap is
only a coarse coverage diagnostic: it is not proof that every location inside
the union rectangle has OSM data. A district without explicit Harmony tags may
still be identifiable from the remaining extracts or by a separate boundary
polygon.
