# CityGrid OSM conversion tool

The converter turns OSM XML ways into a deterministic, tiled JSON intermediate
format for the Mikhaylovsk placement pipeline. It is a development-time tool;
it is not loaded by Minecraft and is not included in the low-code addon JAR.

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

Override the origin or scale when converting a different extract:

```bash
python tools/osm_to_citygrid.py input.osm output.json --origin-lon 42.0270 --origin-lat 45.1310 --scale 0.5 --tile-size 256
```

## Current feature support

- Closed OSM ways tagged as buildings -> polygon footprints.
- OSM ways tagged with supported `highway` values -> road centre lines.
- Closed ways tagged as parks/green land/natural areas -> green polygons.
- Closed water/natural-water ways -> water polygons.
- Names containing Гармония or Harmony are marked with district ID `harmony`.

The output is grouped into 256x256-block tiles. Features are assigned to a tile
by their centroid, so long roads and large polygons are not clipped at tile
boundaries. Original OSM IDs and selected semantic tags are retained.

## Known limitations before using the full Mikhaylovsk extract

- Multipolygon assembly is supported for closed outer/inner rings. Complex overlapping or malformed relations are counted in diagnostics and need source review.
- OSM ways with missing node references are skipped or shortened; source coverage
  should be audited before generating the production map.
- This converter does not create Minecraft chunks, choose Y levels, or alter
  Terralith/Tectonic terrain. SRTM alignment and live surface sampling are later
  pipeline stages.
- District tagging currently recognises Harmony by its name fields; a dedicated
  district boundary polygon is still needed for reliable spatial classification.

Unit tests run in the GitHub Actions build workflow.
