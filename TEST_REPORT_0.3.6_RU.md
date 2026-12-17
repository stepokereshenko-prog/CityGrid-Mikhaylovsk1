# Отчёт проверки CityGrid 0.3.6-prep

## Изменения
- SRTM int16 grid и JSON-метаданные добавлены в `src/main/resources/data/citygrid/dem/`; мод больше не требует отдельного DEM-файла для чтения высот.
- `SrtmDemSampler` получил загрузку из JAR resources, проверку геометрии сетки, проверку охвата и безопасную интерполяцию с пропуском NoData-соседей.
- На внешней половине пикселя разрешена выборка с прижатием к ближайшему граничному пикселю, чтобы не создавать искусственную узкую полосу пропусков на краю растра.
- Добавлен `MikhaylovskDem` — единая фабрика с координатным центром локальной проекции и временными параметрами вертикальной привязки.
- Добавлен `ChunkTerrainHeights`: детерминированная неизменяемая сетка 16×16 высот для отдельного чанка.
- Обновлены версия сборки и `mods.toml` до 0.3.6-prep.

## Проверки
Все независимые Java self-tests скомпилированы `javac` и выполнены:
- PlannerSelfTest — PASS (96 lots; 1625 structure templates; 78 matched lots).
- RoadPlannerSelfTest — PASS (20 road corridors).
- SbmYardSelfTest — PASS.
- TerrainAdapterSelfTest — PASS.
- SrtmDemSamplerSelfTest — PASS (центр 422.88 м; временная высота Y=87; проверки границ).
- ChunkTerrainHeightsSelfTest — PASS.

Python:
- `tests/test_region_index.py` — PASS.
- `tests/test_dem_metadata.py` — PASS.

## Не выполнено / ограничения
- Полная ForgeGradle-сборка не запускалась в этой среде.
- `ChunkTerrainHeights` — подготовительный адаптер, не зарегистрированный Minecraft ChunkGenerator.
- `CityGridMod` пока сохраняет старую команду тестового blockout; она не строит реальный город по OSM/DEM.
- Вертикальная привязка (400 м → Y=64, scale 1) временная; требуется выбрать итоговый диапазон Y и проверить его в тестовом мире.
- Граница города ещё требует подтверждённого контура; «Гармония» включена в целевую область проекта.
