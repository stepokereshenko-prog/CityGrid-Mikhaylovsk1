#!/usr/bin/env python3
"""Convert the project SRTM GeoTIFF to a Java-friendly big-endian int16 grid."""
import json
from pathlib import Path
import numpy as np
import rasterio

ROOT = Path(__file__).resolve().parents[1]
dem = ROOT / "city-data/mikhaylovsk/dem"
tif = dem / "mikhaylovsk-srtm-1arcsec.tif"
binary = dem / "dem-grid.bin"
grid_json = dem / "dem-grid.json"

with rasterio.open(tif) as ds:
    if ds.crs is None or ds.crs.to_epsg() != 4326:
        raise SystemExit("Expected EPSG:4326 GeoTIFF")
    values = ds.read(1)
    if values.dtype.kind != "i" or values.dtype.itemsize != 2:
        raise SystemExit(f"Expected signed int16 SRTM raster, got {values.dtype}")
    if ds.nodata is not None and (values == ds.nodata).any():
        raise SystemExit("NoData cells found; resolve them before Java import")
    values.astype(">i2", copy=False).tofile(binary)
    transform = ds.transform
    grid = {
        "schema": "citygrid.dem-grid.v1",
        "crs": "EPSG:4326",
        "width": ds.width, "height": ds.height,
        "west": transform.c, "north": transform.f,
        "pixel_width": transform.a, "pixel_height": abs(transform.e),
        "nodata": int(ds.nodata) if ds.nodata is not None else -32768,
        "sample_registration": "pixel_center",
        "binary_encoding": "signed_int16_big_endian"
    }
grid_json.write_text(json.dumps(grid, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print(f"DEM binary ready: {binary.stat().st_size} bytes, {grid['width']}x{grid['height']}")
