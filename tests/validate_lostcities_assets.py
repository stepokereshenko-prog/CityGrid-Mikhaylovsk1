import json
from pathlib import Path

ROOT = Path("addon/data/citygrid/lostcities")
errors = []

def load(folder, name):
    path = ROOT / folder / f"{name}.json"
    if not path.exists():
        errors.append(f"Missing asset: {path}")
        return None
    try:
        return json.loads(path.read_text(encoding="utf-8"))
    except Exception as exc:
        errors.append(f"Invalid JSON {path}: {exc}")
        return None

palette = load("palettes", "mikhaylovsk")
part = load("parts", "mikhaylovsk_house_floor")
building = load("buildings", "mikhaylovsk_house")
citystyle = load("citystyles", "mikhaylovsk")
worldstyle = load("worldstyles", "mikhaylovsk")
random_worldstyle = load("worldstyles", "random_houses")
scattered_house = load("scattered", "mikhaylovsk_house_scattered")

# Validate palette characters and block identifiers.
palette_chars = set()
if palette:
    for entry in palette.get("palette", []):
        char = entry.get("char", "")
        if len(char) != 1:
            errors.append(f"Palette character must be exactly one character: {char!r}")
        if char in palette_chars:
            errors.append(f"Duplicate palette character: {char!r}")
        palette_chars.add(char)
        if not entry.get("block") and not entry.get("variant") and not entry.get("blocks"):
            errors.append(f"Palette entry {char!r} has no block/variant/blocks value")

# BuildingPartRE expects slices as layers; each layer is a list of Z rows,
# and every row must contain exactly xsize characters.
if part:
    xsize, zsize = part.get("xsize"), part.get("zsize")
    slices = part.get("slices", [])
    if not isinstance(xsize, int) or not isinstance(zsize, int) or not (1 <= xsize <= 16 and 1 <= zsize <= 16):
        errors.append("Part xsize/zsize must be integers from 1 through 16")
    if not slices:
        errors.append("Part must contain at least one slice")
    for layer_no, layer in enumerate(slices):
        if not isinstance(layer, list) or len(layer) != zsize:
            errors.append(f"Slice {layer_no} must contain exactly {zsize} rows")
            continue
        for row_no, row in enumerate(layer):
            if not isinstance(row, str) or len(row) != xsize:
                errors.append(f"Slice {layer_no}, row {row_no} must be {xsize} characters")
                continue
            unknown = set(row) - palette_chars
            if unknown:
                errors.append(f"Slice {layer_no}, row {row_no} uses undefined palette chars: {sorted(unknown)}")

# Verify the building references a real part and palette character for filler/rubble.
if building:
    for ref in building.get("parts", []):
        refname = ref.get("part", "")
        if ":" in refname:
            namespace, path = refname.split(":", 1)
            ref_path = Path("addon/data") / namespace / "lostcities" / "parts" / f"{path}.json"
        else:
            ref_path = ROOT / "parts" / f"{refname}.json"
        if not ref_path.exists():
            errors.append(f"Building references missing part: {refname}")
    for field in ("filler", "rubble"):
        value = building.get(field)
        if value is not None and (not isinstance(value, str) or len(value) != 1 or value not in palette_chars):
            errors.append(f"Building {field} must reference one defined palette character")

# Validate city-style building selector references.
if citystyle:
    for selector in citystyle.get("selectors", {}).get("buildings", []):
        value = selector.get("value", "")
        if not value:
            errors.append("City-style building selector has an empty value")
            continue
        if ":" in value:
            namespace, path = value.split(":", 1)
            target = Path("addon/data") / namespace / "lostcities" / "buildings" / f"{path}.json"
        else:
            target = ROOT / "buildings" / f"{value}.json"
        if not target.exists():
            errors.append(f"City style references missing building: {value}")

# Validate world style references.
if worldstyle:
    for selector in worldstyle.get("citystyles", []):
        value = selector.get("citystyle", "")
        if not value:
            errors.append("World-style selector has an empty citystyle")
            continue
        if ":" in value:
            namespace, path = value.split(":", 1)
            target = Path("addon/data") / namespace / "lostcities" / "citystyles" / f"{path}.json"
        else:
            target = ROOT / "citystyles" / f"{value}.json"
        # Vanilla Lost Cities styles are valid external references.
        if not target.exists() and not value.startswith("citystyle_"):
            errors.append(f"World style references missing city style: {value}")

# Validate the standalone random-house mode. It deliberately has no city styles,
# so Lost Cities does not form continuous urban districts in this profile.
if random_worldstyle:
    if random_worldstyle.get("citystyles") != []:
        errors.append("Random-houses world style must have an empty citystyles list")
    scattered = random_worldstyle.get("scattered", {})
    if scattered.get("areasize", 0) < 1 or not (0.0 <= scattered.get("chance", -1) <= 1.0):
        errors.append("Random-houses scattered settings have invalid area size/chance")
    for selector in scattered.get("list", []):
        name = selector.get("name", "")
        if not name:
            errors.append("Random-houses world style has an empty scattered asset name")
            continue
        if ":" in name:
            namespace, path = name.split(":", 1)
            target = Path("addon/data") / namespace / "lostcities" / "scattered" / f"{path}.json"
        else:
            target = ROOT / "scattered" / f"{name}.json"
        if not target.exists():
            errors.append(f"World style references missing scattered asset: {name}")

if scattered_house:
    for name in scattered_house.get("buildings", []):
        if ":" in name:
            namespace, path = name.split(":", 1)
            target = Path("addon/data") / namespace / "lostcities" / "buildings" / f"{path}.json"
        else:
            target = ROOT / "buildings" / f"{name}.json"
        if not target.exists():
            errors.append(f"Scattered asset references missing building: {name}")
    if scattered_house.get("terrainheight") not in {"lowest", "average", "highest", "ocean"}:
        errors.append("Scattered house has invalid terrainheight")
    if scattered_house.get("terrainfix") not in {"none", "clear", "repeatslice"}:
        errors.append("Scattered house has invalid terrainfix")


# Validate every CityGrid part, building and scattered asset, not only the
# original prototype. This catches broken references in weighted random pools.
for part_path in sorted((ROOT / "parts").glob("*.json")):
    try:
        asset = json.loads(part_path.read_text(encoding="utf-8"))
    except Exception as exc:
        errors.append(f"Invalid JSON {part_path}: {exc}")
        continue
    xsize, zsize = asset.get("xsize"), asset.get("zsize")
    slices = asset.get("slices", [])
    if not isinstance(xsize, int) or not isinstance(zsize, int) or not (1 <= xsize <= 16 and 1 <= zsize <= 16):
        errors.append(f"Part {part_path.name} xsize/zsize must be 1..16")
        continue
    if not slices:
        errors.append(f"Part {part_path.name} has no slices")
    for layer_no, layer in enumerate(slices):
        if not isinstance(layer, list) or len(layer) != zsize:
            errors.append(f"Part {part_path.name} slice {layer_no} must contain {zsize} rows")
            continue
        for row_no, row in enumerate(layer):
            if not isinstance(row, str) or len(row) != xsize:
                errors.append(f"Part {part_path.name} slice {layer_no} row {row_no} must be {xsize} characters")
                continue
            unknown = set(row) - palette_chars
            if unknown:
                errors.append(f"Part {part_path.name} uses undefined palette chars: {sorted(unknown)}")

for building_path in sorted((ROOT / "buildings").glob("*.json")):
    try:
        asset = json.loads(building_path.read_text(encoding="utf-8"))
    except Exception as exc:
        errors.append(f"Invalid JSON {building_path}: {exc}")
        continue
    for part_ref in asset.get("parts", []):
        name = part_ref.get("part", "")
        if ":" in name:
            namespace, path = name.split(":", 1)
            target = Path("addon/data") / namespace / "lostcities" / "parts" / f"{path}.json"
        else:
            target = ROOT / "parts" / f"{name}.json"
        if not target.exists():
            errors.append(f"Building {building_path.name} references missing part: {name}")
    for field in ("filler", "rubble"):
        value = asset.get(field)
        if value is not None and (not isinstance(value, str) or len(value) != 1 or value not in palette_chars):
            errors.append(f"Building {building_path.name} {field} must reference a palette character")

for scattered_path in sorted((ROOT / "scattered").glob("*.json")):
    try:
        asset = json.loads(scattered_path.read_text(encoding="utf-8"))
    except Exception as exc:
        errors.append(f"Invalid JSON {scattered_path}: {exc}")
        continue
    if not asset.get("buildings") and not asset.get("multibuilding"):
        errors.append(f"Scattered asset {scattered_path.name} needs buildings or multibuilding")
    for name in asset.get("buildings", []):
        if ":" in name:
            namespace, path = name.split(":", 1)
            target = Path("addon/data") / namespace / "lostcities" / "buildings" / f"{path}.json"
        else:
            target = ROOT / "buildings" / f"{name}.json"
        if not target.exists():
            errors.append(f"Scattered asset {scattered_path.name} references missing building: {name}")

if random_worldstyle:
    weights = [entry.get("weight", 0) for entry in random_worldstyle.get("scattered", {}).get("list", [])]
    if not weights or any(not isinstance(weight, int) or weight <= 0 for weight in weights):
        errors.append("Random-houses list must have positive integer weights")
    if len(random_worldstyle.get("scattered", {}).get("list", [])) < 2:
        errors.append("Random-houses profile must offer multiple building types")

if errors:
    print("\n".join("ERROR: " + e for e in errors))
    raise SystemExit(1)

print("CityGrid asset validation: PASS")
print(f"Palette characters: {len(palette_chars)}")
print(f"Building slices: {len(part['slices'])}, footprint: {part['xsize']}x{part['zsize']}")
print(f"Building parts: {len(building.get('parts', []))}")
print(f"World-style city selectors: {len(worldstyle.get('citystyles', []))}")
print(f"Random-house scattered entries: {len(random_worldstyle.get('scattered', {}).get('list', []))}")
print(f"Building assets: {len(list((ROOT / 'buildings').glob('*.json')))}; part assets: {len(list((ROOT / 'parts').glob('*.json')))}")
