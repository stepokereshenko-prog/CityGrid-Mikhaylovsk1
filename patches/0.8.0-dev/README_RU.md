# Overlay 0.8.0-dev — архитектура зданий и OSM multipolygon

Базовая версия: исходники 0.7.3-dev. Полный проект 0.8.0-dev передан отдельным ZIP-архивом в чате.

## Изменения
- BuildingArchitecturePlan: классификация фасадов, этажность, материалы, крыши, окна и стабильная точка входа.
- ChunkFeatureIndex: хранение нескольких внешних и внутренних колец.
- MikhaylovskFeatureIndexLoader: чтение обычного geometry и relation polygons с ролями outer/inner.
- ChunkFeatureGeometry: раздельное клипование внешних/внутренних колец.
- ChunkBuildingFootprintPlan: внутренние дворы не заполняются зданием.
- ChunkExactCityPlan: отверстия сохраняются в водных и зелёных полигонах.
- ChunkBuildingBoundaryPlan: выдаёт маску сторон фасада.
- ChunkExactCityRenderer: применяет материалы фасадов, окна, дверь и ступенчатую крышу.

## Проверки
- 23 Java self-test и 3 Python-проверки OSM/DEM прошли.
- Minecraft-зависимые классы проверены синтаксически на API-заглушках.
- Полная ForgeGradle-сборка и игровая проверка не выполнены.

См. TEST_REPORT_0.8.0_RU.md и README_RU.md в архиве исходников.
