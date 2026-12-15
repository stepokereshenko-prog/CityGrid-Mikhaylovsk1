# CityGrid profile installation

The Forge low-code addon JAR supplies the CityGrid Lost Cities assets. Lost Cities profiles are separate configuration files and are not registered automatically by a low-code mod.

Copy either or both profile files from this distribution into the Minecraft instance's:

`config/lostcities/profiles/`

## Two separate generation modes

### 1. CityGrid Mikhaylovsk

Select **CityGrid Mikhaylovsk** in Lost Cities world customization.

This is the OSM-based mode intended to reproduce the real Mikhaylovsk street and quarter layout, including the Harmony microdistrict. Its full OSM export is still being integrated; the current profile is not yet a complete real-world city placement.

### 2. CityGrid Random Houses

Select **CityGrid Random Houses** in Lost Cities world customization.

This mode uses the same CityGrid Mikhaylovsk house asset but places standalone houses independently in randomly selected locations. It does not select a city style, so it is intended to avoid continuous city blocks and a connected street grid. The current placement rule attempts one house per 5x5-chunk area, with a chance of leaving an area empty; terrain slope and biome filters are applied by Lost Cities.

Both profiles target the ordinary Overworld. Keep the modpack's Terralith/Tectonic terrain setup; do not select Superflat or a Lost Worlds landscape.

The two profiles are alternatives for world creation. Choose one when configuring a new world; changing the profile does not convert an already generated world.
