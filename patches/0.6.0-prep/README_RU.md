# Overlay 0.6.0-prep

Эта папка содержит новые файлы и ресурсы, добавляемые поверх исходника 0.5.2-prep. Включены профильный IMC-мост, координатное преобразование 1:1, загрузчик OSM с центровкой bounds на спавн и объединённый план дорог/зданий/зелёных зон/воды.

Кроме копирования файлов из `src/`, внесите три точечных изменения:
1. В `CityGridMod.java` импортируйте `ru.citygrid.lostcities.LostCitiesProfileBridge` и вызовите `LostCitiesProfileBridge.registerProfiles();` в конструкторе мода.
2. В `MikhaylovskFeatureIndexLoader` добавьте `loadExactAtSpawn(spawnX, spawnZ)`: умножьте геометрию и bounds на `MikhaylovskMapTransform.SCALE`, прибавьте spawnX/spawnZ и перестройте region index для нового масштаба.
3. В `ChunkRoadSurfacePlan` добавьте overload с параметром `blocksPerMetre`, чтобы OSM-тег width пересчитывался по масштабу мира.

Также обновите `mods.toml`: Lost Cities — обязательная зависимость, TownyAndVillage и SBM — необязательные. Обновите версию в `build.gradle` и `mods.toml` до `0.6.0-prep`.

Полный обновлённый исходный архив приложен отдельно в этом диалоге. Точный режим пока не размещает блоки автоматически.
