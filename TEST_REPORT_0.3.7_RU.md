# Отчёт проверки CityGrid 0.3.7-prep

## Изменения
- Откалибрована вертикальная привязка DEM: 397,69 м → Y=128; 0,5 блока на метр. Полный диапазон SRTM 250–545 м преобразуется примерно в Y=54–202 и не выходит за стандартные пределы мира 1.20.1.
- Добавлен `SrtmDemSampler.coversWorldPosition`, проверяющий покрытие растра непосредственно в координатах Minecraft.
- Добавлен `CityTerrainModel` — единый фасад для будущего Forge-адаптера генерации ландшафта.
- `ChunkTerrainHeights` теперь поддерживает частично выходящие за DEM чанки: колонки без исходных данных получают явную резервную высоту Y=64 и помечаются как не покрытые DEM. Экстраполяция высот за пределами растра не выполняется.
- Проверено покрытие DEM по четырём углам прямоугольной области регионального индекса OSM: все четыре угла внутри растра.
- Обновлены конфигурация, версия мода и документация до `0.3.7-prep`.

## Проверки
Независимые Java-классы скомпилированы `javac --release 17`; выполнены тесты:
- PlannerSelfTest — PASS (96 lots; 1625 structure templates; 78 matched lots).
- RoadPlannerSelfTest — PASS (20 road corridors).
- SbmYardSelfTest — PASS.
- TerrainAdapterSelfTest — PASS.
- SrtmDemSamplerSelfTest — PASS (центр 422,88 м; worldY=141; bounds checks).
- ChunkTerrainHeightsSelfTest — PASS.
- CityTerrainModelSelfTest — PASS (OSM extent covered; Y=54..202; chunk coordinates and outside-DEM fallback).
- `tests/test_region_index.py` — PASS.
- `tests/test_dem_metadata.py` — PASS.

## Не выполнено / ограничения
- Полная ForgeGradle-сборка не запускалась: в рабочем окружении нет Gradle/Gradle Wrapper. Наличие готового JAR не заявляется.
- `CityTerrainModel` пока не подключён к `net.minecraft.world.level.chunk.ChunkGenerator`.
- Автоматический перенос OSM-дорог, зданий, зелёных зон и дворов в чанки ещё не реализован.
- Вне DEM сейчас предусмотрена только временная плоская резервная высота Y=64; это не финальная обработка границы карты.
- Граница города ещё требует подтверждённого контура; микрорайон «Гармония» включён в целевую область по подтверждению пользователя.
- `/citygrid generate` остаётся старым Superflat blockout и не является генератором Михайловска.
