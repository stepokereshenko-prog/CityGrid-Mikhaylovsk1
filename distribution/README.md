# CityGrid profile installation

The Forge low-code addon JAR supplies the CityGrid Lost Cities assets. Lost Cities profiles are separate configuration files and are not registered automatically by a low-code mod.

Copy `config/lostcities/profiles/citygrid_mikhaylovsk.json` from this distribution into the Minecraft instance's:

`config/lostcities/profiles/`

Then restart Minecraft and select the **CityGrid Mikhaylovsk** profile in Lost Cities world customization. Keep the ordinary Overworld and the modpack's Terralith/Tectonic terrain setup; do not select Superflat or a Lost Worlds landscape.

This profile changes the Lost Cities world-style selection only. It does not yet load the OSM map into chunk generation or force a city at the real-world Mikhaylovsk coordinates. Those runtime integration steps are still under development.
