# Overlay 0.7.3-dev — автоматическая обработка загруженных чанков

Наложить поверх исходников 0.5.2-prep + overlay 0.6.0-prep + overlay 0.7.0-dev + overlay 0.7.1-dev + overlay 0.7.2-dev.

## Новое
- Автоматический обработчик запускается в конце серверного тика.
- Проверяется активный профиль Lost Cities Overworld через Config.getProfileForDimension(ResourceKey<Level>).
- Только профиль mikhaylovsk_exact включает OSM-рендерер; mikhaylovsk_procedural не изменяется.
- Сканируются только уже загруженные чанки в радиусе двух чанков от игроков; пустые OSM-чанки пропускаются.
- Не чаще одного чанка за 4 тика, очередь дедуплицируется, обработанные чанки сохраняются в SavedData.
- ChunkEvent.Load, worldgen hooks и принудительная загрузка соседей не используются.

## Интеграция
1. Скопировать LoadedChunkWorkQueue.java в src/main/java/ru/citygrid/map/.
2. Скопировать LoadedChunkWorkQueueSelfTest.java в src/test/java/ru/citygrid/map/.
3. Применить CityGridMod.diff и LostCitiesProfileBridge.diff.
4. Применить ChunkExactCityRenderer.diff и CityGridRenderedChunks.diff.
5. Обновить build.gradle и mods.toml по соответствующим diff.

## Ограничения
Это пост-обработка после завершения загрузки чанка, а не часть ChunkGenerator Lost Cities. Чанки вне зоны активности игроков будут обработаны, когда игрок приблизится. Полная ForgeGradle-сборка и игровая проверка обязательны.