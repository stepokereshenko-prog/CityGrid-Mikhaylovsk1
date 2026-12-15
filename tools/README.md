# CityGrid OSM conversion tool

The converter turns OSM XML ways and multipolygon relations into a deterministic,
tiled JSON intermediate format for the Mikhaylovsk placement pipeline. It is a
development-time tool; it is not loaded by Minecraft and is not included in the
low-code addon JAR.

## Run

Requires Python 3.10+ and no third-party packages.

```bash
python tools/osm_to_citygrid.py input.osm build/mikhaylovsk-osm.json
```

Defaults match the current project coordinate system:

- origin: longitude 42.0270, latitude 45.1310
- scale: 0.5 Minecraft blocks per metre
- local X increases east; local Z increases south
- tile size: 256 Minecraft blocks

## Supported geometry

- Closed OSM ways tagged as buildings -> polygon footprints.
- OSM ways tagged with supported `highway` values -> road centre lines.
- Closed ways tagged as parks/green land/natural areas -> green polygons.
- Closed water/natural-water ways -> water polygons.
- Tagged OSM multipolygon relations -> MultiPolygon geometry with outer rings and
  assigned inner rings (holes). Relation member ways are removed from standalone
  output to avoid duplicates.
- Names containing Гармония or Harmony are marked with district ID `harmony`.

Output tiles are assigned by feature centroid. A long road or large polygon stays
intact in one tile rather than being clipped at tile boundaries. Multipolygon
coordinates are nested as polygons -> rings -> points. Original OSM IDs and
selected semantic tags are retained.

The JSON includes post-merge feature counts and multipolygon diagnostics:
relations seen, relations converted, unclosed rings and absorbed member ways.

## Known limitations

- The local projection is intended for a city-sized area; it is not a geodetic
  survey projection.
- Invalid relations, missing node references, and complex overlapping rings need
  source-data review. A failed relation is not silently described as converted.
- Harmony is currently recognised from name fields; a dedicated district boundary
  polygon is still needed for reliable spatial classification.
- This converter does not create Minecraft chunks, choose Y levels, or alter
  Terralith/Tectonic terrain. SRTM alignment and live surface sampling remain
  separate pipeline stages.
- The full seven-part Mikhaylovsk extract has not yet been rerun through this
  corrected version in the current CI environment.

## Validate a generated intermediate file

After conversion, run the structural validator:

```bash
python tools/citygrid_validate.py build/mikhaylovsk-osm.json
```

It checks geometry shape and finite coordinates, closed polygon rings, duplicate
feature IDs, centroid-to-tile assignment, and consistency of feature/tile counts.
The validator is also covered by the GitHub Actions unit-test suite.

Unit tests run in the GitHub Actions build workflow.
