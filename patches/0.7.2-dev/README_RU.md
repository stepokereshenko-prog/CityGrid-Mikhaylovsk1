# Overlay 0.7.2-dev — стыковка контуров зданий между чанками

Наложить поверх исходников 0.5.2-prep + overlay 0.6.0-prep + overlay 0.7.0-dev + overlay 0.7.1-dev.

## Новое
- `ChunkBuildingBoundaryPlan.java` вычисляет истинную границу OSM-здания с учётом соседних чанков.
- Если тот же OSM building feature продолжается через границу чанка, стена на линии раздела не строится.
- Соседние планы вычисляются только из локального OSM spatial index; Minecraft-чанки не загружаются.
- Добавлен тест здания, пересекающего X=16.

## Интеграция
1. Скопировать `ChunkBuildingBoundaryPlan.java` в `src/main/java/ru/citygrid/map/`.
2. Скопировать `ChunkBuildingBoundaryPlanSelfTest.java` в `src/test/java/ru/citygrid/map/`.
3. Применить `ChunkExactCityRenderer.diff`.
4. Обновить версию до `0.7.2-dev` в `build.gradle` и `mods.toml`.

## Ограничения
Проверка решает только контурную стыковку стен. Интерьеры, оконные и дверные проёмы, полноценные крыши и автоматический worldgen ещё не реализованы. Полная ForgeGradle-сборка и тестирование в игре обязательны.
