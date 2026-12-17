package ru.citygrid;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import ru.citygrid.lostcities.LostCitiesProfileBridge;
import ru.citygrid.map.ChunkFeatureIndex;
import ru.citygrid.map.ChunkFeatureGeometry;
import ru.citygrid.map.MikhaylovskFeatureIndexLoader;
import ru.citygrid.map.ChunkExactCityRenderer;
import ru.citygrid.map.CityGridRenderedChunks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.event.TickEvent;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;
import ru.citygrid.map.LoadedChunkWorkQueue;
import ru.citygrid.terrain.CityTerrainModel;
import ru.citygrid.terrain.NaturalTerrainFit;

import java.io.IOException;

@Mod(CityGridMod.MOD_ID)
public final class CityGridMod {
    public static final String MOD_ID = "citygrid";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int AUTO_SCAN_RADIUS = 2;
    private static final int MAX_AUTO_QUEUE_SIZE = 2048;
    private static final int AUTO_PROCESS_INTERVAL_TICKS = 4;
    private final LoadedChunkWorkQueue autoQueue = new LoadedChunkWorkQueue();
    private MinecraftServer autoQueueServer;
    private boolean autoProfileChecked;
    private boolean autoProfileEnabled;
    private boolean autoGenerationDisabled;
    private int autoTickCounter;
    private static volatile CityTerrainModel terrainModel;
    private static volatile ChunkFeatureIndex featureIndex;
    private static volatile ChunkFeatureIndex exactFeatureIndex;
    private static volatile int exactSpawnX = Integer.MIN_VALUE;
    private static volatile int exactSpawnZ = Integer.MIN_VALUE;

    public CityGridMod() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        modBus.addListener(this::commonSetup);
        LostCitiesProfileBridge.registerProfiles();
        MinecraftForge.EVENT_BUS.register(this);
    }

    private void commonSetup(final FMLCommonSetupEvent event) {
        // The city is packaged as mod data (functions and structure references).
        // This keeps the original structure assets in their owning mods.
    }

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
        dispatcher.register(Commands.literal("citygrid")
            .requires(source -> source.hasPermission(2))
            .then(Commands.literal("generate")
                .executes(context -> generate(context.getSource())))
            .then(Commands.literal("terrain")
                .executes(context -> inspectTerrain(context.getSource())))
            .then(Commands.literal("map")
                .executes(context -> inspectMap(context.getSource())))
            .then(Commands.literal("geometry")
                .executes(context -> inspectGeometry(context.getSource())))
            .then(Commands.literal("roads")
                .executes(context -> inspectRoadPlan(context.getSource())))
            .then(Commands.literal("yards")
                .executes(context -> inspectYardPlan(context.getSource())))
            .then(Commands.literal("help")
                .executes(context -> {
                    context.getSource().sendSuccess(() -> Component.literal(
                        "CityGrid 0.8.1-dev: with Lost Cities profile mikhaylovsk_exact, nearby already-loaded chunks are rendered automatically; /citygrid generate remains available for manual rendering. /citygrid terrain, map, geometry, roads and yards are read-only diagnostics. Terralith and Tectonic remain responsible for natural terrain."), false);
                    return 1;
                })));
    }

    /**
     * Render completed, already-loaded chunks after the server tick. This deliberately
     * avoids ChunkEvent.Load/worldgen hooks: the terrain generator and feature pipeline
     * have finished before CityGrid writes its surface overlay.
     */
    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;

        MinecraftServer server = event.getServer();
        if (autoQueueServer != server) {
            autoQueue.clear();
            autoQueueServer = server;
            autoProfileChecked = false;
            autoProfileEnabled = false;
            autoGenerationDisabled = false;
            autoTickCounter = 0;
        }
        if (autoGenerationDisabled) return;

        if (!autoProfileChecked) {
            autoProfileChecked = true;
            try {
                autoProfileEnabled = LostCitiesProfileBridge.isProfileActive("mikhaylovsk_exact");
                if (!autoProfileEnabled) {
                    LOGGER.info("CityGrid automatic OSM rendering is inactive: Lost Cities Overworld profile is not mikhaylovsk_exact.");
                }
            } catch (RuntimeException exception) {
                autoGenerationDisabled = true;
                LOGGER.error("CityGrid could not read the active Lost Cities profile; automatic rendering is disabled for this server session.", exception);
                return;
            }
        }
        if (!autoProfileEnabled) return;

        ServerLevel level = server.overworld();
        BlockPos spawn = level.getSharedSpawnPos();
        final ChunkFeatureIndex index;
        final CityGridRenderedChunks rendered;
        try {
            index = getExactFeatureIndex(spawn.getX(), spawn.getZ());
            rendered = CityGridRenderedChunks.get(level);
        } catch (IOException | RuntimeException exception) {
            autoGenerationDisabled = true;
            LOGGER.error("CityGrid could not initialise the exact OSM index; automatic rendering is disabled for this server session.", exception);
            return;
        }

        // Only enqueue chunks already loaded around active Overworld players. The
        // renderer never requests neighbouring Minecraft chunks; its neighbour checks
        // are performed against the immutable OSM index only.
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.level() != level) continue;
            ChunkPos center = player.chunkPosition();
            for (int dz = -AUTO_SCAN_RADIUS; dz <= AUTO_SCAN_RADIUS; dz++) {
                for (int dx = -AUTO_SCAN_RADIUS; dx <= AUTO_SCAN_RADIUS; dx++) {
                    int chunkX = center.x + dx;
                    int chunkZ = center.z + dz;
                    if (autoQueue.size() >= MAX_AUTO_QUEUE_SIZE) break;
                    if (!level.getChunkSource().hasChunk(chunkX, chunkZ)) continue;
                    if (rendered.isRendered(chunkX, chunkZ)) continue;
                    if (index.queryChunk(chunkX, chunkZ).isEmpty()) continue;
                    autoQueue.offer(chunkX, chunkZ);
                }
            }
        }

        // Spread block placement over ticks to avoid a large one-tick spike.
        if (++autoTickCounter % AUTO_PROCESS_INTERVAL_TICKS != 0) return;
        LoadedChunkWorkQueue.Chunk work = autoQueue.poll();
        if (work == null) return;
        if (rendered.isRendered(work.x(), work.z())
                || !level.getChunkSource().hasChunk(work.x(), work.z())) return;
        try {
            ChunkExactCityRenderer.render(level, index, work.x(), work.z());
            rendered.markRendered(work.x(), work.z());
        } catch (RuntimeException exception) {
            LOGGER.error("CityGrid failed to render OSM chunk {},{}; it will be retried while nearby players remain.",
                work.x(), work.z(), exception);
        }
    }

    private int inspectTerrain(CommandSourceStack source) {
        if (source.getLevel().dimension() != Level.OVERWORLD) {
            source.sendFailure(Component.literal("CityGrid terrain probe работает только в обычном измерении Overworld."));
            return 0;
        }
        BlockPos playerPos = BlockPos.containing(source.getPosition());
        int chunkX = playerPos.getX() >> 4;
        int chunkZ = playerPos.getZ() >> 4;
        int chunkMinX = chunkX << 4;
        int chunkMinZ = chunkZ << 4;

        // The player already occupies this chunk, so all samples remain inside
        // an already-loaded chunk and do not force-load neighboring terrain.
        NaturalTerrainFit fit = NaturalTerrainFit.sampleFootprint(
            (x, z) -> source.getLevel().getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1,
            chunkMinX, chunkMinZ, 16, 16, 4);
        int naturalAtPlayer = source.getLevel().getHeight(
            Heightmap.Types.OCEAN_FLOOR_WG, playerPos.getX(), playerPos.getZ()) - 1;

        String demLine;
        try {
            CityTerrainModel model = getTerrainModel();
            if (model.hasSourceElevation(playerPos.getX(), playerPos.getZ())) {
                int expected = model.surfaceY(playerPos.getX(), playerPos.getZ());
                demLine = "SRTM estimate=" + expected + ", natural-SRTM delta="
                    + (naturalAtPlayer - expected) + " blocks";
            } else {
                demLine = "SRTM coverage=outside raster at this position";
            }
        } catch (IOException | RuntimeException exception) {
            demLine = "SRTM unavailable: " + exception.getMessage();
        }

        String biome = source.getLevel().getBiome(playerPos).unwrapKey()
            .map(key -> key.location().toString()).orElse("unknown");
        final String demLineForMessage = demLine;
        source.sendSuccess(() -> Component.literal(
            "CityGrid terrain probe | biome=" + biome
                + " | natural ground Y=" + naturalAtPlayer
                + " | chunk median=" + fit.anchorY()
                + " | chunk range=" + fit.minY() + ".." + fit.maxY()
                + " (relief " + fit.relief() + " blocks)"
                + " | " + demLineForMessage
                + " | read-only: no blocks changed."), false);
        return 1;
    }

    private int inspectMap(CommandSourceStack source) {
        if (source.getLevel().dimension() != Level.OVERWORLD) {
            source.sendFailure(Component.literal("CityGrid map probe работает только в обычном измерении Overworld."));
            return 0;
        }
        BlockPos pos = BlockPos.containing(source.getPosition());
        try {
            ChunkFeatureIndex index = getFeatureIndex();
            var features = index.queryChunk(pos.getX() >> 4, pos.getZ() >> 4);
            long buildings = features.stream().filter(feature -> feature.kind().equals("building")).count();
            long roads = features.stream().filter(feature -> feature.kind().equals("road")).count();
            long green = features.stream().filter(feature -> feature.kind().equals("green_area")).count();
            long water = features.stream().filter(feature -> feature.kind().equals("water")).count();
            source.sendSuccess(() -> Component.literal(
                "CityGrid OSM index | total=" + index.featureCount()
                    + " | regions=" + index.regionCount()
                    + " | current chunk features=" + features.size()
                    + " (buildings=" + buildings + ", roads=" + roads
                    + ", green=" + green + ", water=" + water + ")"
                    + " | chunk=" + (pos.getX() >> 4) + "," + (pos.getZ() >> 4)
                    + " | read-only: no blocks changed."), false);
            return 1;
        } catch (IOException | RuntimeException exception) {
            source.sendFailure(Component.literal("CityGrid OSM index unavailable: " + exception.getMessage()));
            return 0;
        }
    }

    private int inspectGeometry(CommandSourceStack source) {
        if (source.getLevel().dimension() != Level.OVERWORLD) {
            source.sendFailure(Component.literal("CityGrid geometry работает только в обычном измерении Overworld."));
            return 0;
        }
        BlockPos pos = BlockPos.containing(source.getPosition());
        try {
            var clipped = ChunkFeatureGeometry.queryChunk(getFeatureIndex(), pos.getX() >> 4, pos.getZ() >> 4);
            long roads = clipped.stream().filter(item -> item.source().kind().equals("road")).count();
            long buildings = clipped.stream().filter(item -> item.source().kind().equals("building")
                && item.paths().stream().anyMatch(ChunkFeatureGeometry.Path::closed)).count();
            long green = clipped.stream().filter(item -> item.source().kind().equals("green_area")).count();
            long vertices = clipped.stream().flatMap(item -> item.paths().stream())
                .mapToLong(path -> path.points().size()).sum();
            source.sendSuccess(() -> Component.literal(
                "CityGrid geometry | chunk=" + (pos.getX() >> 4) + "," + (pos.getZ() >> 4)
                    + " | clipped features=" + clipped.size() + " (roads=" + roads
                    + ", closed building footprints=" + buildings + ", green=" + green
                    + ") | vertices=" + vertices + " | read-only: no blocks changed."), false);
            return 1;
        } catch (IOException | RuntimeException exception) {
            source.sendFailure(Component.literal("CityGrid geometry unavailable: " + exception.getMessage()));
            return 0;
        }
    }

    private int inspectRoadPlan(CommandSourceStack source) {
        if (source.getLevel().dimension() != Level.OVERWORLD) {
            source.sendFailure(Component.literal("CityGrid roads работает только в обычном измерении Overworld."));
            return 0;
        }
        BlockPos pos = BlockPos.containing(source.getPosition());
        try {
            var plan = ru.citygrid.map.ChunkRoadSurfacePlan.build(
                getFeatureIndex(), pos.getX() >> 4, pos.getZ() >> 4);
            StringBuilder counts = new StringBuilder();
            for (var roadClass : ru.citygrid.map.ChunkRoadSurfacePlan.RoadClass.values()) {
                int count = plan.count(roadClass);
                if (count > 0) {
                    if (!counts.isEmpty()) counts.append(", ");
                    counts.append(roadClass.name().toLowerCase()).append('=').append(count);
                }
            }
            source.sendSuccess(() -> Component.literal(
                "CityGrid road surface plan | chunk=" + (pos.getX() >> 4) + "," + (pos.getZ() >> 4)
                    + " | covered cells=" + plan.coveredCells() + "/256"
                    + " | junction cells=" + plan.junctionCells()
                    + " | " + (counts.isEmpty() ? "no roads in this chunk" : counts)
                    + " | read-only preview: no blocks changed."), false);
            return 1;
        } catch (IOException | RuntimeException exception) {
            source.sendFailure(Component.literal("CityGrid road plan unavailable: " + exception.getMessage()));
            return 0;
        }
    }

    private int inspectYardPlan(CommandSourceStack source) {
        if (source.getLevel().dimension() != Level.OVERWORLD) {
            source.sendFailure(Component.literal("CityGrid yards работает только в обычном измерении Overworld."));
            return 0;
        }
        BlockPos pos = BlockPos.containing(source.getPosition());
        int chunkX = pos.getX() >> 4, chunkZ = pos.getZ() >> 4;
        try {
            var index = getFeatureIndex();
            // A 5x5 source window lets each of the 3x3 yard plans use its own complete 3x3 proximity window.
            var buildingPlans = new java.util.HashMap<Long, ru.citygrid.map.ChunkBuildingFootprintPlan>();
            var roadPlans = new java.util.HashMap<Long, ru.citygrid.map.ChunkRoadSurfacePlan>();
            for (int dz = -2; dz <= 2; dz++) for (int dx = -2; dx <= 2; dx++) {
                int nx = chunkX + dx, nz = chunkZ + dz;
                long key = ru.citygrid.map.ChunkYardCandidatePlan.chunkKey(nx, nz);
                buildingPlans.put(key, ru.citygrid.map.ChunkBuildingFootprintPlan.build(index, nx, nz));
                roadPlans.put(key, ru.citygrid.map.ChunkRoadSurfacePlan.build(index, nx, nz));
            }
            var yardPlans = new java.util.HashMap<Long, ru.citygrid.map.ChunkYardCandidatePlan>();
            for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
                int nx = chunkX + dx, nz = chunkZ + dz;
                var localBuildings = new java.util.HashMap<Long, ru.citygrid.map.ChunkBuildingFootprintPlan>();
                var localRoads = new java.util.HashMap<Long, ru.citygrid.map.ChunkRoadSurfacePlan>();
                for (int ndz = -1; ndz <= 1; ndz++) for (int ndx = -1; ndx <= 1; ndx++) {
                    long neighborKey = ru.citygrid.map.ChunkYardCandidatePlan.chunkKey(nx + ndx, nz + ndz);
                    localBuildings.put(neighborKey, buildingPlans.get(neighborKey));
                    localRoads.put(neighborKey, roadPlans.get(neighborKey));
                }
                long key = ru.citygrid.map.ChunkYardCandidatePlan.chunkKey(nx, nz);
                yardPlans.put(key, ru.citygrid.map.ChunkYardCandidatePlan.build(
                    buildingPlans.get(key), roadPlans.get(key), localBuildings, localRoads));
            }
            long centerKey = ru.citygrid.map.ChunkYardCandidatePlan.chunkKey(chunkX, chunkZ);
            var yards = yardPlans.get(centerKey);
            var regions = ru.citygrid.map.ChunkYardRegionPlan.build(chunkX, chunkZ, yardPlans);
            var access = ru.citygrid.map.ChunkYardAccessPlan.build(regions, roadPlans);
            source.sendSuccess(() -> Component.literal(
                "CityGrid yard-space preview | chunk=" + chunkX + "," + chunkZ
                    + " | building cells=" + yards.count(ru.citygrid.map.ChunkYardCandidatePlan.CellKind.BUILDING)
                    + " | road cells=" + yards.count(ru.citygrid.map.ChunkYardCandidatePlan.CellKind.ROAD)
                    + " | frontage cells=" + yards.frontageCells()
                    + " | yard candidate cells=" + yards.yardCandidateCells()
                    + " | connected regions touching center=" + regions.regionsTouchingCenter().size()
                    + " | courtyard candidates=" + regions.count(ru.citygrid.map.ChunkYardRegionPlan.RegionKind.COURTYARD_CANDIDATE)
                    + " | garage-zone candidates=" + regions.count(ru.citygrid.map.ChunkYardRegionPlan.RegionKind.GARAGE_ZONE_CANDIDATE)
                    + " | regions with mapped-road access=" + access.regionsWithAccess()
                    + " | candidate access points=" + access.accesses().size()
                    + " | source window=5x5; grouped yard window=3x3"
                    + " | heuristic only: not cadastral parcels; no blocks changed."), false);
            return 1;
        } catch (IOException | RuntimeException exception) {
            source.sendFailure(Component.literal("CityGrid yard-space plan unavailable: " + exception.getMessage()));
            return 0;
        }
    }

    private static ChunkFeatureIndex getFeatureIndex() throws IOException {
        ChunkFeatureIndex current = featureIndex;
        if (current != null) return current;
        synchronized (CityGridMod.class) {
            if (featureIndex == null) featureIndex = MikhaylovskFeatureIndexLoader.loadDefault();
            return featureIndex;
        }
    }

    private static CityTerrainModel getTerrainModel() throws IOException {
        CityTerrainModel current = terrainModel;
        if (current != null) return current;
        synchronized (CityGridMod.class) {
            if (terrainModel == null) terrainModel = CityTerrainModel.loadMikhaylovsk();
            return terrainModel;
        }
    }

    private static ChunkFeatureIndex getExactFeatureIndex(int spawnX, int spawnZ) throws IOException {
        ChunkFeatureIndex current = exactFeatureIndex;
        if (current != null && exactSpawnX == spawnX && exactSpawnZ == spawnZ) return current;
        synchronized (CityGridMod.class) {
            if (exactFeatureIndex == null || exactSpawnX != spawnX || exactSpawnZ != spawnZ) {
                exactFeatureIndex = MikhaylovskFeatureIndexLoader.loadExactAtSpawn(spawnX, spawnZ);
                exactSpawnX = spawnX;
                exactSpawnZ = spawnZ;
            }
            return exactFeatureIndex;
        }
    }

    private int generate(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        if (level.dimension() != Level.OVERWORLD) {
            source.sendFailure(Component.literal("CityGrid generate доступна только в обычном Overworld."));
            return 0;
        }
        BlockPos player = BlockPos.containing(source.getPosition());
        int chunkX = player.getX() >> 4;
        int chunkZ = player.getZ() >> 4;
        if (!level.getChunkSource().hasChunk(chunkX, chunkZ)) {
            source.sendFailure(Component.literal("Чанк не загружен. Подойдите к нему игроком и повторите команду; CityGrid не будет принудительно загружать чанки."));
            return 0;
        }
        BlockPos spawn = level.getSharedSpawnPos();
        try {
            CityGridRenderedChunks renderedChunks = CityGridRenderedChunks.get(level);
            if (renderedChunks.isRendered(chunkX, chunkZ)) {
                source.sendFailure(Component.literal("Этот чанк уже обработан CityGrid. Повторный запуск пропущен, чтобы не перестраивать здания и поверхность."));
                return 0;
            }
            ChunkFeatureIndex index = getExactFeatureIndex(spawn.getX(), spawn.getZ());
            ChunkExactCityRenderer.Result result = ChunkExactCityRenderer.render(level, index, chunkX, chunkZ);
            renderedChunks.markRendered(chunkX, chunkZ);
            int changed = result.roadCells() + result.greenCells() + result.waterCells()
                + result.buildingCells();
            source.sendSuccess(() -> Component.literal(
                "CityGrid exact renderer | chunk=" + chunkX + "," + chunkZ
                    + " | roads=" + result.roadCells()
                    + " | green=" + result.greenCells()
                    + " | water=" + result.waterCells()
                    + " | building cells=" + result.buildingCells()
                    + " | building wall cells=" + result.buildingWallCells()
                    + " | skipped steep/out-of-range=" + result.skippedBuildingCells()
                    + " | spawn anchor=" + spawn.getX() + "," + spawn.getZ()
                    + " | changed surface/structure cells=" + changed
                    + ". Обработка записана в SavedData измерения; повторный запуск для этого чанка заблокирован. Это предварительная геометрическая заготовка, не финальная архитектура."), false);
            return changed > 0 ? 1 : 0;
        } catch (IOException | RuntimeException exception) {
            source.sendFailure(Component.literal("CityGrid exact renderer failed: " + exception.getMessage()));
            return 0;
        }
    }
}
