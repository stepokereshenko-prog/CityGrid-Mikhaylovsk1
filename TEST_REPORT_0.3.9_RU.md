# Отчёт проверки CityGrid 0.3.9-prep

## Изменения
- Зафиксирована целевая среда: обычный Overworld Minecraft 1.20.1 с Terralith и Tectonic.
- Старый разрушительный тестовый blockout `/citygrid generate` отключён, чтобы его нельзя было случайно запустить в обычном мире.
- Добавлен `NaturalTerrainFit`: медианная высота footprint по фактической поверхности уже сгенерированного мира, а также min/max/relief для диагностики неровного участка.
- Документация больше не предлагает создавать Superflat-мир как целевую среду.

## Проверки
- `NaturalTerrainFitSelfTest`: медианная привязка, одиночный экстремальный перепад, отрицательные координаты.
- Остальные чистые Java self-tests планировщика и DEM должны выполняться отдельно общей командой из README/предыдущего отчёта.

## Ограничения
- Это подготовительный этап, не готовый игровой worldgen.
- `NaturalTerrainFit` пока не подключён к `WorldGenLevel` и не читает `Heightmap.Types.WORLD_SURFACE_WG` из Minecraft.
- Forge `ChunkGenerator`, registry/codec, biome source, world preset и автоматическое размещение OSM-дорог/зданий не реализованы.
- Terralith и Tectonic пока не проверены запуском клиента/сервера с CityGrid.
- ForgeGradle build/JAR не выполнены в данной среде: Gradle отсутствует.
