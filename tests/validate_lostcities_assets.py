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

if errors:
    print("\n".join("ERROR: " + e for e in errors))
    raise SystemExit(1)

print("CityGrid asset validation: PASS")
print(f"Palette characters: {len(palette_chars)}")
print(f"Building slices: {len(part['slices'])}, footprint: {part['xsize']}x{part['zsize']}")
print(f"Building parts: {len(building.get('parts', []))}")
print(f"World-style city selectors: {len(worldstyle.get('citystyles', []))}")
