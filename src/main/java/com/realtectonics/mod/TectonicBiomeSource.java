package com.realtectonics.mod;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.realtectonics.sim.Biome;
import com.realtectonics.sim.Rock;
import com.realtectonics.sim.Terrain;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.fabricmc.loader.api.FabricLoader;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Biomes straight from the simulated climate, mapped onto vanilla biomes, or with the "biomesoplenty" pack onto
 * Biomes O' Plenty's realistic ones where they match the climate better. Biome mods add their biomes to vanilla's
 * multi-noise source, which this one replaces, so they only appear through this table.
 * pack: "vanilla", "biomesoplenty" (one biome per climate), "biomesoplenty_varied" (several per climate, in patches
 * a few hundred blocks across), or "auto" (the preset's), which becomes "biomesoplenty_varied" when that mod is loaded
 * as the world is created and is saved resolved, so a world keeps its biomes if the mod is added or removed later.
 * Worlds saved before packs existed have no field and stay vanilla.
 */
public final class TectonicBiomeSource extends BiomeSource {
    static final String VANILLA = "vanilla", BOP = "biomesoplenty", BOP_VARIED = "biomesoplenty_varied", AUTO = "auto";
    public static final MapCodec<TectonicBiomeSource> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            RegistryOps.retrieveGetter(Registries.BIOME),
            Codec.STRING.optionalFieldOf("pack", VANILLA).forGetter(s -> s.pack)
    ).apply(i, TectonicBiomeSource::new));

    private final String pack;

    private final Map<Biome, List<Holder<net.minecraft.world.level.biome.Biome>>> biomes = new EnumMap<>(Biome.class);

    /**
     * Last column per slot: its surface biome, and from format 60 its ground and rock, looked up the first time a
     * cell low enough to be underground is asked for. Chunks ask once per 4x4x4 cell.
     */
    private record ColumnCache(long[] keys, Holder<?>[] values, Biome[] sim, int[] ground, Rock[] rock, boolean[] volcanic, int[] dark) {}

    private final ThreadLocal<ColumnCache> cache = ThreadLocal.withInitial(() -> {
        long[] keys = new long[16];
        Arrays.fill(keys, Long.MIN_VALUE);
        return new ColumnCache(keys, new Holder<?>[16], new Biome[16], new int[16], new Rock[16], new boolean[16], new int[16]);
    });

    static final int UNDER_DEPTH = 24;  // blocks below the ground that a cave biome begins (format 60)
    static final int UNDER_TOP = 48;    // and no higher than this, so mountains' insides near the top keep the surface's
    static final int DEEP_DARK_LAND = 40; // blocks above the sea the ground over the deep dark stands at least
    private static final int UNKNOWN = Integer.MIN_VALUE;
    private final Holder<net.minecraft.world.level.biome.Biome> dripstone, lush, deepDark;
    static final float NEW_SHARE = 0.2f;  // of a climate's patches that grow as a newer game's biome (format 99)
    static final int NEW_OFFSET = 8192;   // blocks: those patches read variety this far off, so they don't follow the other stands
    // Newer Minecraft's biomes, its own on 26.x or Vanilla Backport's on 1.21.1 (both under minecraft:), absent ones left out:
    // pale gardens among dark forests, dappled forest among temperate woods, sulfur caves under volcanoes
    private final Map<Biome, Holder<net.minecraft.world.level.biome.Biome>> newer = new EnumMap<>(Biome.class);
    private final Holder<net.minecraft.world.level.biome.Biome> sulfur;
    private final java.util.Set<Holder<net.minecraft.world.level.biome.Biome>> ecotoneOnly = new java.util.HashSet<>(); // format 120: biomes no older climate class uses
    private final java.util.Set<Holder<net.minecraft.world.level.biome.Biome>> stepOnly = new java.util.HashSet<>(); // format 155: the same
    private final java.util.Set<Holder<net.minecraft.world.level.biome.Biome>> uplandOnly = new java.util.HashSet<>(); // format 158: the same

    public TectonicBiomeSource(HolderGetter<net.minecraft.world.level.biome.Biome> registry, String pack) {
        this.pack = AUTO.equals(pack) ? FabricLoader.getInstance().isModLoaded(BOP) ? BOP_VARIED : VANILLA : pack;
        for (Biome b : Biome.values()) {
            List<String> ids = BOP_VARIED.equals(this.pack) ? varied(b)
                    : BOP.equals(this.pack) && biomesOPlenty(b) != null ? List.of(BOP + ":" + biomesOPlenty(b)) : mix(b);
            List<Holder<net.minecraft.world.level.biome.Biome>> found = new ArrayList<>();
            for (String id : ids) if (exists(id)) registry.get(ResourceKey.create(Registries.BIOME, Identifier.parse(id))).ifPresent(found::add);
            if (found.isEmpty()) // missing mod: the vanilla biome stands in
                found.add(registry.getOrThrow(ResourceKey.create(Registries.BIOME, Identifier.withDefaultNamespace(vanilla(b)))));
            biomes.put(b, found);
        }
        // Format 120: biomes only the ecotones bring in are offered only to worlds that have them: a new biome renumbers every
        // feature's decoration seed, and an older world would get seams.
        java.util.Set<Holder<net.minecraft.world.level.biome.Biome>> before = new java.util.HashSet<>();
        for (Biome b : Biome.values()) if (b.ordinal() < Biome.FOREST_STEPPE.ordinal()) before.addAll(biomes.get(b));
        for (Biome b : Biome.values()) if (b.ordinal() >= Biome.FOREST_STEPPE.ordinal()) for (var hb : biomes.get(b)) if (!before.contains(hb)) (b.ordinal() < Biome.TREE_SAVANNA.ordinal() ? ecotoneOnly : b.ordinal() < Biome.UPLAND_SAVANNA.ordinal() ? stepOnly : uplandOnly).add(hb);
        stepOnly.removeAll(ecotoneOnly);
        uplandOnly.removeAll(ecotoneOnly);
        uplandOnly.removeAll(stepOnly);
        dripstone = registry.getOrThrow(ResourceKey.create(Registries.BIOME, Identifier.withDefaultNamespace("dripstone_caves")));
        lush = registry.getOrThrow(ResourceKey.create(Registries.BIOME, Identifier.withDefaultNamespace("lush_caves")));
        deepDark = registry.getOrThrow(ResourceKey.create(Registries.BIOME, Identifier.withDefaultNamespace("deep_dark")));
        optional(registry, "pale_garden").ifPresent(h -> newer.put(Biome.DARK_FOREST, h));
        optional(registry, "dappled_forest").ifPresent(h -> newer.put(Biome.TEMPERATE_FOREST, h));
        sulfur = optional(registry, "sulfur_caves").orElse(null);
    }

    private static Optional<Holder<net.minecraft.world.level.biome.Biome>> optional(HolderGetter<net.minecraft.world.level.biome.Biome> registry, String id) {
        // looking up a biome nobody registers leaves it unbound, and the game then refuses to load any world (26.2 has no dappled forest)
        if (!exists("minecraft:" + id)) return Optional.empty();
        return registry.get(ResourceKey.create(Registries.BIOME, Identifier.withDefaultNamespace(id))).map(h -> h);
    }

    /**
     * Whether a biome's definition ships with Minecraft or a loaded mod. Asking the registry for one that doesn't
     * (a mod renamed or dropped it) binds an empty entry, and the world fails to load on 26.x.
     * ponytail: mods' and vanilla's own data only, not biomes a world's datapack adds
     */
    private static boolean exists(String id) {
        Identifier i = Identifier.parse(id);
        return TectonicBiomeSource.class.getClassLoader().getResource("data/" + i.getNamespace() + "/worldgen/biome/" + i.getPath() + ".json") != null;
    }

    /**
     * Several biomes per simulated climate for the "biomesoplenty_varied" pack, all real vegetation: a zone grows
     * stands of each (Terrain.variety picks which). Vanilla ids mixed in keep vanilla's woods among them. Empty keeps
     * the single vanilla biome. Ids that are not registered (mod missing) drop out.
     */
    static List<String> varied(Biome b) {
        String v = "minecraft:" + vanilla(b), p = BOP + ":";
        return switch (b) {
            case TUNDRA -> List.of(p + "tundra", p + "muskeg", p + "tundra");                             // shrub tundra, boggy tundra
            case TAIGA -> List.of(v, p + "maple_woods", p + "fir_clearing", v);                          // boreal spruce, maple, fir
            case SNOWY_TAIGA -> List.of(p + "snowy_coniferous_forest", p + "snowy_fir_clearing", v, p + "snowy_maple_woods");
            case TEMPERATE_RAINFOREST -> List.of(p + "coniferous_forest", p + "redwood_forest", v);       // Pacific Northwest
            case TEMPERATE_FOREST -> List.of(p + "woodland", p + "seasonal_forest", v, p + "forested_field");
            case GRASSLAND -> List.of(p + "grassland", p + "field", v, p + "pasture");
            case STEPPE -> List.of(p + "prairie", p + "shrubland", p + "scrubland");                      // tall grass to dry scrub
            case SAVANNA -> List.of(v, p + "lush_savanna", v, p + "dryland");
            case RAINFOREST -> List.of(p + "rainforest", v, p + "rocky_rainforest");
            case SWAMP -> List.of(p + "bayou", p + "marsh", p + "wetland");
            case WINDSWEPT_HILLS -> List.of(p + "highland", p + "moor", v);
            case DARK_FOREST -> List.of(p + "old_growth_woodland", v);
            case BIRCH_FOREST, OLD_GROWTH_BIRCH_FOREST -> List.of(v, p + "aspen_glade");
            case FLOWER_FOREST -> List.of(v, p + "lavender_field");
            case BEACH -> List.of(v, p + "dune_beach", v);
            case STONY_SHORE -> List.of(p + "gravel_beach", v);
            case OASIS -> List.of(p + "tropics");                               // palms round the water
            case FOREST_STEPPE -> List.of(p + "forested_field", "minecraft:forest", p + "grassland", p + "forested_field"); // format 120: woods and meadow in patches
            case FOREST_TUNDRA -> List.of(p + "fir_clearing", p + "tundra", "minecraft:taiga", p + "snowy_fir_clearing"); // open spruce over shrub tundra
            case SEMI_DESERT -> List.of(p + "lush_desert", p + "rocky_shrubland", p + "scrubland", "minecraft:desert"); // sand with scrub
            case WOODED_SAVANNA -> List.of(p + "lush_savanna", "minecraft:sparse_jungle", "minecraft:savanna"); // trees closing in over the grass
            case MIXED_FOREST -> List.of(p + "maple_woods", p + "seasonal_forest", "minecraft:taiga", "minecraft:forest"); // conifers among broadleaves
            case MEDITERRANEAN -> List.of(p + "mediterranean_forest", p + "shrubland", p + "mediterranean_forest", "minecraft:savanna"); // evergreen woods, maquis, dry grass
            // Format 155: one biome a step, by its trees and grass colour as WWOO and Biomes O' Plenty make them (tools/stepbiomes.py)
            case WOODLAND_EDGE -> List.of(p + "forested_field");
            case PARKLAND -> List.of(p + "field");                               // the same grass, a third of the trees
            case OPEN_TAIGA -> List.of(p + "fir_clearing");
            case SNOWY_CLEARING -> List.of(p + "snowy_fir_clearing");
            case SHRUB_TUNDRA -> List.of(p + "muskeg");
            case DESERT_EDGE -> List.of(p + "lush_desert");
            case DRY_SCRUB -> List.of(p + "scrubland");
            case MAPLE_FOREST -> List.of(p + "maple_woods");
            case DRY_WOODLAND -> List.of(p + "woodland");
            case JUNGLE -> List.of(v, p + "rainforest", v);                      // format 156: mostly the jungle of giant trees
            case UPLAND_SAVANNA -> List.of(v);
            case UPLAND_HEATH -> List.of(p + "highland", p + "moor");            // format 158
            default -> List.of();
        };
    }

    /**
     * Biomes O' Plenty biomes that fit a simulated climate better than vanilla's: real vegetation, not fantasy ones.
     * null keeps vanilla's. ponytail: one biome per climate; variety inside a zone still comes from Terrain.patches.
     */
    static String biomesOPlenty(Biome b) {
        return switch (b) {
            case TUNDRA -> "tundra";                                  // low shrubs and lichen, not bare snowy plains
            case RAINFOREST -> "rainforest";                          // tall broadleaf canopy, not cocoa-hung jungle
            case SWAMP -> "bayou";                                    // cypress swamp
            case TEMPERATE_RAINFOREST -> "coniferous_forest";         // Pacific Northwest conifers
            case SNOWY_TAIGA -> "snowy_coniferous_forest";
            case STEPPE -> "prairie";                                 // tall grass, few trees
            case GRASSLAND -> "grassland";
            case TEMPERATE_FOREST -> "woodland";                      // mixed broadleaf woods
            case DARK_FOREST -> "old_growth_woodland";
            case WINDSWEPT_HILLS, UPLAND_HEATH -> "highland";                       // moorland hills
            case STONY_SHORE -> "gravel_beach";
            case OASIS -> "tropics";                                  // palms, the nearest BOP has to date palms
            default -> null;
        };
    }

    static String vanilla(Biome b) {
        return switch (b) {
            case FROZEN_OCEAN -> "frozen_ocean";
            case DEEP_OCEAN -> "deep_ocean";
            case OCEAN -> "ocean";
            case WARM_OCEAN -> "warm_ocean";
            case ICE_CAP -> "ice_spikes";
            case TUNDRA -> "snowy_plains";
            case TAIGA -> "taiga";
            case STEPPE, GRASSLAND -> "plains";
            case DESERT -> "desert";
            case TEMPERATE_FOREST -> "forest";
            case TEMPERATE_RAINFOREST -> "old_growth_spruce_taiga";
            case SAVANNA -> "savanna";
            case TROPICAL_SEASONAL_FOREST -> "sparse_jungle";
            case RAINFOREST, JUNGLE -> "jungle";
            case SNOWY_PEAKS -> "frozen_peaks";
            case ROCKY_PEAKS -> "stony_peaks";
            case SWAMP -> "swamp";
            case MANGROVE -> "mangrove_swamp";
            case OASIS -> "sparse_jungle";                            // the greenest small trees and bushes vanilla has: a stand-in for palms
            case RIVER -> "river";
            case FROZEN_RIVER -> "frozen_river";
            case BEACH -> "beach";
            case SNOWY_BEACH -> "snowy_beach";
            case STONY_SHORE -> "stony_shore";
            case COLD_OCEAN -> "cold_ocean";
            case LUKEWARM_OCEAN -> "lukewarm_ocean";
            case DEEP_COLD_OCEAN -> "deep_cold_ocean";
            case DEEP_LUKEWARM_OCEAN -> "deep_lukewarm_ocean";
            case DEEP_FROZEN_OCEAN -> "deep_frozen_ocean";
            case MEADOW -> "meadow";
            case GROVE -> "grove";
            case SNOWY_SLOPES -> "snowy_slopes";
            case JAGGED_PEAKS -> "jagged_peaks";
            case WINDSWEPT_HILLS -> "windswept_hills";
            case BIRCH_FOREST -> "birch_forest";
            case OLD_GROWTH_BIRCH_FOREST -> "old_growth_birch_forest";
            case DARK_FOREST -> "dark_forest";
            case FLOWER_FOREST -> "flower_forest";
            case CHERRY_GROVE -> "cherry_grove";
            case SNOWY_TAIGA -> "snowy_taiga";
            case OLD_GROWTH_PINE_TAIGA -> "old_growth_pine_taiga";
            case BADLANDS -> "badlands";
            case WOODED_BADLANDS -> "wooded_badlands";
            case ERODED_BADLANDS -> "eroded_badlands";
            case SNOWY_PLAINS -> "snowy_plains";
            case ICE_SPIKES -> "ice_spikes";
            case FOREST_STEPPE, MIXED_FOREST -> "forest"; // format 120: single stand-ins; the vanilla pack mixes them (mix)
            case FOREST_TUNDRA -> "taiga";
            case SEMI_DESERT -> "desert";
            case WOODED_SAVANNA, MEDITERRANEAN -> "savanna";
            case TREE_SAVANNA -> "savanna_plateau";                   // format 155: with WWOO tropical woods in savanna grass, its green halfway between the two
            case WOODLAND_EDGE, MAPLE_FOREST, DRY_WOODLAND -> "forest";
            case PARKLAND, DRY_SCRUB -> "plains";
            case OPEN_TAIGA -> "taiga";
            case SNOWY_CLEARING -> "snowy_taiga";
            case SHRUB_TUNDRA -> "snowy_plains";
            case DESERT_EDGE -> "desert";
            case UPLAND_SAVANNA -> "windswept_savanna";
            case UPLAND_HEATH -> FabricLoader.getInstance().isModLoaded("wwoo") ? "plains" : "windswept_hills"; // WWOO's windswept hills are bare volcanic waste
        };
    }

    /** Format 120: without Biomes O' Plenty an ecotone is the two neighbours' vanilla biomes in patches, as real ones interfinger. */
    static List<String> mix(Biome b) {
        return switch (b) {
            case FOREST_STEPPE -> List.of("minecraft:forest", "minecraft:plains");
            case FOREST_TUNDRA -> List.of("minecraft:taiga", "minecraft:snowy_plains");
            case SEMI_DESERT -> List.of("minecraft:desert", "minecraft:plains");
            case WOODED_SAVANNA -> List.of("minecraft:savanna", "minecraft:sparse_jungle");
            case MIXED_FOREST -> List.of("minecraft:taiga", "minecraft:forest");
            case MEDITERRANEAN -> List.of("minecraft:savanna", "minecraft:forest");
            default -> List.of();
        };
    }

    @Override
    protected MapCodec<? extends BiomeSource> codec() {
        return CODEC;
    }

    @Override
    protected Stream<Holder<net.minecraft.world.level.biome.Biome>> collectPossibleBiomes() {
        Terrain t = RealTectonics.terrainOrNull();
        Stream<Holder<net.minecraft.world.level.biome.Biome>> surface = biomes.values().stream().flatMap(List::stream).filter(hb -> t != null && t.ecotones || !ecotoneOnly.contains(hb)).filter(hb -> t != null && t.largeStands || !stepOnly.contains(hb)).filter(hb -> t != null && t.dryUplands || !uplandOnly.contains(hb));
        // only from format 99: a new biome's features renumber every feature's decoration seed, so older worlds would get seams
        if (t != null && t.newBiomes) surface = Stream.concat(surface, Stream.concat(newer.values().stream(), Stream.ofNullable(sulfur)));
        return (t != null && t.undergroundBiomes ? Stream.concat(surface, Stream.of(dripstone, lush, deepDark)) : surface).distinct();
    }

    @Override
    @SuppressWarnings("unchecked")
    public Holder<net.minecraft.world.level.biome.Biome> getNoiseBiome(int x, int y, int z, Climate.Sampler sampler) {
        ColumnCache c = cache.get();
        long key = (long) x << 32 | (z & 0xffffffffL);
        int slot = (x & 3) | (z & 3) << 2;
        int bx = QuartPos.toBlock(x), by = QuartPos.toBlock(y), bz = QuartPos.toBlock(z);
        Terrain terrain = RealTectonics.terrain();
        if (c.keys[slot] != key) {
            c.keys[slot] = key;
            c.sim[slot] = terrain.biomeAtCached(bx, bz);
            var options = biomes.get(c.sim[slot]);
            c.values[slot] = options.size() == 1 ? options.get(0) : options.get((int) ((c.sim[slot].ordinal() >= Biome.FOREST_STEPPE.ordinal() ? terrain.mixVariety(bx, bz) : terrain.variety(bx, bz)) * options.size()));
            Holder<net.minecraft.world.level.biome.Biome> n = terrain.newBiomes ? newer.get(c.sim[slot]) : null;
            if (n != null && terrain.variety(bx + NEW_OFFSET, bz + NEW_OFFSET) < NEW_SHARE) c.values[slot] = n;
            c.ground[slot] = UNKNOWN;
        }
        if (!terrain.undergroundBiomes || by > UNDER_TOP) return (Holder<net.minecraft.world.level.biome.Biome>) c.values[slot];
        if (c.ground[slot] == UNKNOWN) {
            Terrain.Column col = terrain.coarseColumn(bx, bz); // not relaxedColumn nor fine valleys: spawn and structure searches would build a tile or region per spot
            c.ground[slot] = col.ground();
            c.rock[slot] = col.rock();
            c.volcanic[slot] = col.volcanic();
            c.dark[slot] = terrain.deepDarkTop(bx, bz);
        }
        if (c.ground[slot] - by < UNDER_DEPTH) return (Holder<net.minecraft.world.level.biome.Biome>) c.values[slot];
        // format 99: hot sulphurous water rises through volcanic arcs (fumaroles, acid-cut caves) and under any volcano
        if ((c.volcanic[slot] || c.rock[slot] == Rock.ARC) && sulfur != null && terrain.newBiomes) return sulfur;
        return underground(by, c.ground[slot], c.dark[slot], c.rock[slot], c.sim[slot], (Holder<net.minecraft.world.level.biome.Biome>) c.values[slot]);
    }

    /**
     * From format 60 caves take their biome from the rock and climate above: the deep dark far down in patches under high old
     * crust (shields and folded belts; Terrain.deepDarkTop), dripstone in limestone (sedimentary basins: karst), lush caves under wet climates, where
     * rain and roots reach down. Elsewhere a cave keeps the surface's biome, as before.
     */
    private Holder<net.minecraft.world.level.biome.Biome> underground(int y, int ground, int dark, Rock rock, Biome above, Holder<net.minecraft.world.level.biome.Biome> surface) {
        if (y <= dark && ground >= com.realtectonics.sim.Terrain.SEA_Y + DEEP_DARK_LAND && (rock == Rock.CRATON || rock == Rock.OROGEN)) return deepDark;
        if (rock == Rock.BASIN) return dripstone;
        return switch (above) {
            case RAINFOREST, JUNGLE, TROPICAL_SEASONAL_FOREST, SWAMP, MANGROVE, TEMPERATE_RAINFOREST -> lush;
            default -> surface;
        };
    }
}
