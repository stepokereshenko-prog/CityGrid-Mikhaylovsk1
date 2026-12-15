# CityGrid Mikhaylovsk — implementation roadmap

## Architecture

CityGrid is being developed as a low-code Forge 1.20.1 addon for The Lost Cities.
The target remains the ordinary Overworld with Terralith and Tectonic; CityGrid
must not replace the terrain generator or create a separate flat world.

## Work streams

1. **Addon compatibility**
   - [x] Forge 1.20.1 / 47.x low-code addon prototype.
   - [x] Declare The Lost Cities dependency and validate starter resources.
   - [ ] Verify runtime compatibility in the user's actual modpack and confirm the profile appears in Lost Cities customization.

2. **City asset library**
   - [x] Starter Mikhaylovsk palette, test building and styles.
   - [x] Add a separate scattered-houses world style using the same house asset, with no city-style selectors.
   - [x] Add weighted stone-brick, red-brick and timber house variants to the random placement pool.
   - [x] Add prototype garage and small-shop structures to the random placement pool.
   - [ ] Expand residential, industrial, public, yard and garage assets.
   - [ ] Create distinct outskirts, ordinary-quarter and square-centre styles.

3. **Mikhaylovsk map conversion**
   - [x] Convert OSM ways for roads, buildings, green areas and water.
   - [x] Project into local Minecraft X/Z at 0.5 blocks per metre and tile at 256 blocks.
   - [x] Assemble tagged multipolygons with outer and inner rings.
   - [x] Validate serialized intermediate JSON and multipolygon geometry.
   - [ ] Rerun conversion on the complete seven-part Mikhaylovsk extract.
   - [ ] Audit feature coverage, missing references and Harmony district boundary.

4. **Quarter planning**
   - [x] Split road centre-lines at at-grade intersections.
   - [x] Extract bounded faces from the planar road graph.
   - [x] Exclude footpaths and tagged grade-separated crossings from block topology.
   - [x] Assign building footprints to quarters and classify centre/inner/outskirts.
   - [x] Produce deterministic generation order from outskirts toward the centre.
   - [x] Export per-building footprint placement records grouped by quarter.
   - [x] Estimate road half-widths and report building-to-road clearance conflicts.
   - [x] Export buffered road-corridor strips for quarter-boundary segments.
   - [x] Detect overlapping building footprints within each quarter.
   - [x] Generate estimated road corridor strips along quarter boundaries.
   - [x] Identify unoccupied quarter-interior patches for yard/garage planning.
   - [ ] Refine open-space patches into exact yard and garage structure footprints.
   - [ ] Audit roundabouts, disconnected networks, road-width buffers and quarter geometry on the real city extract.
   - [ ] Replace tag-only Harmony inference with a verified district boundary polygon.

5. **Terrain adaptation**
   - [ ] Use SRTM as a reference elevation surface.
   - [ ] Sample the actual generated Overworld surface at placement time.
   - [ ] Preserve Terralith/Tectonic terrain and adapt structures to local ground levels.

6. **In-game placement**
   - [x] Confirm Lost Cities predefined-city registry and chunk-level building/street overrides.
   - [x] Add an independent Lost Cities scattered-building profile for standalone random house placement.
   - [x] Add a development-time OSM-to-predefined-city exporter with chunk-collision diagnostics.
   - [ ] Export the full Mikhaylovsk source into a predefined-city asset and audit its chunk map.
   - [ ] Connect the generated asset to the addon package and verify it loads in-game.
   - [ ] Prototype one bounded region before full-city placement.
   - [ ] Add yards/garages through a tested integration path.

## Current scope boundary

The current 0.1.0 JAR is still a compatibility/resource prototype. The OSM
converter, JSON validator, quarter planner and new predefined-city exporter are
development-time Python tools. The exporter produces a chunk-level Lost Cities
asset, but the full seven-part Mikhaylovsk source has not yet been rerun through
it, and its output is not yet included in the addon JAR. Exact OSM footprints,
road geometry and terrain-aware placement are not represented by the current
16x16-chunk predefined overrides. The random-houses profile uses Lost Cities\x27
scattered-building mechanism and currently selects among three prototype
residential variants plus a garage and small shop. More residential, public,
industrial, yard and garage assets can be added to its weighted selection list
as the library grows. Neither mode has yet been
verified in Minecraft.

## CI

GitHub Actions runs converter/geometry tests, validates Lost Cities starter
assets and packages the low-code addon JAR.
