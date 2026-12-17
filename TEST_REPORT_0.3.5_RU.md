# Отчёт проверки CityGrid 0.3.5-prep

Дата подготовки: 2026-12-13

## Изменения
- Добавлен `SrtmDemSampler` — Java-класс для чтения сетки высот без TIFF-декодера.
- Исходный SRTM GeoTIFF сохранён; дополнительно создан `dem-grid.bin` (signed int16, big-endian).
- `dem-grid.json` содержит точную геопривязку пиксельной сетки из GeoTIFF transform.
- Реализовано преобразование локальных Minecraft X/Z в WGS84 и билинейная интерполяция.
- Добавлен мост `asHeightSampler()` к существующему `TerrainAdapter`.
- Добавлен скрипт воспроизводимого преобразования GeoTIFF в бинарную сетку.

## Проверки
- Python: `test_region_index.py` — PASS.
- Python: `test_dem_metadata.py` — PASS.
- Java 21: компиляция `SrtmDemSampler`, `TerrainAdapter`, зависимых моделей и self-test — PASS.
- Java self-test по реальному DEM: центр города 422.88 м; тестовая привязка высоты — Y=87 — PASS.
- OSM importer CLI — запускается; полный повторный импорт большого OSM не выполнялся.

## Ограничения
Это не готовый игровой JAR. ForgeGradle-сборка не выполнялась в этой среде.
SrtmDemSampler пока не подключён к Minecraft ChunkGenerator; вертикальная привязка
400 м -> Y=64 является временной настройкой прототипа. Нужны калибровка высот,
проверка границ карты и последующая интеграция с генерацией чанков.
