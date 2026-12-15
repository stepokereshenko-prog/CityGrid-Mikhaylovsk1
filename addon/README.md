# CityGrid: Mikhaylovsk Expansion — prototype 0.1.0

This is a Forge low-code mod for Minecraft 1.20.1 that supplies data-driven assets to The Lost Cities.

## Requirements

- Minecraft 1.20.1
- Forge 47.x
- Java 17
- The Lost Cities for Forge 1.20.1 (minimum version declared in `mods.toml`)

## Current prototype scope

- Declares CityGrid as a low-code Forge mod with a required The Lost Cities dependency.
- Includes a starter Mikhaylovsk palette, a simple 16×16 test building, and namespaced city/world styles.
- Does not yet import the OSM city map or SRTM terrain into the live generator.
- Does not yet provide the final Mikhaylovsk profile or exact street/building placement.

The first test is deliberately limited to checking that Forge accepts the addon and that Lost Cities loads its custom registries without datapack/codec errors.

## World style

The custom world style is `citygrid:mikhaylovsk`. Lost Cities profiles are stored in the user's config directory, not registered by low-code mods. A dedicated profile file and installation instructions will be added after the initial loading test.

## Build

The GitHub Actions workflow validates every JSON asset and packages the contents of `addon/` into a JAR.
