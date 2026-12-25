package com.realtectonics.mod;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.MapCodec;
import com.realtectonics.sim.PlanetData;
import com.realtectonics.sim.PlanetSettings;
import com.realtectonics.sim.Terrain;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

@Mod(RealTectonics.MODID)
public final class RealTectonics {
    public static final String MODID = "realtectonics";
    static final int POLE_MARGIN = 16; // blocks short of the map edge where the ice sheet stops you
    private static final Logger LOG = LogUtils.getLogger();

    private static final DeferredRegister<MapCodec<? extends ChunkGenerator>> GENERATORS = DeferredRegister.create(Registries.CHUNK_GENERATOR, MODID);
    private static final DeferredRegister<MapCodec<? extends BiomeSource>> BIOME_SOURCES = DeferredRegister.create(Registries.BIOME_SOURCE, MODID);
    private static final DeferredRegister<MapCodec<? extends net.minecraft.world.level.levelgen.DensityFunction>> DENSITIES = DeferredRegister.create(Registries.DENSITY_FUNCTION_TYPE, MODID);
    private static final DeferredRegister<MapCodec<? extends net.minecraft.world.level.levelgen.SurfaceRules.RuleSource>> SURFACE_RULES = DeferredRegister.create(Registries.MATERIAL_RULE, MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MODID);
    private static final java.util.function.Supplier<GeologistHammer> HAMMER = ITEMS.register("geologist_hammer", () -> new GeologistHammer(new net.minecraft.world.item.Item.Properties().stacksTo(1)));
    private static final DeferredRegister<net.minecraft.core.particles.ParticleType<?>> PARTICLES = DeferredRegister.create(Registries.PARTICLE_TYPE, MODID);
    /** An eruption column's ash (client/AshCloud); always shown, however far or however many particles the player allows. */
    public static final java.util.function.Supplier<net.minecraft.core.particles.SimpleParticleType> ASH_CLOUD =
            PARTICLES.register("ash_cloud", () -> new net.minecraft.core.particles.SimpleParticleType(true));

    static {
        GENERATORS.register("planet", () -> TectonicChunkGenerator.CODEC);
        BIOME_SOURCES.register("planet", () -> TectonicBiomeSource.CODEC);
        DENSITIES.register("ground", () -> DistantGround.Density.MAP_CODEC);
        SURFACE_RULES.register("ground", () -> DistantGround.Rule.MAP_CODEC);
    }

    // ponytail: one planet per running server; fine for single-player and dedicated servers
    private static volatile Terrain terrain;
    private static volatile PlanetSettings settings = PlanetSettings.DEFAULT; // the loaded world's (settingsFor)
    private static volatile MinecraftServer server; // for the registries the cave field is built from

    /** A planet the world-creation preview already simulated; the new world takes it instead of simulating again. */
    private record Preview(long seed, PlanetSettings settings, PlanetData data) {}

    private static volatile Preview preview;

    public static void offerPreview(long seed, PlanetSettings settings, PlanetData data) {
        preview = new Preview(seed, settings, data);
    }

    public RealTectonics(IEventBus modBus) {
        GENERATORS.register(modBus);
        BIOME_SOURCES.register(modBus);
        DENSITIES.register(modBus);
        SURFACE_RULES.register(modBus);
        PARTICLES.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == net.minecraft.world.item.CreativeModeTabs.TOOLS_AND_UTILITIES) e.accept(HAMMER.get());
        });
        modBus.addListener(MapTeleport::register);
        modBus.addListener(Quake::register);
        NeoForge.EVENT_BUS.addListener(RealTectonics::onServerAboutToStart);
        NeoForge.EVENT_BUS.addListener(RealTectonics::onServerStarted);
        NeoForge.EVENT_BUS.addListener(RealTectonics::onPlayerTick);
        NeoForge.EVENT_BUS.addListener(TectonicCommand::register);
        java.util.Objects.requireNonNull(Eruptions.RULE); // the gamerules register as their classes load, before any world does
        java.util.Objects.requireNonNull(TectonicCommand.SURVEY_FOR_ALL);
        NeoForge.EVENT_BUS.addListener(Eruptions::tick);
    }

    /** The running planet, or null when no Tectonic Planet world is loaded in this game. */
    static net.minecraft.core.RegistryAccess registries() {
        return server.registryAccess();
    }

    /** The world's planet settings as loaded (settings.json's on a dedicated server, else level.dat's). */
    static PlanetSettings settings() {
        return settings;
    }

    public static Terrain terrainOrNull() {
        return terrain;
    }

    public static Terrain terrain() {
        Terrain t = terrain;
        if (t == null) throw new IllegalStateException("Tectonic planet requested before the server loaded it");
        return t;
    }

    /** Runs before the levels load: simulate the planet once per world, then reuse the saved result. */
    private static void onServerAboutToStart(ServerAboutToStartEvent event) {
        MinecraftServer server = event.getServer();
        RealTectonics.server = server;
        LevelStem overworld = server.registryAccess().registryOrThrow(Registries.LEVEL_STEM).get(LevelStem.OVERWORLD);
        if (overworld == null || !(overworld.generator() instanceof TectonicChunkGenerator generator)) {
            terrain = null;
            return;
        }
        long seed = server.getWorldData().worldGenOptions().seed();
        Path file = server.getWorldPath(LevelResource.ROOT).resolve(MODID).resolve("planet.bin");
        try {
            PlanetSettings settings = settingsFor(server, generator.planet(), file.getParent());
            PlanetData data;
            Preview p = preview;
            preview = null;
            if (Files.exists(file)) {
                data = PlanetData.load(file);
            } else {
                if (p != null && p.seed == seed && p.settings.sameSimulation(settings)) {
                    data = p.data;
                } else {
                    LOG.info("Simulating a new planet for seed {} with {}...", seed, settings);
                    long t = System.nanoTime();
                    data = PlanetData.generate(seed, settings, done -> {});
                    LOG.info("Planet simulated in {}s", String.format("%.1f", (System.nanoTime() - t) / 1e9));
                }
                data.save(file);
            }
            RealTectonics.settings = settings;
            terrain = new Terrain(data, seed, settings.mountainScale(), settings.zoom(), settings.riverWidth(), settings.cliffHeight(), settings.startPlace());
        } catch (IOException e) {
            throw new UncheckedIOException("Could not load or save " + file, e);
        }
    }

    /** The keys config/realtectonics-planet.json may set: the planet settings' own (TectonicChunkGenerator.PLANET_CODEC). */
    private static final java.util.Set<String> PLANET_KEYS = java.util.Set.of("width", "plates", "ocean_fraction", "mountain_scale", "zoom", "volcanoes",
            "steps", "river_width", "earth", "medium_continents", "cliff_height", "start", "warmer", "rain", "scarce_ores");

    /**
     * The planet's settings. A headless server has no settings screen, so a new world on a dedicated server takes the keys
     * of config/realtectonics-planet.json over its world type's own (`{"width": 2048, "zoom": 2}` is enough). Whatever a
     * world was made with that way is kept in its realtectonics/settings.json and used from then on, since level.dat still
     * holds the world type's: editing the config later never changes an existing world. Otherwise level.dat's, as before.
     */
    private static PlanetSettings settingsFor(MinecraftServer server, PlanetSettings preset, Path dir) throws IOException {
        Path kept = dir.resolve("settings.json");
        if (Files.exists(kept)) return decode(com.google.gson.JsonParser.parseString(Files.readString(kept)), kept);
        Path config = net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get().resolve("realtectonics-planet.json");
        if (!server.isDedicatedServer() || !Files.exists(config) || Files.exists(dir.resolve("planet.bin"))) return preset;
        com.google.gson.JsonObject own = com.google.gson.JsonParser.parseString(Files.readString(config)).getAsJsonObject();
        for (String key : own.keySet())
            if (!PLANET_KEYS.contains(key)) throw new IllegalStateException("Unknown planet setting \"" + key + "\" in " + config + "; the settings are " + new java.util.TreeSet<>(PLANET_KEYS));
        com.google.gson.JsonObject merged = TectonicChunkGenerator.PLANET_CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, preset).getOrThrow().getAsJsonObject();
        own.entrySet().forEach(e -> merged.add(e.getKey(), e.getValue()));
        PlanetSettings settings = decode(merged, config);
        Files.createDirectories(dir);
        Files.writeString(kept, merged.toString());
        LOG.info("New world: planet settings from {}: {}", config, settings);
        return settings;
    }

    private static PlanetSettings decode(com.google.gson.JsonElement json, Path from) {
        return TectonicChunkGenerator.PLANET_CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, json)
                .getOrThrow(problem -> new IllegalStateException("Bad planet settings in " + from + ": " + problem));
    }

    /**
     * With Immersive Portals installed, one wrap zone exactly a planet wide: walk off the east edge, come in
     * from the west, and see across the seam. Its north and south portals sit far past the poles, out of reach.
     * Set up once per world; without Immersive Portals the terrain still repeats every circumference.
     */
    private static void onServerStarted(ServerStartedEvent event) {
        Terrain t = terrain;
        if (t == null || !ModList.get().isLoaded("immersive_portals_core")) return;
        MinecraftServer server = event.getServer();
        Path marker = server.getWorldPath(LevelResource.ROOT).resolve(MODID).resolve("wrap.txt");
        if (Files.exists(marker)) return;
        int half = t.circumference / 2, far = 4 * t.circumference;
        // The second corner is an inclusive block, so -half .. half - 1 is exactly one circumference wide.
        String command = String.format("portal global create_inward_wrapping %d %d %d %d", -half, -far, half - 1, far - 1);
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command);
        try {
            Files.writeString(marker, command);
        } catch (IOException e) {
            LOG.warn("Could not record the world wrap in {}; it may be set up again next start", marker, e);
        }
    }

    /**
     * The poles are an impassable ice sheet. A real pole crossing would mirror the player (you come out at the
     * opposite longitude heading south), which Minecraft cannot do, and wrapping to the other pole would be worse.
     */
    private static void onPlayerTick(PlayerTickEvent.Post event) {
        Terrain t = terrain;
        if (t == null || !(event.getEntity() instanceof ServerPlayer player) || player.level().dimension() != Level.OVERWORLD) return;
        double z = player.getZ(), north = t.northPoleZ() + POLE_MARGIN, south = t.southPoleZ() - POLE_MARGIN;
        if (z >= north && z <= south) return;
        Entity mover = player.getRootVehicle(); // boats and horses stop too
        mover.teleportTo(mover.getX(), mover.getY(), Math.clamp(z, north, south));
        player.displayClientMessage(Component.literal("The polar ice sheet is impassable."), true);
    }
}
