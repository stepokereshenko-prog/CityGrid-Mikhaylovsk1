# CityGrid 0.8.5-dev — отчёт проверок

## Исправление
- Исправлен расчёт этажности для объектов `building=yes`, у которых назначение уточняется тегом `shop=*` или `amenity/office`. Коммерческие и общественные здания получают семантический резерв в 2 этажа вместо ошибочного вывода этажности только по площади контура.
- Явные `building:levels` и `levels` по-прежнему имеют приоритет над резервным значением.
- Для жилых/неопределённых объектов сохраняется осторожная оценка этажности по площади; промышленные и вспомогательные объекты не получают случайно завышенную этажность.

## Результаты локальных проверок
- `BuildingArchitecturePlanSelfTest`: PASS после исправления; до исправления воспроизводилась ошибка `commercial default levels`.
- 22 из 23 Java self-test классов скомпилированы с `javac --release 17` и успешно выполнены. Один тест (`ChunkFeatureIndexSelfTest`) требует Gson из Gradle runtime classpath и будет выполнен задачей `gradle selfTest` в CI.
- Python-проверки DEM metadata, spatial region index и runtime OSM resources: PASS.
- Runtime OSM dataset: 27 408 features, 558 regions, 58 multipolygon features.

## Ограничения проверки
- Полная ForgeGradle-сборка не запускалась локально: в рабочей среде отсутствует Gradle и зависимости Minecraft/Forge. Для неё добавлена задача GitHub Actions на ветку `feature/urban-visuals-0.8.5`.
- Проверка загрузки мода в реальном клиенте Minecraft с Lost Cities, Terralith и Tectonic остаётся отдельным игровым smoke-тестом.
