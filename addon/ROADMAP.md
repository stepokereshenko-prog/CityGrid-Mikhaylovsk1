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
   - Convert OSM roads, building footprints and green areas into a projected local coordinate grid.
   - Keep the chosen scale at approximately 0.5 Minecraft blocks per metre.
   - Preserve Harmony as a named district in the source dataset.
4. **Terrain adaptation**
   - Use SRTM as a reference elevation surface.
   - Sample the actual generated Overworld surface at placement time.
   - Never force the world to a flat plane or replace Terralith/Tectonic terrain.
5. **Placement integration**
   - Determine which Lost Cities APIs and generation hooks can accept map-driven street/building placement.
   - Add a bounded region prototype before attempting full-city placement.

## Important scope boundary

The current 0.1.0 artifact is a compatibility and resource-format prototype. It is not yet a full real-map importer, a terrain adapter, or a complete Mikhaylovsk generator. The OSM/SRTM pipeline and deterministic placement integration remain separate implementation tasks.

## Validation

GitHub Actions validates JSON syntax, palette/part dimensions, palette character use, and cross-references between the prototype building, part, city style and world style before packaging the JAR.
