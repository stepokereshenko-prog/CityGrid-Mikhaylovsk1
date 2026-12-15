# CityGrid Mikhaylovsk — implementation roadmap

## Architecture

CityGrid is being developed as a low-code Forge mod that contributes data-driven assets to The Lost Cities. It does not replace the Overworld chunk generator and does not create a separate flat world.

## Work streams

1. **Addon compatibility**
   - Forge 1.20.1 / 47.x / Java 17.
   - The Lost Cities dependency.
   - Valid resource registries and asset references.
2. **City asset library**
   - Palette families for residential, industrial, public and road assets.
   - Building parts and multi-part buildings.
   - Separate styles for outskirts, ordinary quarters and the centre.
3. **Mikhaylovsk map conversion**
   - [x] Add a deterministic Python OSM XML converter for road ways, closed building footprints, green areas and water.
   - [x] Project features into local Minecraft X/Z coordinates at 0.5 blocks per metre and group them into 256-block tiles.
   - [x] Recognise Harmony by name tags and keep it as a separate district label.
   - [x] Add unit tests for projection, classification, tiling and Harmony tagging.
   - [x] Add multipolygon relation assembly with outer boundaries and inner holes; absorb member ways to avoid duplicate features.\n   - [x] Report relation conversion, unclosed-ring and absorbed-member diagnostics.
   - [ ] Run the converter against the full Mikhaylovsk OSM extract and audit Harmony boundaries.
4. **Terrain adaptation**
   - Use SRTM as a reference elevation surface.
   - Sample the actual generated Overworld surface at placement time.
   - Never force the world to a flat plane or replace Terralith/Tectonic terrain.
5. **Placement integration**
   - Determine which Lost Cities APIs and generation hooks can accept map-driven street/building placement.
   - Add a bounded region prototype before attempting full-city placement.

## Important scope boundary

The current 0.1.0 artifact remains a compatibility/resource prototype. The repository now includes a development-time OSM-to-JSON converter, but it has not yet been run against the full Mikhaylovsk extract and its output is not yet consumed by the in-game addon. It is not a terrain adapter or a complete Mikhaylovsk generator.

## Validation

GitHub Actions runs OSM converter unit tests, validates JSON syntax, palette/part dimensions, palette character use, and cross-references between the prototype building, part, city style and world style before packaging the JAR.
