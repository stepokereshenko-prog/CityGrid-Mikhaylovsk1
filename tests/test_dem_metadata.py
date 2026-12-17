import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
META = ROOT / "city-data/mikhaylovsk/dem/dem-metadata.json"
RASTER = ROOT / "city-data/mikhaylovsk/dem/mikhaylovsk-srtm-1arcsec.tif"

meta = json.loads(META.read_text(encoding="utf-8"))
assert RASTER.exists() and RASTER.stat().st_size > 0
assert meta["crs"] == "EPSG:4326"
assert meta["width_pixels"] == 886
assert meta["height_pixels"] == 486
assert meta["elevation_statistics"]["nodata_pixels"] == 0
assert meta["elevation_statistics"]["min_m"] < meta["elevation_statistics"]["max_m"]
print("DEM metadata test: PASS")
