package com.realtectonics.mod;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.MapCodec;
import com.realtectonics.sim.PlanetData;
import com.realtectonics.sim.PlanetSettings;
import com.realtectonics.sim.Terrain;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class RealTectonics implements ModInitializer {
    public static final String MODID = "realtectonics";
    static final int POLE_MARGIN = 16; // blocks short of the map edge where the ice sheet stops you
    private static final Logger LOG = LogUtils.getLogger();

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

    /** An eruption column's ash (client/AshCloud); always shown, however far or however many particles the player allows. */
    public static final net.minecraft.core.particles.SimpleParticleType ASH_CLOUD = net.fabricmc.fabric.api.particle.v1.FabricParticleTypes.simple(true);

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.CHUNK_GENERATOR, Identifier.fromNamespaceAndPath(MODID, "planet"), TectonicChunkGenerator.CODEC);
        Registry.register(BuiltInRegistries.BIOME_SOURCE, Identifier.fromNamespaceAndPath(MODID, "planet"), TectonicBiomeSource.CODEC);
        Registry.register(BuiltInRegistries.DENSITY_FUNCTION_TYPE, Identifier.fromNamespaceAndPath(MODID, "ground"), DistantGround.Density.MAP_CODEC);
        Registry.register(BuiltInRegistries.MATERIAL_RULE, Identifier.fromNamespaceAndPath(MODID, "ground"), DistantGround.Rule.MAP_CODEC);
        MapTeleport.register();
        Quake.register();
        java.util.Objects.requireNonNull(Eruptions.RULE); // the gamerules register as their classes load, before any world does
        java.util.Objects.requireNonNull(TectonicCommand.SURVEY_FOR_ALL);
        net.minecraft.core.Registry.register(BuiltInRegistries.PARTICLE_TYPE, Identifier.fromNamespaceAndPath(MODID, "ash_cloud"), ASH_CLOUD);
        var hammerKey = net.minecraft.resources.ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(MODID, "geologist_hammer"));
        var hammer = Registry.register(BuiltInRegistries.ITEM, hammerKey, new GeologistHammer(new net.minecraft.world.item.Item.Properties().setId(hammerKey).stacksTo(1)));
        net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents.modifyOutputEvent(net.minecraft.world.item.CreativeModeTabs.TOOLS_AND_UTILITIES).register(tab -> tab.accept(hammer));
        ServerTickEvents.END_SERVER_TICK.register(Eruptions::tick);
        TectonicCommand.register();
        ServerLifecycleEvents.SERVER_STARTING.register(RealTectonics::onServerAboutToStart); // before the levels load
        ServerLifecycleEvents.SERVER_STARTED.register(RealTectonics::onServerStarted);
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) onPlayerTick(player);
        });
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
    private static void onServerAboutToStart(MinecraftServer server) {
        RealTectonics.server = server;
        LevelStem overworld = server.registryAccess().lookupOrThrow(Registries.LEVEL_STEM).getValue(LevelStem.OVERWORLD);
        if (overworld == null || !(overworld.generator() instanceof TectonicChunkGenerator generator)) {
            terrain = null;
            return;
        }
        long seed = server.getWorldGenSettings().options().seed();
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
        Path config = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("realtectonics-planet.json");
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
    private static void onServerStarted(MinecraftServer server) {
        Terrain t = terrain;
        if (t == null || !FabricLoader.getInstance().isModLoaded("imm_ptl_core")) return;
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
    private static void onPlayerTick(ServerPlayer player) {
        Terrain t = terrain;
        if (t == null || player.level().dimension() != Level.OVERWORLD) return;
        double z = player.getZ(), north = t.northPoleZ() + POLE_MARGIN, south = t.southPoleZ() - POLE_MARGIN;
        if (z >= north && z <= south) return;
        Entity mover = player.getRootVehicle(); // boats and horses stop too
        mover.teleportTo(mover.getX(), mover.getY(), Math.clamp(z, north, south));
        player.sendOverlayMessage(Component.literal("The polar ice sheet is impassable."));
    }
}
