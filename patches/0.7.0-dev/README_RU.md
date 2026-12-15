# Overlay 0.7.0-dev — первый рендерер точного OSM-режима

Этот этап накладывается поверх исходников 0.5.2-prep и overlay 0.6.0-prep.

## Новое

- `ChunkExactCityRenderer.java` — рендерит OSM-план одного уже загруженного чанка.
- Рендерер запускается командой оператора `/citygrid generate` в Overworld.
- OSM-карта масштабируется до 1 блока/м и центрируется относительно `ServerLevel.getSharedSpawnPos()`.
- Дороги, вода и зелёные зоны заменяют только поверхность; здания выводятся как упрощённые оболочки.
- Чанки с перепадом высоты более 8 блоков пропускают здания.
- Не используется `ChunkEvent.Load`; соседние чанки не форсируются.

## Интеграция

1. Скопируйте `ChunkExactCityRenderer.java` в `src/main/java/ru/citygrid/map/`.
2. В `CityGridMod.java` добавьте импорты `ChunkExactCityRenderer` и `ServerLevel`.
3. Добавьте поля кэша точного индекса: `exactFeatureIndex`, `exactSpawnX`, `exactSpawnZ`.
4. Добавьте метод `getExactFeatureIndex(spawnX, spawnZ)`, который синхронно вызывает `MikhaylovskFeatureIndexLoader.loadExactAtSpawn(spawnX, spawnZ)`.
5. Замените заглушку метода `generate`: проверьте Overworld, возьмите координаты текущего чанка и shared spawn, получите exact index и вызовите `ChunkExactCityRenderer.render(level, index, chunkX, chunkZ)`.
6. Обновите версию в `build.gradle` и `mods.toml` до `0.7.0-dev`.

## Ограничения

Это ручной прототип, не автоматический worldgen. Он не создаёт архитектурные интерьеры, окна, двери или уникальные модели. Маркер плоской крыши используется как эвристика повторного запуска; её нужно проверить в игре. Перед релизом обязательны ForgeGradle-сборка и тестирование в мире с Lost Cities, Terralith и Tectonic.
