package com.realtectonics.mod;

import net.minecraft.resources.Identifier;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.BuiltInRegistries;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.realtectonics.sim.Biome;
import com.realtectonics.sim.Deposits;
import com.realtectonics.sim.PlanetSettings;
import com.realtectonics.sim.Rock;
import com.realtectonics.sim.Terrain;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowyBlock;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Builds terrain columns straight from the simulated planet. Extends the noise generator (final in vanilla, opened in
 * realtectonics.classtweaker) to keep vanilla's carvers (caves, ravines) and first animals, and so that mods find our
 * noise settings (DistantGround); those settings (data/realtectonics/worldgen/noise_settings/planet.json)
 * have sea_level -64 so those caves stay dry, and applyCarvers seals caves away from surface water.
 * The real sea level comes from getSeaLevel().
 */
public final class TectonicChunkGenerator extends NoiseBasedChunkGenerator {
    /** Saved in the world's generator data, like a superflat world's layers. */
    public static final Codec<PlanetSettings> PLANET_CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.validate(w -> w >= 256 && w <= 4096 && w % 256 == 0 ? DataResult.success(w) : DataResult.error(() -> "Planet width must be a multiple of 256 between 256 and 4096: " + w))
                    .fieldOf("width").forGetter(PlanetSettings::width),
            Codec.intRange(2, 60).fieldOf("plates").forGetter(PlanetSettings::plates),
            Codec.floatRange(0.3f, 0.95f).fieldOf("ocean_fraction").forGetter(PlanetSettings::oceanFraction),
            Codec.floatRange(0.25f, 2f).fieldOf("mountain_scale").forGetter(PlanetSettings::mountainScale),
            Codec.INT.validate(z -> z >= 1 && z <= 8 && Integer.bitCount(z) == 1 ? DataResult.success(z) : DataResult.error(() -> "World scale must be 1, 2, 4 or 8: " + z))
                    .optionalFieldOf("zoom", 1).forGetter(PlanetSettings::zoom), // worlds from before world scale stay at 1
            Codec.floatRange(0, 2).optionalFieldOf("volcanoes", 1f).forGetter(PlanetSettings::volcanoes),
            Codec.intRange(50, 1200).optionalFieldOf("steps", 300).forGetter(PlanetSettings::steps),
            Codec.floatRange(0.25f, 8).optionalFieldOf("river_width", 1f).forGetter(PlanetSettings::riverWidth), // older worlds keep their rivers
            Codec.BOOL.optionalFieldOf("earth", false).forGetter(PlanetSettings::earth),
            Codec.BOOL.optionalFieldOf("medium_continents", false).forGetter(PlanetSettings::mediumContinents),
            Codec.floatRange(4, 64).optionalFieldOf("cliff_height", PlanetSettings.CLIFF_HEIGHT).forGetter(PlanetSettings::cliffHeight),
            Codec.intRange(0, PlanetSettings.START_NAMES.length - 1).optionalFieldOf("start", 0).forGetter(PlanetSettings::start), // older Earth worlds keep spawn where the seed put it
            Codec.floatRange(-10, 10).optionalFieldOf("warmer", 0f).forGetter(PlanetSettings::warmer), // older worlds keep the plain simulated climate
            Codec.floatRange(0.5f, 2).optionalFieldOf("rain", 1f).forGetter(PlanetSettings::rain),
            Codec.BOOL.optionalFieldOf("scarce_ores", true).forGetter(PlanetSettings::scarceOres) // older worlds keep format 92's thinning
    ).apply(i, PlanetSettings::new));

    public static final MapCodec<TectonicChunkGenerator> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            BiomeSource.CODEC.fieldOf("biome_source").forGetter(ChunkGenerator::getBiomeSource),
            NoiseGeneratorSettings.CODEC.fieldOf("settings").forGetter(NoiseBasedChunkGenerator::generatorSettings),
            PLANET_CODEC.optionalFieldOf("planet", PlanetSettings.DEFAULT).forGetter(TectonicChunkGenerator::planet)
    ).apply(i, TectonicChunkGenerator::new));

    private static final BlockState AIR = Blocks.AIR.defaultBlockState(), STONE = Blocks.STONE.defaultBlockState(),
            DEEPSLATE = Blocks.DEEPSLATE.defaultBlockState(), BEDROCK = Blocks.BEDROCK.defaultBlockState(),
            DIRT = Blocks.DIRT.defaultBlockState(), ROOTED_DIRT = Blocks.ROOTED_DIRT.defaultBlockState(), COARSE_DIRT = Blocks.COARSE_DIRT.defaultBlockState(),
            WATER = Blocks.WATER.defaultBlockState(), ICE = Blocks.ICE.defaultBlockState(), SNOW = Blocks.SNOW.defaultBlockState(), SNOW_BLOCK = Blocks.SNOW_BLOCK.defaultBlockState(),
            LAVA = Blocks.LAVA.defaultBlockState(), MAGMA = Blocks.MAGMA_BLOCK.defaultBlockState(),
            PACKED_ICE = Blocks.PACKED_ICE.defaultBlockState(), BLUE_ICE = Blocks.BLUE_ICE.defaultBlockState(),
            MORAINE = Blocks.COBBLED_DEEPSLATE.defaultBlockState(); // rock debris riding on glacier ice (format 40)
    /** Format 93: moraine is whatever the glacier scraped off, mixed, not one dark block (all bare rock, so no snow pass on it). */
    private static final BlockState[] MORAINES = {MORAINE, MORAINE, Blocks.STONE.defaultBlockState(), Blocks.ANDESITE.defaultBlockState(), Blocks.TUFF.defaultBlockState()};
    static final int BLUE_ICE_DEPTH = 6; // glacier ice this far down is squeezed clear of air bubbles
    static final int FIRN_DEPTH = 2;     // blocks of snow and firn over glacier ice above the snow line, where it gains each winter's snow (format 57)

    /** A null top or filler means bare rock: the column's rock layers show through. */
    private record Surface(BlockState top, BlockState filler, boolean snowLayer) {}

    static final int LAYER_THICKNESS = 6;
    // Format 34: beds 3 to 10 blocks thick, drawn once; STRATA_BED gives the bed at each height within the repeating stack.
    static final int STRATA_PERIOD = 1024;
    static final int[] STRATA_BED = new int[STRATA_PERIOD];
    static final int STRATA_BEDS;
    static {
        java.util.Random r = new java.util.Random(34);
        int bed = 0;
        for (int y = 0; y < STRATA_PERIOD; bed++)
            for (int k = 3 + r.nextInt(8); k > 0 && y < STRATA_PERIOD; k--) STRATA_BED[y++] = bed;
        STRATA_BEDS = bed;
    }
    static final float DESERT_EDGE = 0.3f, STEPPE_EDGE = 0.8f; // aridity over which desert opens into scrub, and up to which steppe has sandy patches
    private static final BlockState GRANITE = Blocks.GRANITE.defaultBlockState(), DIORITE = Blocks.DIORITE.defaultBlockState(),
            ANDESITE = Blocks.ANDESITE.defaultBlockState(), TUFF = Blocks.TUFF.defaultBlockState(), CALCITE = Blocks.CALCITE.defaultBlockState(),
            BASALT = Blocks.BASALT.defaultBlockState(), SANDSTONE = Blocks.SANDSTONE.defaultBlockState();
    /** Rock layers per geological province (Rock ordinal order). Stone stays common so vanilla ores keep their hosts. */
    private static final BlockState[][] PROVINCE_LAYERS = {
            {STONE, STONE, ANDESITE, STONE, DIORITE, TUFF, STONE, GRANITE, CALCITE, ANDESITE},  // MIXED: worlds from before provinces
            {DEEPSLATE, DEEPSLATE, BASALT, TUFF, DEEPSLATE, Blocks.SMOOTH_BASALT.defaultBlockState()}, // OCEANIC
            {GRANITE, GRANITE, STONE, DIORITE, GRANITE, STONE, STONE},                              // CRATON
            {DEEPSLATE, STONE, CALCITE, TUFF, DEEPSLATE, STONE, ANDESITE},                          // OROGEN
            {ANDESITE, ANDESITE, TUFF, STONE, BASALT, DIORITE, STONE},                              // ARC
            {SANDSTONE, STONE, CALCITE, SANDSTONE, STONE, Blocks.SMOOTH_SANDSTONE.defaultBlockState(), STONE}}; // BASIN
    /** Format 137: basin beds without sandstone; yellow bands across every hillside and cliff looked odd in game (the user). Same length, so calcite keeps its beds. */
    private static final BlockState[] STONE_BASIN_LAYERS = {STONE, STONE, CALCITE, STONE, STONE, STONE, STONE};
    private static final BlockState[] ARID_LAYERS = {
            Blocks.TERRACOTTA.defaultBlockState(), Blocks.DYED_TERRACOTTA.orange().defaultBlockState(), Blocks.DYED_TERRACOTTA.yellow().defaultBlockState(),
            Blocks.TERRACOTTA.defaultBlockState(), Blocks.DYED_TERRACOTTA.red().defaultBlockState(), Blocks.DYED_TERRACOTTA.white().defaultBlockState(),
            Blocks.DYED_TERRACOTTA.brown().defaultBlockState(), Blocks.DYED_TERRACOTTA.lightGray().defaultBlockState(), Blocks.SANDSTONE.defaultBlockState()};
    static final int ARID_DEPTH = 48;  // terracotta bands only near the surface, so ores still have stone deeper down
    static final int CLIFF_STEP = 4;   // blocks up in one step that make bare rock
    static final float SNOW_SLOPE = 0.8f, SNOW_SHADE = 1.2f, SNOW_PATCH = 1.0f, SNOW_SCOUR = 0.5f; // see snowStays
    private static final BlockState[] VOLCANIC_LAYERS = {
            Blocks.BASALT.defaultBlockState(), Blocks.TUFF.defaultBlockState(), Blocks.ANDESITE.defaultBlockState(), Blocks.BASALT.defaultBlockState(),
            Blocks.BLACKSTONE.defaultBlockState(), Blocks.TUFF.defaultBlockState(), Blocks.SMOOTH_BASALT.defaultBlockState()};
    static final int VOLCANIC_DEPTH = 40; // lava flows and ash layered over the bedrock below

    private static final Surface GRASS = new Surface(Blocks.GRASS_BLOCK.defaultBlockState(), Blocks.DIRT.defaultBlockState(), false),
            SNOWY_GRASS = new Surface(Blocks.GRASS_BLOCK.defaultBlockState().setValue(SnowyBlock.SNOWY, true), Blocks.DIRT.defaultBlockState(), true),
            PODZOL = new Surface(Blocks.PODZOL.defaultBlockState(), Blocks.DIRT.defaultBlockState(), false),
            SAND = new Surface(Blocks.SAND.defaultBlockState(), Blocks.SANDSTONE.defaultBlockState(), false),
            BEACH = new Surface(Blocks.SAND.defaultBlockState(), Blocks.SAND.defaultBlockState(), false),
            GRAVEL = new Surface(Blocks.GRAVEL.defaultBlockState(), Blocks.GRAVEL.defaultBlockState(), false),
            SPRING = new Surface(Blocks.SOUL_SAND.defaultBlockState(), Blocks.CALCITE.defaultBlockState(), false),
            SINTER = new Surface(Blocks.DYED_TERRACOTTA.white().defaultBlockState(), Blocks.CALCITE.defaultBlockState(), false),
            SINTER_STAINED = new Surface(Blocks.DYED_TERRACOTTA.orange().defaultBlockState(), Blocks.CALCITE.defaultBlockState(), false), // bacterial mats
            RED_SAND = new Surface(Blocks.RED_SAND.defaultBlockState(), Blocks.RED_SANDSTONE.defaultBlockState(), false),
            COARSE = new Surface(Blocks.COARSE_DIRT.defaultBlockState(), Blocks.DIRT.defaultBlockState(), false),
            SAND_BANK = new Surface(Blocks.SAND.defaultBlockState(), Blocks.SAND.defaultBlockState(), false),
            SALT = new Surface(Blocks.CALCITE.defaultBlockState(), Blocks.SANDSTONE.defaultBlockState(), false), // a white salt crust
            MUD = new Surface(Blocks.MUD.defaultBlockState(), Blocks.MUD.defaultBlockState(), false),
            CLAY = new Surface(Blocks.CLAY.defaultBlockState(), Blocks.DIRT.defaultBlockState(), false),
            SNOW_PACK = new Surface(Blocks.SNOW_BLOCK.defaultBlockState(), Blocks.PACKED_ICE.defaultBlockState(), false),
            ROCK = new Surface(null, null, false),
            ASH = new Surface(Blocks.TUFF.defaultBlockState(), Blocks.TUFF.defaultBlockState(), false), // fresh ash fall (format 86): no soil yet
            CHIMNEY_CAP = new Surface(Blocks.ANDESITE.defaultBlockState(), Blocks.TUFF.defaultBlockState(), false), // a fairy chimney's hard cap (format 90)
            TRAVERTINE = new Surface(Blocks.CALCITE.defaultBlockState(), Blocks.CALCITE.defaultBlockState(), false), // a hot spring's terraces (format 91)
            SCREE_STONE = new Surface(Blocks.COBBLESTONE.defaultBlockState(), Blocks.GRAVEL.defaultBlockState(), false),
            MAGMA_PATCH = new Surface(Blocks.MAGMA_BLOCK.defaultBlockState(), null, false), // hot rock breaking through an active volcano's ground (format 58)
            GOSSAN = new Surface(Blocks.DYED_TERRACOTTA.orange().defaultBlockState(), Blocks.DYED_TERRACOTTA.brown().defaultBlockState(), false), // rusted sulphides over a porphyry (format 92)
            RED_SOIL = new Surface(Blocks.DYED_TERRACOTTA.red().defaultBlockState(), Blocks.DYED_TERRACOTTA.red().defaultBlockState(), false), // weathered iron bed (format 92)
            BLUE_GROUND = new Surface(Blocks.CLAY.defaultBlockState(), Blocks.TUFF.defaultBlockState(), false); // kimberlite weathered to clay (format 92)
    /** Format 92: each Deposits.Ore's block in stone and in deepslate; NONE is never placed. */
    private static final BlockState[][] ORE_BLOCKS = {
            {STONE, STONE},
            {Blocks.COPPER_ORE.defaultBlockState(), Blocks.DEEPSLATE_COPPER_ORE.defaultBlockState()},
            {Blocks.GOLD_ORE.defaultBlockState(), Blocks.DEEPSLATE_GOLD_ORE.defaultBlockState()},
            {Blocks.IRON_ORE.defaultBlockState(), Blocks.DEEPSLATE_IRON_ORE.defaultBlockState()},
            {Blocks.COAL_ORE.defaultBlockState(), Blocks.DEEPSLATE_COAL_ORE.defaultBlockState()},
            {Blocks.DIAMOND_ORE.defaultBlockState(), Blocks.DEEPSLATE_DIAMOND_ORE.defaultBlockState()},
            {Blocks.LAPIS_ORE.defaultBlockState(), Blocks.DEEPSLATE_LAPIS_ORE.defaultBlockState()},
            {Blocks.REDSTONE_ORE.defaultBlockState(), Blocks.DEEPSLATE_REDSTONE_ORE.defaultBlockState()},
            {TUFF, TUFF},           // kimberlite's blue ground
            {CALCITE, CALCITE},     // a vein's quartz
            {STONE, STONE}};        // zinc: only Create's stained rock (format 169), never placed as ore
    /** Format 92: vanilla's ores, of which only ORE_KEEP stay outside the deposits; emerald is mountain-only already. */
    private static final java.util.Set<net.minecraft.world.level.block.Block> THINNED = new java.util.HashSet<>();
    static {
        for (BlockState[] o : ORE_BLOCKS) if (o[0] != STONE && o[0] != TUFF && o[0] != CALCITE) { THINNED.add(o[0].getBlock()); THINNED.add(o[1].getBlock()); }
    }
    static final float ORE_KEEP = 0.35f;

    private final PlanetSettings planet;
    // Carves for us: a ravine draws a random number per block of the generator's height, and this one's 384 instead of our own
    // keeps ravines where Fabric worlds have always had them
    private final NoiseBasedChunkGenerator carver;
    private volatile Caves caves;           // noise caves for the world's RandomState below (format 59)
    private volatile RandomState cavesFor;

    public TectonicChunkGenerator(BiomeSource biomes, Holder<NoiseGeneratorSettings> settings, PlanetSettings planet) {
        super(biomes, settings);
        this.planet = planet;
        this.carver = new NoiseBasedChunkGenerator(biomes, settings);
        generationSettingsGetter = this::decoration; // made writable in realtectonics.classtweaker
        // vanilla's own list, but of our decoration: a feature not in it (our copies of WWOO's marker disks) crashes the chunk
        featuresPerStep = com.google.common.base.Suppliers.memoize(() -> net.minecraft.world.level.biome.FeatureSorter.buildFeaturesPerStep(
                List.copyOf(biomes.possibleBiomes()), b -> decoration(b).features(), true));
    }

    /**
     * Each biome's features without William Wythers' Overhauled Overworld's ground disks and extra ores: 30-256 disks a
     * chunk, each testing ~2,000 blocks and their neighbours to find slopes to paint stone, scree or snow on (half the
     * generation time on our land), and 50-100 ore veins a chunk in windswept and volcanic country. Our columns already
     * lay rock on steep slopes, scree and snow from the planet, and our deposits put the ores where the geology did.
     * Nor its other ground repainting (`wythers:terrain/...`), made for its own terrain, which ours replaces: its
     * windswept hills are volcanic, resurfaced with mud, deepslate and basalt cliffs wherever the biome is (a player
     * found mud on dry hills at 2,600 m, x 7683 z -1608), and its badlands crusts, snow and scree spreads, salt lakes and
     * tepuis are stamps where the planet has its own. WWOO's trees (but its mesa pines), plants (but its badlands berries), rocks and decor stay.
     * Only the per-chunk lookup changes: the step indices, so other features' seeds, stay.
     */
    private BiomeGenerationSettings decoration(Holder<net.minecraft.world.level.biome.Biome> biome) {
        return decoration.computeIfAbsent(biome, b -> {
            BiomeGenerationSettings s = b.value().getGenerationSettings();
            BiomeGenerationSettings.PlainBuilder out = new BiomeGenerationSettings.PlainBuilder();
            s.getCarvers().forEach(out::addCarver);
            List<net.minecraft.core.HolderSet<PlacedFeature>> steps = s.features();
            for (int step = 0; step < steps.size(); step++)
                for (Holder<PlacedFeature> f : steps.get(step)) if (!groundDisk(f)) out.addFeature(step, regionMarker(f) ? MARKERS.computeIfAbsent(f, TectonicChunkGenerator::cornerDisk) : f);
            return out.build();
        });
    }

    // Per generator, so per world: NeoForge's holders are equal by name, and a static map gave the second world opened in one
    // game the first one's features, which its own list doesn't know: its new chunks failed and the server hung on them.
    private final Map<Holder<net.minecraft.world.level.biome.Biome>, BiomeGenerationSettings> decoration = new ConcurrentHashMap<>();

    /**
     * WWOO 2.7's region markers: each biome's `placer/` disks swap the bedrock (and the two layers over it) for a block that
     * tells its trees which kind of forest stands here, and most of its trees grow only over their own. Left out with the
     * other disks, its jungles had no tree at all. The floor is put back once the chunk is planted (`restoreFloor`).
     * Not its bedrock sealer, nor the `_deep` ones, which lay moss and dripstone in caves.
     */
    private static boolean regionMarker(Holder<PlacedFeature> f) {
        return f.unwrapKey().map(k -> k.identifier().getNamespace().equals("wythers") && k.identifier().getPath().startsWith("placer/")
                && !k.identifier().getPath().endsWith("_deep") && !k.identifier().getPath().endsWith("bedrock_sealer")).orElse(false);
    }

    /**
     * A marker's disk once, on the chunk's corner, instead of 60 times all over the chunk: the corner is where the trees look
     * for it (their height_range comes before in_square), and the 60 cost a sixth to a quarter of the generation speed.
     */
    private static Holder<PlacedFeature> cornerDisk(Holder<PlacedFeature> f) {
        return Holder.direct(new PlacedFeature(f.value().feature(), f.value().placement().stream()
                .filter(p -> !(p instanceof net.minecraft.world.level.levelgen.placement.CountPlacement) && !(p instanceof net.minecraft.world.level.levelgen.placement.InSquarePlacement)).toList()));
    }

    private static final Map<Holder<PlacedFeature>, Holder<PlacedFeature>> MARKERS = new ConcurrentHashMap<>(); // one for all the biomes sharing it

    private static volatile boolean markers; // whether any biome here has them

    private static final java.util.Set<net.minecraft.world.level.block.Block> UPPER_MARKERS = java.util.Set.of(Blocks.MOSS_BLOCK, Blocks.DRIPSTONE_BLOCK, Blocks.SCULK, Blocks.CONCRETE.black());
    private static final int MARKER_REACH = 7; // blocks the markers' disks reach round the chunk's corner

    /**
     * No moss marker under sparse jungle: lush caves lay it, and with it WWOO grows the full rainforest. Its lush caves are
     * patches; ours lie under all the wet tropics, so sparse jungle stood as dense as jungle (15 -> 245 logs a chunk).
     * Its trees ask only the chunk's corner, and the moss doesn't take on concrete; `restoreFloor` removes it.
     */
    private static void keepSparse(WorldGenLevel level, ChunkAccess chunk) {
        int x = chunk.getPos().getMinBlockX(), z = chunk.getPos().getMinBlockZ();
        BlockPos middle = new BlockPos(x + 8, level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x + 8, z + 8), z + 8);
        if (level.getBiome(middle).is(net.minecraft.world.level.biome.Biomes.SPARSE_JUNGLE))
            level.setBlock(new BlockPos(x, chunk.getMinY() + 1, z), Blocks.CONCRETE.black().defaultBlockState(), 2);
    }

    /** Bedrock again where the region markers lay, or the world's floor would be wood, with the void under it. */
    private static void restoreFloor(WorldGenLevel level, ChunkAccess chunk) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ(), y = chunk.getMinY();
        for (int z = z0 - MARKER_REACH; z <= z0 + MARKER_REACH; z++)
            for (int x = x0 - MARKER_REACH; x <= x0 + MARKER_REACH; x++) {
                if (!level.getBlockState(pos.set(x, y, z)).is(Blocks.BEDROCK)) level.setBlock(pos, BEDROCK, 2);
                for (int up = 1; up <= 2; up++)
                    if (UPPER_MARKERS.contains(level.getBlockState(pos.set(x, y + up, z)).getBlock())) level.setBlock(pos, DEEPSLATE, 2);
            }
    }

    private static boolean groundDisk(Holder<PlacedFeature> f) {
        if (regionMarker(f)) {
            markers = true;
            return false;
        }
        Feature<?> type = f.value().feature().value().feature();
        return f.unwrapKey().map(k -> k.identifier().getNamespace().equals("wythers")
                && (type == Feature.DISK || type == Feature.ORE || type == Feature.SCATTERED_ORE || k.identifier().getPath().startsWith("terrain/")
                || k.identifier().getPath().startsWith("farm/") // crops and hay for fields its disks would have laid
                || LEFT_OUT.contains(k.identifier().getPath()))).orElse(false);
    }

    // WWOO's pines on its own badlands' mesa tops, placed wherever the ground stands 100-150 blocks up: on our terrain that
    // is any badlands plain at 1,000-1,700 m, and they grew there as a dense forest on the red sand (x 4419 z -1802).
    // Its badlands berries: ripe sweet berry bushes in patches on bare red sand, half its tries (the rest on grass, which
    // its badlands had and ours don't); thickets of berries on desert sand (x 2977 z -2542).
    // Its banyans where jungle meets dark forest: they reach two chunks away, an error in the log each time (hundreds).
    private static final java.util.Set<String> LEFT_OUT = java.util.Set.of("vegetation/local/trees/pine_mesa",
            "vegetation/local/patch/berries_badlands", "vegetation/local/trees/dark_jungle");

    public PlanetSettings planet() {
        return planet;
    }

    public TectonicChunkGenerator withPlanet(PlanetSettings planet) {
        return new TectonicChunkGenerator(getBiomeSource(), generatorSettings(), planet);
    }

    @Override
    protected MapCodec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    @Override
    public int getMinY() {
        return Terrain.MIN_Y;
    }

    @Override
    public int getGenDepth() {
        return Terrain.MAX_Y - Terrain.MIN_Y + 1;
    }

    @Override
    public int getSeaLevel() {
        return Terrain.SEA_Y;
    }

    /**
     * Where the noise step runs. Minecraft calls it from its single worldgen mailbox, one chunk at a time, and vanilla's
     * own noise hands its work to a pool; done in place, ours held every chunk's steps behind it, and the workers sat
     * idle three quarters of the time (JFR: ~47% CPU on 12 cores). Plain threads: the terrain tiles wait on futures, which
     * deadlocked on a ForkJoin pool (a jshell timing on the common pool hung). The blocks don't depend on the thread.
     */
    private static final java.util.concurrent.ExecutorService FILL = java.util.concurrent.Executors.newFixedThreadPool(
            Math.max(1, Runtime.getRuntime().availableProcessors() - 1), r -> {
                Thread t = new Thread(r, "Tectonic chunk fill");
                t.setPriority(Thread.NORM_PRIORITY - 1); // below the render and server threads, as the tile pool is (see Terrain.TILE_POOL)
                t.setDaemon(true);
                return t;
            });

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState random, StructureManager structures, ChunkAccess chunk) {
        int r = WATER_REACH, w = 16 + 2 * r; // the widest the fill looks (caveCeilings)
        return RealTectonics.terrain().tilesReady(chunk.getPos().getMinBlockX() - r, chunk.getPos().getMinBlockZ() - r, w, w)
                .thenApplyAsync(v -> fill(random, structures, chunk), FILL);
    }

    private ChunkAccess fill(RandomState random, StructureManager structures, ChunkAccess chunk) {
        int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ(), minY = chunk.getMinY();
        Filled filled = filled(chunk, structures);
        FILLED.put(chunk, filled);
        Terrain.Column[] cols = filled.cols;
        int[] ceilings = filled.ceilings;
        int minSection = chunk.getMinSectionY();

        Heightmap oceanFloor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
        Heightmap worldSurface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        Caves.Field caveField = null;
        if (RealTectonics.terrain().noiseCaves) {
            int highest = minY;
            for (Terrain.Column c : cols) highest = Math.max(highest, c.ground());
            caveField = caves(random).new Field(x0, z0, minY, highest);
        }
        for (int lz = 0; lz < 16; lz++)
            for (int lx = 0; lx < 16; lx++) {
                int i = lx + 1 + (lz + 1) * 18;
                Terrain.Column c = cols[i];
                // Steepness of the land surface: a neighbour under water counts at its water level, so a bank beside a
                // deep riverbed is not mistaken for a cliff.
                int slope = Math.max(Math.max(Math.abs(c.ground() - landTop(cols[i - 1])), Math.abs(c.ground() - landTop(cols[i + 1]))),
                        Math.max(Math.abs(c.ground() - landTop(cols[i - 18])), Math.abs(c.ground() - landTop(cols[i + 18]))));
                boolean wet = c.water() >= c.ground(), hot = c.lava() != Terrain.Column.NO_WATER, glacier = c.ice() != Terrain.Column.NO_WATER;
                // Which way the ground faces: rising toward the south means a north face, shaded, where snow lasts.
                boolean shaded = landTop(cols[i + 18]) > landTop(cols[i - 18]);
                Surface s = glacier ? GRAVEL : surface(c, slope, wet);
                // From format 125 a wet-tropics bank is mud only where it lies level with the water beside it: a bank standing a block
                // over the river is dry ground, and its mud stood as a dark rim along every jungle river (x 12168 z -1225).
                if (s == MUD && c.cover() == Terrain.Cover.BANK && !wet && RealTectonics.terrain().wetMudOnly && !levelWithWater(cols, i, c.ground()))
                    s = c.biome() == Biome.MANGROVE ? MUD : GRASS; // the jungle floor's grass to the edge (the plain-land surface made it beach sand near the sea); mangrove ground is mud anyway
                // Gameplay over realism (format 47): beds, bars, fans, moraines and scree lose their gray gravel patches.
                // From format 53 the land ones get the biome's own ground, as if no gravel lay there, not coarse dirt.
                if (!glacier && s == GRAVEL && RealTectonics.terrain().noGravel) s = wet ? BEACH : scree(c, slope) ? ROCK
                        : RealTectonics.terrain().plainGround ? surface(new Terrain.Column(c.ground(), c.water(), c.lava(), c.ice(), c.biome(), c.fold(),
                                c.volcanic(), c.rock(), Terrain.Cover.NONE), slope, wet) : COARSE;
                if (!glacier && !wet && RealTectonics.terrain().gentleShores) s = dryEdge(s, c, x0 + lx, z0 + lz);
                if (!glacier && !wet && !hot && c.volcanic() && RealTectonics.terrain().magmaPatch(x0 + lx, z0 + lz)) s = MAGMA_PATCH;
                if (!glacier && !wet) s = moddedGround(chunk, s, c, x0 + lx, z0 + lz);
                Deposits.Lode lode = geothermal(c) ? null : RealTectonics.terrain().lode(x0 + lx, z0 + lz, c);
                if (lode != null && !glacier && !wet) s = switch (Deposits.sign(lode, c.ground(), layerHash(c, c.ground()))) { // what a prospector looks for
                    case GOSSAN -> GOSSAN;
                    case RED_SOIL -> RED_SOIL;
                    case BLUE_GROUND -> BLUE_GROUND;
                    case NONE -> s;
                };
                if (!glacier && !wet && !scree(c, slope) && alpine(c.biome()) && !snowStays(slope, shaded, RealTectonics.terrain().patch(x0 + lx, z0 + lz)))
                    s = ROCK; // steep faces, ridges and wind-scoured patches stand bare above the snow
                if (geothermal(c)) s = surface(c, slope, wet);
                Terrain terrain = RealTectonics.terrain();
                boolean frozen = !geothermal(c) && frozen(terrain, c, x0 + lx, z0 + lz);
                boolean firn = glacier && terrain.firn && c.cover() != Terrain.Cover.BARE_ICE && c.cover() != Terrain.Cover.MORAINE;
                // Snow lies wherever the planet's climate is below freezing, except on bare rock and warm ground.
                boolean snowLayer = terrain.snowLine
                        ? !wet && !hot && !glacier && s.top != null && !warmGround(s) && terrain.snowTemperature(x0 + lx, z0 + lz, c.ground()) < 0
                        : s.snowLayer;
                if (terrain.snowLine && s.top != null && s.top.hasProperty(SnowyBlock.SNOWY))
                    s = new Surface(s.top.setValue(SnowyBlock.SNOWY, snowLayer), s.filler, snowLayer);
                BlockState[] mark = wet || glacier || s.filler == null ? null : wwooMarks(chunk, s, c, x0 + lx, z0 + lz);
                // Snow, ice or a structure's foundation can lift the top past the build limit: never write above it.
                int top = Math.min(wet ? c.water() : hot ? c.lava() : glacier ? c.ice() : c.ground() + (snowLayer ? 1 : 0), chunk.getMaxY());

                // Caves keep a roof under water, lava and ice, here or beside; elsewhere entrances may open at the surface.
                boolean held = wet || hot || glacier;
                for (int n : new int[]{i - 1, i + 1, i - 18, i + 18})
                    held |= cols[n].water() >= cols[n].ground() || cols[n].lava() != Terrain.Column.NO_WATER || cols[n].ice() != Terrain.Column.NO_WATER;
                int caveTop = caveField == null ? Integer.MIN_VALUE : c.ground() - (held ? Caves.ROOF : 0), solidTop = minY;
                if (ceilings != null) caveTop = Math.min(caveTop, ceilings[lx + lz * 16]);
                // From format 72 no pillars where the cave is open straight up to the sky: vanilla's stand in closed caverns,
                // but where an entrance opened a cavern from above they rose from the pit, cut off flat where the entrance
                // layer began (the user: "there is this kind of pillars in caves"). Pillars under the pit's rim stay.
                int open = Integer.MAX_VALUE; // lowest y of the cave open straight up from here
                if (terrain.openCaves && caveTop == c.ground())
                    for (int y = caveTop; y > minY + Caves.FLOOR && caveField.air(lx, y, lz, c.ground() - y, false); y--) open = y;
                CreateRocks create = createRocks();
                BlockState solidState = BEDROCK;
                LevelChunkSection section = null;
                int sectionIndex = -1;
                for (int y = minY; y <= top; y++) {
                    BlockState state = y == minY ? BEDROCK
                            : y < c.ground() - 5 ? rock(c, y)
                            : y < c.ground() ? marked(mark, c.ground() - y, y < c.ground() - 4 || s.filler == null ? rock(c, y) : s.filler)
                            : y == c.ground() ? (hot ? MAGMA : s.top == null ? rock(c, y) : s.top)
                            : wet ? (frozen && y == c.water() ? ICE : WATER)
                            : hot ? LAVA
                            : glacier ? (y == c.ice() && c.cover() == Terrain.Cover.MORAINE
                                    ? terrain.raggedMoraine ? MORAINES[(int) (oreHash(x0 + lx, y, z0 + lz) * MORAINES.length)] : MORAINE
                                    : firn && c.ice() - y < FIRN_DEPTH ? SNOW_BLOCK // above the snow line (no bare ice, no rubble): last winters' snow
                                    : c.ice() - y >= BLUE_ICE_DEPTH || y == c.ice() && c.cover() == Terrain.Cover.BARE_ICE ? BLUE_ICE : PACKED_ICE)
                            : SNOW;
                    if (lode != null && y > minY && (y < c.ground() - 4 || y >= c.ground() - 1 && y <= c.ground())) { // ore in the rock, gold in a river's bed
                        Deposits.Ore o = Deposits.ore(lode, y, c.ground(), layerHash(c, y), oreHash(x0 + lx, y, z0 + lz));
                        if (create != null && (o == Deposits.Ore.NONE || o == Deposits.Ore.QUARTZ)) state = create.stained(Deposits.stain(lode, y, c.ground(), layerHash(c, y)), state);
                        else if (o != Deposits.Ore.NONE) state = ORE_BLOCKS[o.ordinal()][y < 0 || state == DEEPSLATE ? 1 : 0];
                    }
                    if (y <= caveTop && y > minY + Caves.FLOOR && caveField.air(lx, y, lz, c.ground() - y, y < open)) state = y < Caves.LAVA_BELOW ? LAVA : AIR;
                    else if (y <= c.ground()) {
                        solidTop = y;
                        solidState = state;
                    } else if (state == SNOW && solidTop < c.ground()) state = AIR; // no snow over a cave's open mouth
                    int index = (y >> 4) - minSection; // chunk.getSectionIndex, without asking the chunk for its floor every block
                    if (index != sectionIndex) {
                        section = chunk.getSection(index);
                        sectionIndex = index;
                    }
                    if (state != AIR) section.setBlockState(lx, y & 15, lz, state, false); // the sections start as air
                }
                if (s == SPRING) chunk.markPosForPostProcessing(new BlockPos(x0 + lx, c.ground(), z0 + lz)); // soul sand laid by the terrain bubbles only once it is updated
                if (s.top != null && s.top.hasBlockEntity()) { // potent sulfur: the block entity is made from this when the chunk is finished
                    var tag = new net.minecraft.nbt.CompoundTag();
                    tag.putString("id", "DUMMY");
                    tag.putInt("x", x0 + lx);
                    tag.putInt("y", c.ground());
                    tag.putInt("z", z0 + lz);
                    chunk.setBlockEntityNbt(tag);
                }
                if (wet && c.cover() == Terrain.Cover.CENOTE) hangVines(chunk, cols, i, c, x0 + lx, z0 + lz, lx, lz);
                // Where a river steps down a block, let the edge water flow when the chunk loads: rapids, not a frozen wall.
                // From format 54 only falls of two or more: over a one-block step the water spreads as a sheet on the water below,
                // and at each inner corner of a diagonal step, between two sources, Minecraft makes it a new source that spreads on.
                if (wet && lowestNeighbourTop(cols, i) < c.water() - (RealTectonics.terrain().stillSteps ? 1 : 0))
                    chunk.markPosForPostProcessing(new BlockPos(x0 + lx, c.water(), z0 + lz));
                BlockState surfaceBlock = s.top == null ? rock(c, c.ground()) : s.top;
                if (solidTop < c.ground() && !held) { // a cave opens at the surface here: the highest solid block is lower down
                    oceanFloor.update(lx, solidTop, lz, solidState);
                    worldSurface.update(lx, solidTop, lz, solidState);
                    continue;
                }
                oceanFloor.update(lx, glacier ? c.ice() : c.ground(), lz, glacier ? PACKED_ICE : surfaceBlock);
                worldSurface.update(lx, top, lz, top == c.ground() ? surfaceBlock : wet ? WATER : hot ? LAVA : glacier ? PACKED_ICE : SNOW);
            }
        if (RealTectonics.terrain().fitStructures) fitStructures(chunk, structures, cols, oceanFloor, worldSurface);
        return chunk;
    }

    /**
     * Format 144: caves behind waterfall curtains (`Terrain.alcove`), carved here, after the caves are sealed from water: a column holds no air under rock. Only
     * under river water over the sea, where a pool above a lip can be; ALCOVE_ROOF blocks of rock stay under its water.
     */
    private static void alcoves(ChunkAccess chunk, Terrain.Column[] cols) {
        Terrain terrain = RealTectonics.terrain();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        for (int lz = 0; lz < 16; lz++)
            for (int lx = 0; lx < 16; lx++) {
                Terrain.Column c = cols[lx + 1 + (lz + 1) * 18];
                if (c.water() == Terrain.Column.NO_WATER || c.water() <= c.ground() || c.water() < Terrain.SEA_Y) continue;
                int a = terrain.alcove(x0 + lx, z0 + lz);
                if (a == 0) continue;
                int bottom = Math.floorDiv(a, 16), top = Math.min(bottom + Math.floorMod(a, 16) - 1, c.ground() - Terrain.ALCOVE_ROOF);
                if (top < bottom + 2) continue; // too low to walk into under the pool above
                for (int y = bottom; y <= top; y++) chunk.setBlockState(at.set(x0 + lx, y, z0 + lz), AIR);
                // the roof is the column's rock: the riverbed's sand or gravel fell in, and the pool above after it
                for (int y = top + 1; y <= top + Terrain.ALCOVE_ROOF; y++) chunk.setBlockState(at.set(x0 + lx, y, z0 + lz), rock(c, y));
            }
    }

    static final double SATURATED = 0.4583; // vanilla's density away from any surface: squeeze(1) = 1/2 - 1/24, all a structure's beard must beat

    /**
     * Format 139: vanilla's beardifier in 3D away from the ground. Vanilla's density saturates a few blocks from a
     * surface, so a structure's beard clears an ancient city's pieces deep in rock and wraps a trial chamber or a
     * stronghold in rock out in open water; `beardify` only moves the ground within BEARD_REACH of the surface, and
     * cities stood half buried, chambers bare in the deep oceans' water. Near the ground `beardify` still decides.
     */
    private static void fitStructures(ChunkAccess chunk, StructureManager structures, Terrain.Column[] cols, Heightmap oceanFloor, Heightmap worldSurface) {
        ChunkPos pos = chunk.getPos();
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (StructureStart s : structures.startsForStructure(pos, st -> st.terrainAdaptation() != TerrainAdjustment.NONE))
            for (StructurePiece p : s.getPieces())
                if (p.isCloseToChunk(pos, 12)) { // the beard reaches 12 blocks round a piece
                    lo = Math.min(lo, p.getBoundingBox().minY() - 12);
                    hi = Math.max(hi, p.getBoundingBox().maxY() + 12);
                }
        if (lo > hi) return;
        lo = Math.max(lo, chunk.getMinY() + 1); // never the bedrock floor
        hi = Math.min(hi, chunk.getMaxY());
        Beardifier beard = Beardifier.forStructuresInChunk(structures, pos);
        boolean[] near = nearPieces(beard, pos.getMinBlockX() - 1, pos.getMinBlockZ() - 1);
        Probe probe = new Probe();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int lz = 0; lz < 16; lz++)
            for (int lx = 0; lx < 16; lx++) {
                if (!near[lx + 1 + (lz + 1) * 18]) continue;
                Terrain.Column c = cols[lx + 1 + (lz + 1) * 18];
                probe.x = pos.getMinBlockX() + lx;
                probe.z = pos.getMinBlockZ() + lz;
                for (int y = lo; y <= hi; y++) {
                    if (Math.abs(y - c.ground()) <= BEARD_REACH) continue;
                    BlockState b = chunk.getBlockState(at.set(probe.x, y, probe.z));
                    boolean solid = !b.isAir() && b.getFluidState().isEmpty();
                    double d = (solid ? SATURATED : -SATURATED) + beard.compute(probe.at(y));
                    if (solid && d < 0) chunk.setBlockState(at, AIR);
                    else if (!solid && d > 0) {
                        BlockState rock = rock(c, y);
                        chunk.setBlockState(at, rock);
                        oceanFloor.update(lx, y, lz, rock);
                        worldSurface.update(lx, y, lz, rock);
                    }
                }
            }
    }

    @Override
    public void createStructures(RegistryAccess registries, ChunkGeneratorStructureState state, StructureManager structures, ChunkAccess chunk,
                                 StructureTemplateManager templates, ResourceKey<Level> dimension) {
        super.createStructures(registries, state, structures, chunk, templates, dimension);
        if (RealTectonics.terrain().fitStructures) for (StructureStart s : chunk.getAllStarts().values()) settle(s);
    }

    static final int MONUMENT_BASE = 39; // y of a monument's floor, where vanilla builds it (OceanMonumentPieces) over its sea floor at ~30-45
    static final int MONUMENT_WIDTH = 58; // blocks across a monument, both ways
    static final int BURIAL = 6;         // blocks of rock a stronghold or trial chamber keeps over it under the lowest floor round it

    /**
     * Format 139: the y of a monument's floor with its corner at x z (`mixin/MonumentFloorMixin`, so on every rebuild
     * after a load too: vanilla rebuilds monuments from their corner). Vanilla builds it at y 39 over its sea floor at
     * ~30-45; ours lies 60-70 blocks deeper in the deep oceans (seed 777: median y -27), and the monument stood on
     * prismarine stilts. Now on the floor under its middle (the median of 9 points; its rooms clear their own water).
     */
    public static int monumentBase(int x, int z) {
        Terrain t = RealTectonics.terrainOrNull();
        if (t == null || !t.fitStructures) return MONUMENT_BASE;
        int[] floor = new int[9];
        for (int i = 0; i < 9; i++) floor[i] = t.column(x + (MONUMENT_WIDTH - 1) * (i % 3) / 2, z + (MONUMENT_WIDTH - 1) * (i / 3) / 2).ground();
        java.util.Arrays.sort(floor);
        return Math.max(Terrain.MIN_Y + 2, Math.min(MONUMENT_BASE, floor[4] + 1));
    }

    /**
     * Format 139: strongholds and trial chambers are built for vanilla's ground, and stood in the open water of our deep
     * oceans (sea floors median y -27 on seed 777, vanilla's ~30-45). They go down until they lie under the lowest floor
     * round them, as far as the bedrock allows (the rest wrapped in rock by `fitStructures`). Before anything reads the
     * start's cached box.
     */
    private static void settle(StructureStart start) {
        StructureType<?> type = start.getStructure().type();
        if (type != StructureType.STRONGHOLD && start.getStructure().terrainAdaptation() != TerrainAdjustment.ENCAPSULATE) return;
        BoundingBox box = BoundingBox.encapsulatingBoxes(start.getPieces().stream().map(StructurePiece::getBoundingBox).toList()).orElse(null);
        if (box == null) return;
        Terrain t = RealTectonics.terrain();
        int lowest = Integer.MAX_VALUE;
        for (int i = 0; i < 9; i++) lowest = Math.min(lowest, t.column(box.minX() + (box.getXSpan() - 1) * (i % 3) / 2, box.minZ() + (box.getZSpan() - 1) * (i / 3) / 2).ground());
        int dy = lowest - BURIAL - box.maxY();
        int shift = Math.min(0, Math.max(dy, Terrain.MIN_Y + 2 - box.minY())); // only down, never into the bedrock
        if (shift == 0) return;
        for (StructurePiece p : start.getPieces()) {
            p.move(0, shift, 0);
            if (p instanceof PoolElementStructurePiece pool) // jigsaw junctions shape the beard: they go down with their pieces
                pool.getJunctions().replaceAll(j -> new JigsawJunction(j.getSourceX(), j.getSourceGroundY() + shift, j.getSourceZ(), j.getDeltaY(), j.getDestProjection()));
        }
    }

    /**
     * The chunk's columns plus a one-block border, so edge columns see their neighbours. Index lx + 1 + (lz + 1) * 18.
     * Ground near village houses and other jigsaw pieces is eased onto them, as vanilla's noise does.
     */
    private static Terrain.Column[] columns(ChunkAccess chunk, StructureManager structures) {
        Terrain terrain = RealTectonics.terrain();
        Beardifier beard = Beardifier.forStructuresInChunk(structures, chunk.getPos());
        int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        Terrain.Column[] cols = new Terrain.Column[18 * 18], relaxed = terrain.relaxedColumns(x0 - 1, z0 - 1, 18, 18);
        if (beard == Beardifier.EMPTY) return relaxed; // no structure here, as in most chunks: the ground stands as it is
        Probe probe = new Probe();
        boolean[] near = nearPieces(beard, x0 - 1, z0 - 1);
        for (int i = 0; i < cols.length; i++) cols[i] = near[i] ? beardify(relaxed[i], beard, x0 - 1 + i % 18, z0 - 1 + i / 18, probe) : relaxed[i];
        return cols;
    }

    /** Which columns of the 18 x 18 from (x0, z0) lie within the 12 blocks a beard reaches round a piece or junction: it is 0 elsewhere. */
    private static boolean[] nearPieces(Beardifier beard, int x0, int z0) {
        boolean[] near = new boolean[18 * 18];
        for (Beardifier.Rigid piece : ((com.realtectonics.mod.mixin.BeardifierAccess) beard).getPieces()) {
            BoundingBox b = piece.box();
            mark(near, b.minX() - x0, b.minZ() - z0, b.maxX() - x0, b.maxZ() - z0);
        }
        for (JigsawJunction j : ((com.realtectonics.mod.mixin.BeardifierAccess) beard).getJunctions())
            mark(near, j.getSourceX() - x0, j.getSourceZ() - z0, j.getSourceX() - x0, j.getSourceZ() - z0);
        return near;
    }

    private static void mark(boolean[] near, int x0, int z0, int x1, int z1) {
        for (int z = Math.max(0, z0 - 12); z <= Math.min(17, z1 + 12); z++)
            for (int x = Math.max(0, x0 - 12); x <= Math.min(17, x1 + 12); x++) near[x + z * 18] = true;
    }

    static final int BEARD_REACH = 24;     // blocks the ground may rise or sink under a structure
    static final double BEARD_SLOPE = 24;  // blocks per unit of density: vanilla's surface responds about this softly

    /**
     * Foundations under structures and clearance above them. The column's ground becomes a density, solid below
     * and air above, and the beardifier adds to it near each piece; the new ground is the top solid block.
     */
    private static Terrain.Column beardify(Terrain.Column c, Beardifier beard, int x, int z, Probe probe) {
        int top = c.ground() - BEARD_REACH;
        probe.x = x;
        probe.z = z;
        for (int y = c.ground() + BEARD_REACH; y > top; y--)
            if ((c.ground() + 0.5 - y) / BEARD_SLOPE + beard.compute(probe.at(y)) > 0) {
                top = y;
                break;
            }
        if (top == c.ground()) return c;
        int none = Terrain.Column.NO_WATER;
        return new Terrain.Column(top, c.water() > top ? c.water() : none, c.lava() > top ? c.lava() : none, c.ice() > top ? c.ice() : none,
                c.biome(), c.fold(), c.volcanic(), c.rock(), c.cover());
    }

    /**
     * One reusable point for the beardifier: a new one per block tested was a few percent of all the garbage while
     * chunks generate nonstop, and garbage is what stalls the game (ZGC allocation stalls).
     */
    private static final class Probe implements DensityFunction.FunctionContext {
        int x, y, z;

        Probe at(int y) {
            this.y = y;
            return this;
        }

        @Override public int blockX() { return x; }
        @Override public int blockY() { return y; }
        @Override public int blockZ() { return z; }
    }

    private static int landTop(Terrain.Column c) {
        return Math.max(c.ground(), c.water());
    }

    /** The noise caves of this world's RandomState, built on first use. */
    private Caves caves(RandomState random) {
        Caves c = caves;
        if (cavesFor != random) {
            c = new Caves(RealTectonics.registries(), random);
            caves = c;
            cavesFor = random;
        }
        return c;
    }

    private static int lowestNeighbourTop(Terrain.Column[] cols, int i) {
        int lowest = Integer.MAX_VALUE;
        for (int n : new int[]{i - 1, i + 1, i - 18, i + 18}) lowest = Math.min(lowest, Math.max(cols[n].ground(), fluid(cols[n])));
        return lowest;
    }

    /** Top water or lava block, or NO_WATER. */
    private static int fluid(Terrain.Column c) {
        return Math.max(c.water(), c.lava());
    }

    /** What the fill worked out for a chunk, kept for its carvers' step. */
    private record Filled(Terrain.Column[] cols, int[] ceilings) {}

    private static final Map<ChunkAccess, Filled> FILLED = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    private static Filled filled(ChunkAccess chunk, StructureManager structures) {
        Terrain.Column[] cols = columns(chunk, structures);
        return new Filled(cols, RealTectonics.terrain().deepCaves ? caveCeilings(chunk.getPos().getMinBlockX(), chunk.getPos().getMinBlockZ(), cols) : null);
    }

    @Override
    public void applyCarvers(WorldGenRegion region, long seed, RandomState random, BiomeManager biomes, StructureManager structures,
                             ChunkAccess chunk) {
        Filled filled = FILLED.remove(chunk);
        if (filled == null) filled = filled(chunk, structures); // the chunk came back from disk between the two steps
        Terrain.Column[] cols = filled.cols;
        if (filled.ceilings != null && chunk instanceof net.minecraft.world.level.chunk.ProtoChunk proto)
            proto.getOrCreateCarvingMask().setAdditionalMask(uncarved(chunk, cols, filled.ceilings));
        carver.applyCarvers(region, seed, random, biomes, structures, chunk);
        if (filled.ceilings == null) sealCavesFromWater(chunk, cols);
        alcoves(chunk, cols); // after the sealing, which would close a cave beside the water it is meant to open onto
        if (RealTectonics.terrain().newBiomes && sulfurRock().length > 0) lineSulfurCaves(chunk, cols, sulfurRock());
    }

    /**
     * Where the carvers may not cut: from just over each column's cave ceiling (format 98: carved tunnels stay as deep as the
     * noise caves) to one over its ground (a snow layer), and all that can touch water or lava here or beside. They used to
     * cut there and the blocks were put back after, on the one thread that runs every chunk's steps.
     */
    private static net.minecraft.world.level.chunk.CarvingMask.Mask uncarved(ChunkAccess chunk, Terrain.Column[] cols, int[] ceilings) {
        int[] from = new int[256], to = new int[256];
        for (int k = 0; k < 256; k++) {
            int i = (k & 15) + 1 + ((k >> 4) + 1) * 18, top = sealTop(chunk, cols, i), bottom = sealBottom(chunk, cols, i);
            from[k] = roofBottom(chunk, ceilings[k]);
            to[k] = cols[i].ground() + 1;
            if (top < bottom) continue;
            from[k] = Math.min(from[k], bottom);
            to[k] = Math.max(to[k], top);
        }
        return (x, y, z) -> y >= from[(x & 15) + (z & 15) * 16] && y <= to[(x & 15) + (z & 15) * 16];
    }

    private static int roofBottom(ChunkAccess chunk, int ceiling) {
        return Math.max(ceiling + 1, chunk.getMinY() + 1);
    }

    /** The highest block here that can touch water or lava in this column or beside it; with sealBottom, the span kept closed. */
    private static int sealTop(ChunkAccess chunk, Terrain.Column[] cols, int i) {
        int nearFluid = Math.max(Math.max(fluid(cols[i]), Math.max(fluid(cols[i - 1]), fluid(cols[i + 1]))),
                Math.max(fluid(cols[i - 18]), fluid(cols[i + 18])));
        return Math.min(Math.max(fluid(cols[i]), Math.min(nearFluid, cols[i].ground())), chunk.getMaxY());
    }

    private static int sealBottom(ChunkAccess chunk, Terrain.Column[] cols, int i) {
        // From format 43 only where air can touch the fluid: water and lava lie above the ground, so from the
        // lowest ground here or beside up. Caves deeper down stay, closed off and dry, instead of being filled.
        return RealTectonics.terrain().fastMath ? Math.max(chunk.getMinY() + 1, Math.min(Math.min(cols[i].ground(),
                Math.min(cols[i - 1].ground(), cols[i + 1].ground())), Math.min(cols[i - 18].ground(), cols[i + 18].ground()))) : chunk.getMinY() + 1;
    }

    /**
     * Before format 98 (from it on `uncarved` keeps the carvers out). Carvers run with no sea at all, and vanilla lets them carve water (overworld_carver_replaceables), so they
     * leave air tunnels through seas, lakes and rivers. Undo that: water goes back above the bed, rock below it
     * and beside it. Crater lava lakes get the same treatment.
     */
    private static void sealCavesFromWater(ChunkAccess chunk, Terrain.Column[] cols) {
        int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int lz = 0; lz < 16; lz++)
            for (int lx = 0; lx < 16; lx++) {
                int i = lx + 1 + (lz + 1) * 18;
                Terrain.Column c = cols[i];
                int top = sealTop(chunk, cols, i);
                for (int y = sealBottom(chunk, cols, i); y <= top; y++)
                    if (chunk.getBlockState(pos.set(x0 + lx, y, z0 + lz)).isAir())
                        chunk.setBlockState(pos, y <= c.ground() ? rock(c, y)
                                : c.lava() != Terrain.Column.NO_WATER ? LAVA
                                : frozen(RealTectonics.terrain(), c, x0 + lx, z0 + lz) && y == c.water() ? ICE : WATER);
            }
    }

    static final int WATER_ROOF = 16;   // format 98: blocks of rock kept between a cave and the bed of water, lava or ice over it
    static final int WATER_REACH = 12;  // blocks sideways from that bed over which the roof thins a block per block to Caves.ROOF, so no cave runs under a river's bank
    static final int MOUTH_REACH = 8;   // blocks round a column within which its relief is measured
    static final int MOUTH_RELIEF = 8;  // blocks of relief within MOUTH_REACH below which a cave stays roofed: mouths only in hillsides, cliffs and mountains
    /**
     * Format 98: per column of the chunk (lx + lz * 16), the highest y a cave may reach. Under water, lava and ice and
     * up to WATER_REACH blocks beside it the rock over a cave thickens to WATER_ROOF, where a cavern 5 blocks under a
     * riverbed left the river floating over it (a player's report). On gentle land caves keep a roof: vanilla's
     * entrances opened all over our wide flat lowlands, where real caves open in valley walls, cliffs and mountains.
     */
    private static int[] caveCeilings(int x0, int z0, Terrain.Column[] cols) {
        int r = WATER_REACH, w = 16 + 2 * r, m = MOUTH_REACH, rows = 16 + 2 * m;
        Terrain.Column[] near = RealTectonics.terrain().relaxedColumns(x0 - r, z0 - r, w, w);
        // Relief: the highest and lowest dry ground in the square of MOUTH_REACH round each column, rows first, then columns.
        int[] rowLo = new int[rows * 16], rowHi = new int[rows * 16];
        for (int z = 0; z < rows; z++)
            for (int lx = 0; lx < 16; lx++) {
                int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
                for (int dx = -m; dx <= m; dx++) {
                    Terrain.Column n = near[lx + r + dx + (z + r - m) * w];
                    if (n.water() >= n.ground()) continue; // banks of a river or lake are not cliffs
                    lo = Math.min(lo, n.ground());
                    hi = Math.max(hi, n.ground());
                }
                rowLo[lx + z * 16] = lo;
                rowHi[lx + z * 16] = hi;
            }
        // Under water, lava and ice: its bed less WATER_ROOF, rising a block per block away from it (rows, then columns:
        // a diamond, not a circle; ponytail: exact enough for a roof, and as cheap by the sea as inland).
        int[] rowRoof = new int[w * 16];
        for (int z = 0; z < w; z++)
            for (int lx = 0; lx < 16; lx++) {
                int roof = Integer.MAX_VALUE;
                for (int dx = -r; dx <= r; dx++) {
                    Terrain.Column n = near[lx + r + dx + z * w];
                    if (n.water() >= n.ground() || n.lava() != Terrain.Column.NO_WATER || n.ice() != Terrain.Column.NO_WATER)
                        roof = Math.min(roof, n.ground() - WATER_ROOF + Math.abs(dx) * (WATER_ROOF - Caves.ROOF) / r);
                }
                rowRoof[lx + z * 16] = roof;
            }
        int[] out = new int[256];
        for (int lz = 0; lz < 16; lz++)
            for (int lx = 0; lx < 16; lx++) {
                int ground = cols[lx + 1 + (lz + 1) * 18].ground(), ceiling = ground, lo = ground, hi = ground;
                for (int dz = 0; dz <= 2 * m; dz++) {
                    lo = Math.min(lo, rowLo[lx + (lz + dz) * 16]);
                    hi = Math.max(hi, rowHi[lx + (lz + dz) * 16]);
                }
                for (int dz = -r; dz <= r; dz++) {
                    int roof = rowRoof[lx + (lz + r + dz) * 16];
                    if (roof != Integer.MAX_VALUE) ceiling = Math.min(ceiling, roof + Math.abs(dz) * (WATER_ROOF - Caves.ROOF) / r);
                }
                out[lx + lz * 16] = hi - lo < MOUTH_RELIEF ? Math.min(ceiling, ground - Caves.ROOF) : ceiling;
            }
        return out;
    }

    /** Format 170: the bacteria round a hot spring, by how far the water has cooled. */
    private static final Surface[] MATS = {
            new Surface(Blocks.DYED_TERRACOTTA.yellow().defaultBlockState(), Blocks.CALCITE.defaultBlockState(), false),
            new Surface(Blocks.DYED_TERRACOTTA.orange().defaultBlockState(), Blocks.CALCITE.defaultBlockState(), false),
            new Surface(Blocks.DYED_TERRACOTTA.brown().defaultBlockState(), Blocks.CALCITE.defaultBlockState(), false)};
    private static volatile Surface[] sulfurSprings; // looked up once the blocks are registered

    /**
     * Format 170: a geyser basin's vents, geysers and sulfur crust, of Vanilla Backport's blocks on 1.21.1 or the game's own
     * on 26.x: potent sulfur steams under water, and over magma it erupts, all by itself. Without them soul sand's bubbles
     * and plain sinter.
     */
    private static Surface[] sulfurSprings() {
        if (sulfurSprings == null) {
            var potent = BuiltInRegistries.BLOCK.getOptional(Identifier.withDefaultNamespace("potent_sulfur"));
            sulfurSprings = potent.isEmpty() || sulfurRock().length == 0 ? new Surface[]{SPRING, SPRING, TRAVERTINE} : new Surface[]{
                    new Surface(sulfurState(potent.get().defaultBlockState(), "wet"), Blocks.CALCITE.defaultBlockState(), false),
                    new Surface(sulfurState(potent.get().defaultBlockState(), "dormant"), MAGMA, false),
                    new Surface(sulfurRock()[0], sulfurRock()[0], false)};
        }
        return sulfurSprings;
    }

    private static BlockState sulfurState(BlockState b, String value) {
        var p = b.getBlock().getStateDefinition().getProperty("potent_sulfur_state");
        return p == null ? b : with(b, p, value);
    }

    private static <T extends Comparable<T>> BlockState with(BlockState b, net.minecraft.world.level.block.state.properties.Property<T> p, String value) {
        return p.getValue(value).map(v -> b.setValue(p, v)).orElse(b);
    }

    /** Whether a column is part of a geyser basin (format 170): its ground stays as the springs laid it, free of snow and ice. */
    private static boolean geothermal(Terrain.Column c) {
        return c.cover().ordinal() >= Terrain.Cover.GEYSERITE.ordinal();
    }

    private static final BlockState[] NO_SULFUR = {};
    private static volatile BlockState[] sulfurRock; // looked up once the blocks are registered

    /** Format 99: sulfur and cinnabar, Vanilla Backport's on 1.21.1 or the game's own on 26.x; empty without them. */
    private static BlockState[] sulfurRock() {
        if (sulfurRock == null) {
            var s = BuiltInRegistries.BLOCK.getOptional(Identifier.withDefaultNamespace("sulfur"));
            var c = BuiltInRegistries.BLOCK.getOptional(Identifier.withDefaultNamespace("cinnabar"));
            sulfurRock = s.isPresent() && c.isPresent() ? new BlockState[]{s.get().defaultBlockState(), c.get().defaultBlockState()} : NO_SULFUR;
        }
        return sulfurRock;
    }

    /**
     * Format 99: sulfur caves (TectonicBiomeSource: volcanic arcs and volcanoes, deep enough) crusted where hot gas rose
     * through them: sulfur on the floor 1-3 blocks deep and on the ceiling, cinnabar in patches. The game's own lays the
     * whole rock in beds of both; here they read as stamped stripes cut off at the province's edge, so the rock stays
     * the province's. Its sulfur pools and spikes grow only from sulfur. Runs after the carvers, so their tunnels get it too.
     */
    private static void lineSulfurCaves(ChunkAccess chunk, Terrain.Column[] cols, BlockState[] sulfur) {
        int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int lz = 0; lz < 16; lz++)
            for (int lx = 0; lx < 16; lx++) {
                Terrain.Column c = cols[lx + 1 + (lz + 1) * 18];
                if (c.rock() != Rock.ARC && !c.volcanic()) continue;
                int x = x0 + lx, z = z0 + lz, depth = 1 + (int) (oreHash(x, 0, z) * 3), sinceAir = Integer.MAX_VALUE;
                BlockState above = null;
                for (int y = Math.min(c.ground() - TectonicBiomeSource.UNDER_DEPTH - 1, TectonicBiomeSource.UNDER_TOP); y > chunk.getMinY() + 1; y--) {
                    BlockState b = chunk.getBlockState(pos.set(x, y, z));
                    boolean air = b.isAir();
                    if (air && above != null && !above.isAir() && above.getFluidState().isEmpty() && above != BEDROCK) { // the block above is a cave's ceiling
                        BlockState crust = crust(sulfur, x, y + 1, z);
                        chunk.setBlockState(pos.set(x, y + 1, z), crust);
                        pos.set(x, y, z);
                    }
                    sinceAir = air ? 0 : sinceAir == Integer.MAX_VALUE ? sinceAir : sinceAir + 1;
                    if (!air && sinceAir <= depth && b.getFluidState().isEmpty() && b != BEDROCK) {
                        BlockState crust = crust(sulfur, x, y, z);
                        chunk.setBlockState(pos, crust);
                    }
                    above = b;
                }
            }
    }

    /** Sulfur, cinnabar in patches a few blocks across. ponytail: two sines, not the game's 3D gradient noise. */
    private static BlockState crust(BlockState[] sulfur, int x, int y, int z) {
        return Math.sin(y * 0.3 + 2.5 * Math.sin(x * 0.11) * Math.sin(z * 0.13)) < -0.75 ? sulfur[1] : sulfur[0];
    }

    /**
     * Format 169: the Create mod's rocks, where it is installed (Create Fly on Fabric has the same names), as part of the
     * geology instead of only its own rare blobs: limestone beds in the basins, scoria between a volcano's lava flows, and
     * its ore-bearing rocks as the barren rock of our deposits (Deposits.stain): crimsite (iron) in the banded iron beds,
     * veridium (copper) in arc rock's sulphide beds and porphyry stocks, ochrum (gold) in the stocks' cores and in veins,
     * asurine (zinc) in limestone basins and, as at Broken Hill, the marble's lapis beds. Null without Create. Looked up at first use, once the blocks are registered.
     */
    private record CreateRocks(BlockState crimsite, BlockState veridium, BlockState ochrum, BlockState asurine, BlockState[] basin, BlockState[] volcanic,
                               java.util.Set<net.minecraft.world.level.block.Block> all) {
        static final CreateRocks FOUND = find();

        private static CreateRocks find() {
            BlockState[] b = new BlockState[6];
            String[] names = {"crimsite", "veridium", "ochrum", "asurine", "limestone", "scoria"};
            java.util.Set<net.minecraft.world.level.block.Block> all = new java.util.HashSet<>();
            for (int i = 0; i < b.length; i++) {
                var block = BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("create", names[i]));
                if (block.isEmpty()) return null;
                all.add(block.get());
                b[i] = block.get().defaultBlockState();
            }
            BlockState[] basin = STONE_BASIN_LAYERS.clone(), volcanic = VOLCANIC_LAYERS.clone();
            basin[2] = basin[3] = b[4]; // the calcite and one stone bed: 5 of 7 stay stone, for the ores
            volcanic[5] = b[5];         // one of the two tuffs
            return new CreateRocks(b[0], b[1], b[2], b[3], basin, volcanic, all);
        }

        BlockState stained(Deposits.Ore metal, BlockState plain) {
            return switch (metal) { case IRON -> crimsite; case COPPER -> veridium; case GOLD -> ochrum; case LAPIS, ZINC -> asurine; default -> plain; };
        }
    }

    private static CreateRocks createRocks() {
        return RealTectonics.terrain().createRocks ? CreateRocks.FOUND : null;
    }

    /** Layered bedrock geology: each layer is one rock type everywhere, shifted up and down by the column's fold. */
    static BlockState rock(Terrain.Column c, int y) {
        if (y < 0) return DEEPSLATE;
        int hash = layerHash(c, y);
        CreateRocks create = createRocks();
        if (c.volcanic() && y > c.ground() - VOLCANIC_DEPTH) return (create != null ? create.volcanic : VOLCANIC_LAYERS)[hash % VOLCANIC_LAYERS.length];
        if ((c.cover() == Terrain.Cover.IGNIMBRITE || c.cover() == Terrain.Cover.CHIMNEY || c.cover() == Terrain.Cover.CHIMNEY_CAP) && y > c.ground() - VOLCANIC_DEPTH)
            return (hash & 3) == 0 ? CALCITE : TUFF; // pale tuff, whiter beds (format 89; fairy chimneys from 90)
        // Terracotta bands belong to deserts and canyon walls (the badlands look); savanna keeps its own rock.
        boolean arid = (badlands(c.biome()) || c.biome() == Biome.DESERT || c.cover() == Terrain.Cover.CLIFF && c.biome() == Biome.SAVANNA) && y > c.ground() - ARID_DEPTH;
        BlockState[] layers = arid ? ARID_LAYERS : c.rock() == Rock.BASIN && RealTectonics.terrain().stoneBasins ? create != null ? create.basin : STONE_BASIN_LAYERS : PROVINCE_LAYERS[c.rock().ordinal()];
        return layers[hash % layers.length];
    }

    /** The hash of the rock layer at height y of the column: which rock it is, and from format 92 whether it is an ore bed. */
    static int layerHash(Terrain.Column c, int y) {
        int t = y + c.fold(), layer = RealTectonics.terrain().foldedStrata // from format 34 beds vary in thickness, as real ones do
                ? Math.floorDiv(t, STRATA_PERIOD) * STRATA_BEDS + STRATA_BED[Math.floorMod(t, STRATA_PERIOD)] : Math.floorDiv(t, LAYER_THICKNESS);
        return (layer * 0x9E3779B1) >>> 16;
    }

    /** 0..1 for a block: which of a deposit's blocks are ore, and which vanilla ores stay (format 92). */
    static final int VINE_WALL = 3;          // blocks a cenote's wall must stand over the water to grow vines (format 96)
    static final float VINE_SHARE = 0.7f;    // share of wall columns with a strand
    private static final int[] SIDE = {-1, 1, -18, 18};
    private static final BooleanProperty[] FACE = {VineBlock.WEST, VineBlock.EAST, VineBlock.NORTH, VineBlock.SOUTH};

    /**
     * Format 96: vines hang from a cenote's rim down its walls toward the water, as in the Yucatan's open cenotes (Ik Kil):
     * each strand from the top of its wall, its own length, some walls bare. Placed in the open shaft above the water,
     * clinging to whichever neighbours rise as walls; cols are the chunk's columns with a one-column margin.
     */
    private static void hangVines(ChunkAccess chunk, Terrain.Column[] cols, int i, Terrain.Column c, int x, int z, int lx, int lz) {
        int[] from = new int[4];
        int highest = Integer.MIN_VALUE;
        for (int k = 0; k < 4; k++) {
            Terrain.Column wall = cols[i + SIDE[k]];
            int span = wall.ground() - c.water();
            from[k] = Integer.MAX_VALUE;
            if (wall.water() >= wall.ground() || span < VINE_WALL || oreHash(x, 1000 + k, z) > VINE_SHARE) continue;
            from[k] = wall.ground() - (int) (oreHash(x, 2000 + k, z) * span); // the strand's lowest block
            highest = Math.max(highest, wall.ground());
        }
        for (int y = c.water() + 1; y <= Math.min(highest, chunk.getMaxY()); y++) {
            BlockState vine = null;
            for (int k = 0; k < 4; k++)
                if (y >= from[k] && y <= cols[i + SIDE[k]].ground()) vine = (vine == null ? Blocks.VINE.defaultBlockState() : vine).setValue(FACE[k], true);
            if (vine != null) chunk.setBlockState(new BlockPos(x, y, z), vine);
        }
    }

    static float oreHash(int x, int y, int z) {
        long h = (x * 0x9E3779B97F4A7C15L) ^ (y * 0xC2B2AE3D27D4EB4FL) ^ (z * 0x165667B19E3779F9L);
        h = (h ^ (h >>> 31)) * 0xBF58476D1CE4E5B9L;
        return ((h >>> 40) & 0xFFFF) / 65536f;
    }

    /**
     * From format 92 vanilla's ores, spread evenly through all rock, are thinned to ORE_KEEP outside the deposits, so
     * the rich ore lies where the geology put it. Only sections whose palette may hold one are looked at. Ores another
     * chunk's decoration later spills into this one stay: a few at chunk edges.
     */
    private static void thinOres(ChunkAccess chunk, Terrain terrain) {
        int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        Terrain.Column[] cols = null;
        Deposits.Lode[] lodes = null;
        for (int si = 0; si < chunk.getSectionsCount(); si++) {
            LevelChunkSection section = chunk.getSection(si);
            if (section.hasOnlyAir() || !section.maybeHas(b -> THINNED.contains(b.getBlock()))) continue;
            if (cols == null) {
                cols = terrain.relaxedColumns(x0, z0, 16, 16);
                lodes = new Deposits.Lode[256];
                for (int i = 0; i < 256; i++) lodes[i] = terrain.lode(x0 + (i & 15), z0 + (i >> 4), cols[i]);
            }
            int y0 = chunk.getSectionYFromSectionIndex(si) << 4;
            BlockState plain = AIR; // the last block that was no ore: rock runs on, and asking the set for each was most of the time here
            for (int y = 0; y < 16; y++)
                for (int z = 0; z < 16; z++)
                    for (int x = 0; x < 16; x++) {
                        BlockState b = section.getBlockState(x, y, z);
                        if (b == plain) continue;
                        if (!THINNED.contains(b.getBlock())) {
                            plain = b;
                            continue;
                        }
                        if (oreHash(x0 + x, y0 + y, z0 + z) < ORE_KEEP) continue;
                        Terrain.Column c = cols[x + z * 16];
                        Deposits.Lode l = lodes[x + z * 16];
                        if (l != null && Deposits.ore(l, y0 + y, c.ground(), layerHash(c, y0 + y), oreHash(x0 + x, y0 + y, z0 + z)) != Deposits.Ore.NONE) continue; // a deposit's own
                        section.setBlockState(x, y, z, rock(c, y0 + y), false);
                    }
        }
    }

    private static Surface surface(Terrain.Column c, int slope, boolean wet) {
        if (c.cover() == Terrain.Cover.SPRING) return SPRING; // soul sand sends up streams of bubbles, like steam
        switch (c.cover()) { // a geyser basin (format 170)
            case GEYSERITE: return TRAVERTINE; // sinter: white calcite too
            case VENT: return sulfurSprings()[0];
            case GEYSER: return sulfurSprings()[1];
            case SULFUR: return sulfurSprings()[2];
            case MAT_YELLOW: return MATS[0];
            case MAT_ORANGE: return MATS[1];
            case MAT_BROWN: return MATS[2];
            default:
        }
        if (c.cover() == Terrain.Cover.TRAVERTINE) return TRAVERTINE; // white calcite rims and pool floors (format 91)
        if (c.cover() == Terrain.Cover.CHIMNEY) return ROCK; // a fairy chimney's bare tuff (format 90)
        if (c.cover() == Terrain.Cover.CHIMNEY_CAP) return CHIMNEY_CAP; // the harder rock that capped it
        if (c.cover() == Terrain.Cover.SINTER) return (c.ground() & 1) == 0 ? SINTER : SINTER_STAINED;
        if (wet && c.cover() == Terrain.Cover.POND) return (c.fold() & 2) == 0 ? MUD : CLAY; // still water settles fine silt
        if (wet) return c.water() - c.ground() > 8 ? GRAVEL : BEACH;
        // Real cliffs are bare: four blocks up in one step, or the walls of a gorge or canyon. Ordinary steep banks keep their soil.
        if (c.cover() == Terrain.Cover.ROCK) return ROCK; // a rocky shore (format 167)
        if (scree(c, slope)) return ((c.fold() + c.ground()) & 3) == 0 ? SCREE_STONE : GRAVEL; // rubble under a wall, some of it boulders
        if ((slope >= CLIFF_STEP || c.cover() == Terrain.Cover.CLIFF && slope >= 2) && c.biome() != Biome.DESERT) return ROCK;
        if (c.cover() == Terrain.Cover.BANK) return switch (c.biome()) { // riverbanks: mud in the wet tropics, sand where dry, gravel in the cold
            case RAINFOREST, JUNGLE, TROPICAL_SEASONAL_FOREST, MANGROVE, SWAMP -> MUD;
            case DESERT, SAVANNA, STEPPE, GRASSLAND -> SAND_BANK;
            case TUNDRA, TAIGA, ICE_CAP, SNOWY_PEAKS, ROCKY_PEAKS -> GRAVEL;
            default -> (c.fold() & 2) == 0 ? SAND_BANK : GRAVEL; // a mix along temperate rivers
        };
        if (c.cover() == Terrain.Cover.SALT) return SALT;
        if (c.cover() == Terrain.Cover.GRAVEL) return GRAVEL;
        if (c.cover() == Terrain.Cover.DUNE) return BEACH; // a coastal dune, higher than the beach (format 167)
        boolean marsh = c.biome() == Biome.SWAMP || c.biome() == Biome.MANGROVE;
        if (c.ground() <= Terrain.SEA_Y + 1 && !marsh && c.cover() != Terrain.Cover.TURF) return BEACH;
        boolean snowy = switch (c.biome()) {
            case ICE_CAP, SNOWY_PEAKS, TUNDRA, SNOWY_SLOPES, JAGGED_PEAKS, GROVE, SNOWY_BEACH, SNOWY_TAIGA, SNOWY_PLAINS, ICE_SPIKES -> true;
            default -> false;
        };
        if (c.volcanic() && !snowy) return ROCK; // bare lava and ash; snow-capped summits keep their snow
        if (c.cover() == Terrain.Cover.ASH && !snowy) return ASH;
        return switch (c.biome()) {
            case DESERT -> SAND;
            case ICE_CAP, SNOWY_PEAKS, SNOWY_SLOPES, JAGGED_PEAKS, SNOWY_PLAINS, ICE_SPIKES -> SNOW_PACK;
            case TUNDRA, GROVE, SNOWY_TAIGA -> SNOWY_GRASS;
            case OLD_GROWTH_PINE_TAIGA -> PODZOL;
            case BADLANDS, ERODED_BADLANDS -> RED_SAND; // terracotta shows on every slope
            case WOODED_BADLANDS -> COARSE;
            case ROCKY_PEAKS, STONY_SHORE -> ROCK;
            case BEACH, SNOWY_BEACH -> BEACH;
            case TEMPERATE_RAINFOREST -> PODZOL;
            case MANGROVE -> MUD;
            default -> GRASS;
        };
    }

    private static final Surface[] RAINFOREST_BANDS = { // BOP's rocky rainforest: banded clays showing through
            new Surface(Blocks.TERRACOTTA.defaultBlockState(), Blocks.TERRACOTTA.defaultBlockState(), false),
            new Surface(Blocks.DYED_TERRACOTTA.lightGray().defaultBlockState(), Blocks.TERRACOTTA.defaultBlockState(), false),
            new Surface(Blocks.DYED_TERRACOTTA.cyan().defaultBlockState(), Blocks.TERRACOTTA.defaultBlockState(), false),
            new Surface(Blocks.DYED_TERRACOTTA.lightBlue().defaultBlockState(), Blocks.TERRACOTTA.defaultBlockState(), false)};

    /**
     * Biomes O' Plenty's own ground in its biomes, after its surface rules (BOPSurfaceRuleData, 1.21.1): this generator
     * builds every surface itself, so a BOP biome would otherwise grow its plants on our plain grass. Only plain grass and
     * beach sand change; cliffs, scree, banks, salt and snow keep what the terrain says. Patches follow Terrain.patch, a
     * few dozen blocks across, where BOP uses its surface noise; thresholds give BOP's shares (patch: q65 0.09, q80 0.2, q90 0.3).
     */
    private static Surface moddedGround(ChunkAccess chunk, Surface s, Terrain.Column c, int x, int z) {
        if (s != GRASS && s != BEACH) return s;
        return moddedGround(chunk.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(c.ground()), QuartPos.fromBlock(z)), s, x, z);
    }

    private static Surface moddedGround(Holder<net.minecraft.world.level.biome.Biome> biome, Surface s, int x, int z) {
        if (s != GRASS && s != BEACH) return s;
        var key = biome.unwrapKey();
        if (key.isEmpty() || !key.get().identifier().getNamespace().equals("biomesoplenty")) return s;
        float patch = RealTectonics.terrain().patch(x, z);
        return switch (key.get().identifier().getPath()) {
            case "redwood_forest" -> s == GRASS ? PODZOL : s;                                  // a carpet of needles everywhere
            case "old_growth_woodland" -> s == GRASS && patch > 0.3f ? COARSE : s;             // bare patches under the old trees (~10%)
            case "lush_savanna" -> { // red-orange soil showing through; looked up here, as BOP registers its blocks after this class loads
                BlockState orange = BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("biomesoplenty", "orange_sand")).defaultBlockState();
                yield s == GRASS && patch > 0.24f && !orange.isAir() ? new Surface(orange, Blocks.DIRT.defaultBlockState(), false) : s; // ~15%
            }
            case "rocky_rainforest" -> s == GRASS && patch > 0.09f // ~35%, in bands as BOP has them
                    ? RAINFOREST_BANDS[patch > 0.38f ? 3 : patch > 0.3f ? 2 : patch > 0.2f ? 1 : 0] : s;
            case "gravel_beach" -> GRAVEL;
            default -> s;
        };
    }

    /**
     * William Wythers' Overhauled Overworld's trees grow only where its ground disks (left out, decoration()) laid a marker
     * under the soil: its savanna acacias over rooted dirt under the grass, its lowland rainforest and banyans over rooted
     * jungle soil, grove and cold taiga spruces over coarse dirt, ancient birch and beech woods over granite, mangroves over
     * smooth basalt under their mud. Without them savannas stood bare and those woods were missing. Each vanilla biome gets
     * what its own disks lay (tools/wwoo_marks.py lists them); the markers are underground, so every world gets them: new
     * chunks only gain the trees. Indexed by depth under the ground, 1 to 5 (5 is the first rock); null keeps the block.
     */
    private static BlockState[] wwooMarks(ChunkAccess chunk, Surface s, Terrain.Column c, int x, int z) {
        var key = chunk.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(c.ground()), QuartPos.fromBlock(z)).unwrapKey();
        if (key.isEmpty() || !key.get().identifier().getNamespace().equals("minecraft")) return null;
        boolean soil = s.filler == DIRT;
        return switch (key.get().identifier().getPath()) {
            case "savanna" -> soil ? SAVANNA_SOIL : null;
            case "jungle", "bamboo_jungle", "sparse_jungle" -> soil ? JUNGLE_SOIL : null;
            case "grove", "snowy_taiga" -> soil && RealTectonics.terrain().patch(x, z) > COARSE_PATCH ? COLD_SOIL : null; // WWOO's blobs leave some plain dirt, which its other spruces need
            case "birch_forest", "old_growth_birch_forest" -> GRANITE_BED;
            case "mangrove_swamp" -> BASALT_BED;
            default -> null;
        };
    }

    private static BlockState marked(BlockState[] mark, int depth, BlockState otherwise) {
        return mark == null || mark[depth] == null ? otherwise : mark[depth];
    }

    private static final BlockState[] SAVANNA_SOIL = {null, ROOTED_DIRT, null, null, null, null},
            JUNGLE_SOIL = {null, ROOTED_DIRT, ROOTED_DIRT, ROOTED_DIRT, ROOTED_DIRT, null},
            COLD_SOIL = {null, COARSE_DIRT, COARSE_DIRT, COARSE_DIRT, COARSE_DIRT, null},
            GRANITE_BED = {null, null, null, null, null, Blocks.GRANITE.defaultBlockState()},
            BASALT_BED = {null, null, null, null, null, Blocks.SMOOTH_BASALT.defaultBlockState()};
    private static final float UPLAND_BARE = 0.3f;   // Terrain.patch above which a dry upland's thin soil is coarse dirt, the only ground WWOO's trees there root in (0.1 grew a closed wood)
    private static final float COARSE_PATCH = -0.4f; // Terrain.patch above which grove and snowy taiga soil is coarse: most of it

    /** Format 125: whether water beside column i stands as high as its ground: the bank's wet edge. */
    private static boolean levelWithWater(Terrain.Column[] cols, int i, int ground) {
        for (int n : new int[]{i - 1, i + 1, i - 18, i + 18})
            if (cols[n].water() != Terrain.Column.NO_WATER && cols[n].water() >= ground) return true;
        return false;
    }

    private static boolean scree(Terrain.Column c, int slope) {
        return c.cover() == Terrain.Cover.SCREE && slope < CLIFF_STEP;
    }

    /** Above the tree line, where snow lies only where it can. */
    private static boolean alpine(Biome b) {
        return b == Biome.SNOWY_PEAKS || b == Biome.JAGGED_PEAKS || b == Biome.SNOWY_SLOPES || b == Biome.ICE_CAP || b == Biome.SNOWY_PLAINS || b == Biome.ICE_SPIKES;
    }

    /** Snow settles on gentle ground and lasts on shaded north faces; patch (-1..1) makes the edge ragged. */
    static boolean snowStays(int slope, boolean shaded, float patch) {
        return patch > -SNOW_SCOUR && slope <= SNOW_SLOPE + (shaded ? SNOW_SHADE : 0) + SNOW_PATCH * patch;
    }

    private static boolean badlands(Biome b) {
        return b == Biome.BADLANDS || b == Biome.WOODED_BADLANDS || b == Biome.ERODED_BADLANDS;
    }

    /** Water that freezes over at the surface. */
    /**
     * Desert gives way to steppe through patchy ground, not at a line: near the edge of dryness the sand opens up
     * into coarse dirt and tufts of grass, and the steppe beyond it grows sandy bare patches.
     */
    private static Surface dryEdge(Surface s, Terrain.Column c, int x, int z) {
        if (c.biome() == Biome.UPLAND_SAVANNA) return s == GRASS && RealTectonics.terrain().patch(x, z) > UPLAND_BARE ? COARSE : s; // WWOO's trees root there only
        boolean desert = c.biome() == Biome.DESERT, steppe = c.biome() == Biome.STEPPE || c.biome() == Biome.GRASSLAND || c.biome() == Biome.SEMI_DESERT || c.biome() == Biome.DESERT_EDGE || c.biome() == Biome.DRY_SCRUB; // semi-desert (formats 120, 155): sandy patches in its scrub
        if (!(desert && s == SAND || steppe && s == GRASS)) return s;
        Terrain terrain = RealTectonics.terrain();
        float dry = terrain.aridity(x, z, c.ground()), patch = 0.5f + 0.5f * terrain.patch(x, z);
        if (desert) { // 0.5 is the desert's edge: from 0.3 up, more and more of it is scrubby ground
            float open = Math.clamp((dry - DESERT_EDGE) / (0.5f - DESERT_EDGE), 0, 1);
            return patch < open * 0.5f ? GRASS : patch < open ? COARSE : s;
        }
        float bare = Math.clamp((STEPPE_EDGE - dry) / (STEPPE_EDGE - 0.5f), 0, 1); // 0.5 up to STEPPE_EDGE: sandy patches thin out
        return patch < bare * 0.4f ? SAND : patch < bare * 0.7f ? COARSE : s;
    }

    /** Whether this column's water freezes over: by the planet's climate at the surface, or on older worlds by biome. */
    private static boolean frozen(Terrain terrain, Terrain.Column c, int x, int z) {
        return terrain.snowLine ? terrain.snowTemperature(x, z, c.water()) < 0 : frozen(c.biome());
    }

    /** Hot springs and their sinter stay clear of snow. */
    private static boolean warmGround(Surface s) {
        return s == MATS[0] || s == MATS[1] || s == MATS[2] || s == sulfurSprings()[0] || s == sulfurSprings()[1] || s == sulfurSprings()[2] || s == SPRING || s == SINTER || s == SINTER_STAINED || s == MAGMA_PATCH || s == TRAVERTINE;
    }

    /**
     * Vanilla's freeze step snows and ices by each biome's fixed snow line, and features (trees) come after the
     * terrain's own snow. Redo the top of every column by the planet's climate: clear snow where it is above freezing
     * or on bare rock, thaw ice, and snow over tree tops where it is below.
     */
    @Override
    public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structures) {
        if (markers) keepSparse(level, chunk);
        super.applyBiomeDecoration(level, chunk, structures);
        if (markers) restoreFloor(level, chunk);
        Terrain terrain = RealTectonics.terrain();
        if (terrain.deposits && RealTectonics.settings().scarceOres()) thinOres(chunk, terrain);
        if (terrain.largeStands) mesaOaks(level, chunk);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(), below = new BlockPos.MutableBlockPos();
        int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        // Vanilla's river and ocean biomes lay round gravel disks on the bed; in shallow braided rivers they read as gray
        // blotches at the surface, so the bed's top block goes back to sand (format 47).
        if (terrain.noGravel)
            for (int lz = 0; lz < 16; lz++)
                for (int lx = 0; lx < 16; lx++) {
                    int x = x0 + lx, z = z0 + lz, y = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1;
                    if (level.getBlockState(pos.set(x, y, z)).is(Blocks.GRAVEL) && !level.getFluidState(below.set(x, y + 1, z)).isEmpty())
                        level.setBlock(pos, Blocks.SAND.defaultBlockState(), 2);
                }
        if (!terrain.snowLine) return;
        for (int lz = 0; lz < 16; lz++)
            for (int lx = 0; lx < 16; lx++) {
                int x = x0 + lx, z = z0 + lz, y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
                BlockState b = level.getBlockState(pos.set(x, y, z));
                boolean cold = terrain.snowTemperature(x, z, y) < 0;
                if (b.is(Blocks.SNOW)) {
                    BlockState under = level.getBlockState(below.set(x, y - 1, z));
                    if (!cold || bareRock(under)) {
                        level.setBlock(pos, AIR, 2);
                        if (under.hasProperty(SnowyBlock.SNOWY)) level.setBlock(below, under.setValue(SnowyBlock.SNOWY, false), 2);
                    }
                } else if (b.is(Blocks.ICE)) {
                    if (!cold || terrain.geyserBasins && geothermal(terrain.relaxedColumn(x, z))) level.setBlock(pos, WATER, 2);
                } else if (cold && b.getFluidState().isEmpty() && !bareRock(b) && level.getBlockState(below.set(x, y + 1, z)).isAir()
                        && SNOW.canSurvive(level, below)) {
                    level.setBlock(below, SNOW, 2);
                    if (b.hasProperty(SnowyBlock.SNOWY)) level.setBlock(pos, b.setValue(SnowyBlock.SNOWY, true), 2);
                }
            }
    }

    static final int TREE_LOWLAND = 70, TREE_SQUEEZE = 6; // y up to which WWOO's heights hold, and blocks of our land to one of its above that

    /**
     * Format 156: the ground's y as WWOO's height limits see it in jungle and savanna. It grows trees in bands made for its own
     * low land, asking how far the surface stands over y 0: its giant jungle trees up to y 80 (y 135 of ours, 1,080 m),
     * smaller ones to 140, savanna trees to 150, and nothing above. Ours reach far higher, so high jungles were bare meadows
     * (a player's screenshot, seed 777 x -5359 z 5314, y 151). Real rainforest gives way to lower mountain forest near 1,000 m.
     */
    public static int treeHeight(WorldGenLevel level, ChunkGenerator generator, int x, int z, int y) {
        if (y <= TREE_LOWLAND || !(generator instanceof TectonicChunkGenerator) || !RealTectonics.terrain().tallJungles) return y;
        var biome = level.getBiome(new BlockPos(x, y, z));
        return biome.is(net.minecraft.tags.BiomeTags.IS_JUNGLE) || biome.is(net.minecraft.world.level.biome.Biomes.SAVANNA)
                ? TREE_LOWLAND + (y - TREE_LOWLAND) / TREE_SQUEEZE : y;
    }

    static final int MESA_OAKS = 5; // tries a chunk, as vanilla's own wooded badlands

    /**
     * Format 155: the oaks of wooded badlands where a mod took vanilla's away. WWOO grows eucalyptus there instead, in rare
     * regions and only up to y 150; ours lie on high plateaus, so they stood bare (a player's screenshot, x 12697 z -2087).
     * Placed here, not among the biome's features: one more there would shift the seeds of all the others.
     * The tree is the one in vanilla's own placement: WWOO 2.7 makes the plain `oak` a tall one that won't grow on coarse dirt.
     */
    private void mesaOaks(WorldGenLevel level, ChunkAccess chunk) {
        var random = new net.minecraft.world.level.levelgen.WorldgenRandom(new net.minecraft.world.level.levelgen.LegacyRandomSource(0));
        random.setLargeFeatureSeed(level.getSeed() + 155, chunk.getPos().x(), chunk.getPos().z());
        for (int i = 0; i < MESA_OAKS; i++) {
            int x = chunk.getPos().getMinBlockX() + random.nextInt(16), z = chunk.getPos().getMinBlockZ() + random.nextInt(16);
            BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z), z);
            var biome = level.getBiome(at);
            if (!biome.is(net.minecraft.world.level.biome.Biomes.WOODED_BADLANDS) || !level.getFluidState(at).isEmpty() || !Blocks.OAK_SAPLING.defaultBlockState().canSurvive(level, at)
                    || biome.value().getGenerationSettings().features().stream().anyMatch(s -> s.stream().anyMatch(f -> f.is(net.minecraft.data.worldgen.placement.VegetationPlacements.TREES_BADLANDS)))) continue;
            level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.PLACED_FEATURE)
                    .getOrThrow(net.minecraft.data.worldgen.placement.VegetationPlacements.TREES_BADLANDS).value().feature().value().place(level, this, random, at);
        }
    }

    private static final java.util.Set<net.minecraft.world.level.block.Block> BARE = new java.util.HashSet<>();
    static {
        for (BlockState[] layers : PROVINCE_LAYERS) for (BlockState s : layers) BARE.add(s.getBlock());
        for (BlockState s : ARID_LAYERS) BARE.add(s.getBlock());
        for (BlockState s : VOLCANIC_LAYERS) BARE.add(s.getBlock());
        BARE.add(Blocks.MAGMA_BLOCK);
        BARE.add(Blocks.STONE);
        BARE.add(Blocks.BLUE_ICE); // bare glacier ice below the snow line: only there is blue ice the top block (format 40)
        BARE.add(Blocks.COBBLED_DEEPSLATE); // moraine on that ice
    }

    /** The terrain's own bare rock: cliffs, scoured ridges, salt crusts and lava flows that it left free of snow. */
    private static boolean bareRock(BlockState b) {
        return BARE.contains(b.getBlock()) || b == sulfurSprings()[2].top || CreateRocks.FOUND != null && CreateRocks.FOUND.all.contains(b.getBlock());
    }

    private static boolean frozen(Biome b) {
        return b == Biome.FROZEN_OCEAN || b == Biome.DEEP_FROZEN_OCEAN || b == Biome.FROZEN_RIVER;
    }

    static final BlockState PLAIN_TOP = Blocks.GRASS_BLOCK.defaultBlockState();

    /**
     * What `fill` lays at the top of a column, for far-off land (DistantGround): the biome's ground, bare rock and snow by
     * steepness, water, ice and lava, without the small patches (ores, gossans, magma, mud rims).
     */
    static BlockState distantBlock(Terrain terrain, Terrain.Column c, Holder<net.minecraft.world.level.biome.Biome> biome, int x, int y, int z) {
        if (y > c.ground()) return y <= c.water() ? y == c.water() && frozen(terrain, c, x, z) ? ICE : WATER : y <= c.lava() ? LAVA
                : y <= c.ice() ? terrain.firn && c.cover() != Terrain.Cover.BARE_ICE && c.cover() != Terrain.Cover.MORAINE ? SNOW_BLOCK : PACKED_ICE : AIR;
        if (y < c.ground()) return y < c.ground() - 4 ? rock(c, y) : DIRT;
        Terrain.Column east = DistantGround.column(terrain, x + 1, z), south = DistantGround.column(terrain, x, z + 1);
        int slope = Math.max(Math.abs(c.ground() - landTop(east)), Math.abs(c.ground() - landTop(south)));
        boolean wet = c.water() >= c.ground();
        Surface s = surface(c, slope, wet);
        if (s == GRAVEL && terrain.noGravel) s = wet ? BEACH : scree(c, slope) ? ROCK : surface(new Terrain.Column(c.ground(), c.water(), c.lava(), c.ice(),
                c.biome(), c.fold(), c.volcanic(), c.rock(), Terrain.Cover.NONE), slope, wet);
        if (!wet && terrain.gentleShores) s = dryEdge(s, c, x, z);
        if (!wet) s = moddedGround(biome, s, x, z);
        if (!wet && !scree(c, slope) && alpine(c.biome()) && !snowStays(slope, landTop(south) > c.ground(), terrain.patch(x, z))) s = ROCK;
        if (s.top == null) return rock(c, y);
        // a snow layer is thinner than a block of far-off land: the block under it is drawn as snow
        return !wet && !warmGround(s) && (terrain.snowLine ? terrain.snowTemperature(x, z, c.ground()) < 0 : s.snowLayer) ? SNOW_BLOCK : s.top;
    }

    /** The surface was built along with the terrain in fillFromNoise. */
    @Override
    public void buildSurface(WorldGenRegion region, StructureManager structures, RandomState random, ChunkAccess chunk) {
    }

    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState random) {
        Terrain.Column c = RealTectonics.terrain().column(x, z);
        boolean floor = type == Heightmap.Types.OCEAN_FLOOR || type == Heightmap.Types.OCEAN_FLOOR_WG;
        return (floor ? c.ground() : Math.max(Math.max(c.ground(), c.water()), c.ice())) + 1;
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState random) {
        Terrain.Column c = RealTectonics.terrain().column(x, z);
        BlockState[] states = new BlockState[level.getHeight()];
        for (int i = 0; i < states.length; i++) {
            int y = level.getMinY() + i;
            states[i] = y <= c.ground() ? STONE : y <= c.water() ? WATER : y <= c.ice() ? PACKED_ICE : AIR;
        }
        return new NoiseColumn(level.getMinY(), states);
    }

    @Override
    public void addDebugScreenInfo(List<String> info, RandomState random, BlockPos pos) {
        Terrain terrain = RealTectonics.terrain();
        Terrain.Column c = terrain.column(pos.getX(), pos.getZ());
        double lat = terrain.latitude(pos.getZ()), lon = terrain.longitude(pos.getX());
        info.add(String.format("Tectonic: %.2f°%s %.2f°%s, %s, ground %d (%.0f m)", Math.abs(lat), lat >= 0 ? "N" : "S",
                Math.abs(lon), lon >= 0 ? "E" : "W", c.biome(), c.ground(), terrain.toMetres(c.ground())));
    }
}
