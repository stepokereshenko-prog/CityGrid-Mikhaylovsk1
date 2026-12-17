# CityGrid 0.3.8-prep — отчёт о проверках

## Реализовано
- Добавлен `ChunkTerrainBlockPlan`: детерминированные материалы колонок (трава, 2–4 слоя почвы, камень, 1–5 слоёв бедрока).
- Материалы рассчитываются по абсолютным X/Z координатам, включая отрицательные чанки.
- Край DEM теперь обрабатывается продолжением ближайшего краевого значения; колонка сохраняет признак отсутствия исходного покрытия. Резкий переход на Y=64 удалён.
- Сохранена вертикальная калибровка SRTM: 250–545 м отображаются примерно в Y=54–202.

## Проверки
Команда компиляции: `javac --release 17` для planner/terrain и self-tests.

Успешно прошли: PlannerSelfTest, RoadPlannerSelfTest, SbmYardSelfTest, TerrainAdapterSelfTest, SrtmDemSamplerSelfTest, ChunkTerrainHeightsSelfTest, CityTerrainModelSelfTest, ChunkTerrainBlockPlanSelfTest, `tests/test_region_index.py`, `tests/test_dem_metadata.py`.

## Ограничения
Это подготовительное ядро terrain generation, не законченный игровой генератор. План блоков ещё не подключён к `LevelChunk`; Forge `ChunkGenerator`, `BiomeSource`, codec/registry и world preset не реализованы. ForgeGradle-сборка и запуск Minecraft не выполнялись. Команда `/citygrid generate` остаётся старым Superflat blockout и не строит реальный Михайловск.
