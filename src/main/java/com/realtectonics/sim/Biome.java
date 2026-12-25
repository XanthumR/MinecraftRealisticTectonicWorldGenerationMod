package com.realtectonics.sim;

/** Whittaker biomes from annual temperature and rainfall. Mapping to Minecraft biomes comes in the mod layer. */
public enum Biome {
    FROZEN_OCEAN(0xb4c8e6), DEEP_OCEAN(0x0a1e5a), OCEAN(0x1e46a0), WARM_OCEAN(0x1e78b4),
    ICE_CAP(0xf4f8fc), TUNDRA(0xa0aa96), TAIGA(0x2d5a46), STEPPE(0xb4b478),
    DESERT(0xe6d296), GRASSLAND(0x9cbe5a), TEMPERATE_FOREST(0x46823c), TEMPERATE_RAINFOREST(0x286e46),
    SAVANNA(0xc8b45a), TROPICAL_SEASONAL_FOREST(0x6e9632), RAINFOREST(0x14641e),
    SNOWY_PEAKS(0xe6eef4), ROCKY_PEAKS(0x8c8c8c), SWAMP(0x4c6e3c), MANGROVE(0x3c5a32), // the last two only on deltas
    // Planets from format 12 on: rivers, shores, ocean temperatures and mountain zones, picked per block in Terrain.
    RIVER(0x3c64d2), FROZEN_RIVER(0xa0b4dc), BEACH(0xf0e2a8), SNOWY_BEACH(0xf2f2ea), STONY_SHORE(0x8a8a8a),
    COLD_OCEAN(0x2a4a9a), LUKEWARM_OCEAN(0x2060b0), DEEP_COLD_OCEAN(0x14306e), DEEP_LUKEWARM_OCEAN(0x123c7a), DEEP_FROZEN_OCEAN(0x8ca0c8),
    MEADOW(0x8cc85a), GROVE(0x5a8c78), SNOWY_SLOPES(0xdce6ec), JAGGED_PEAKS(0xf0f4f8), WINDSWEPT_HILLS(0x7d8c6e),
    // From format 13: patches within the forests, and badlands on dry uplands.
    BIRCH_FOREST(0x6a9e50), OLD_GROWTH_BIRCH_FOREST(0x5e9448), DARK_FOREST(0x2c5a26), FLOWER_FOREST(0x7aae4a), CHERRY_GROVE(0xe8a8c8),
    SNOWY_TAIGA(0x50786c), OLD_GROWTH_PINE_TAIGA(0x3c5e3a), BADLANDS(0xc8643c), WOODED_BADLANDS(0xa86a44), ERODED_BADLANDS(0xd27848),
    // From format 15 the ice cap is snowy plains, with ice spikes in rare patches.
    SNOWY_PLAINS(0xf0f4f8), ICE_SPIKES(0xc8e0f8),
    // From format 95: the green round a desert spring.
    OASIS(0x4caa3c),
    // From format 120: the belts where two climates meet and the vegetation of both mixes (ecotones), and the dry-summer
    // Mediterranean climate (California, the Mediterranean, central Chile, the Cape, south-west Australia).
    FOREST_STEPPE(0x82aa4c), FOREST_TUNDRA(0x6e8c6e), SEMI_DESERT(0xc8be82), WOODED_SAVANNA(0x9aaa46), MIXED_FOREST(0x3c7040), MEDITERRANEAN(0x9a9a4a),
    // From format 155: the steps from one climate's vegetation to the next's, each between its neighbours in trees and grass colour (step).
    TREE_SAVANNA(0x9aa840), WOODLAND_EDGE(0x5a964a), PARKLAND(0x7aac52), OPEN_TAIGA(0x5a8a50), SNOWY_CLEARING(0x7c9a8c), SHRUB_TUNDRA(0x94966e),
    DESERT_EDGE(0xdccc8c), DRY_SCRUB(0xb8b46e), MAPLE_FOREST(0x4a7a4a), DRY_WOODLAND(0x7a9a40),
    // From format 156: the wet tropics' tall closed forest (wetTropics).
    JUNGLE(0x1c7a24),
    // From format 158: dry uplands by their climate, hot (thorny savanna and pines) and cool (grass and heath) (upland).
    UPLAND_SAVANNA(0xb4a050), UPLAND_HEATH(0x8c9a64);

    public final int color;

    Biome(int color) {
        this.color = color;
    }

    public static final float ICE_CAP_BELOW = -14, OLD_ICE_CAP_BELOW = -8; // °C annual mean; Yakutsk at -9 is taiga
    static final float ECO_RAIN = 0.15f, ECO_WARMTH = 1.5f; // format 120: share more or less rain, °C warmer or colder, that would make a spot its neighbour's climate: its ecotone belt
    static final float MED_SUMMER = 0.3f, MED_MEAN = 12, MED_COLD = 2; // format 120: Mediterranean: under this share of the rain in the warm half, a mean of this many °C up to the subtropics' 20, the coldest month over this

    /**
     * Format 120: ecotones and the Mediterranean climate. A spot whose climate a little more or less rain, or a little
     * warmth either way, would turn into its neighbour's lies in the belt where the two meet, where real vegetation mixes:
     * forest-steppe (the Ukrainian and Canadian parkland), forest-tundra, semi-desert scrub, wooded savanna, mixed
     * conifer and broadleaf forest. Mild winters, a warm mean and a dry summer make the Mediterranean, which Koeppen's
     * main groups file as plain temperate. width: times those margins (narrower from format 154, where the climate wobbles).
     */
    public static Biome ecotone(Biome b, float metres, float temperature, float rainMm, float swing, float summerShare, float width) {
        if (mediterranean(b, temperature, swing, summerShare)) return MEDITERRANEAN;
        for (Biome o : new Biome[]{classify(metres, temperature, rainMm * (1 + ECO_RAIN * width), swing, summerShare), classify(metres, temperature, rainMm * (1 - ECO_RAIN * width), swing, summerShare),
                classify(metres, temperature + ECO_WARMTH * width, rainMm, swing, summerShare), classify(metres, temperature - ECO_WARMTH * width, rainMm, swing, summerShare)}) {
            Biome e = between(b, o);
            if (e != null) return e;
        }
        return b;
    }

    // Format 156: mm of rain a year the tall jungle needs where it rains all year, and mm more per unit of the rain's share in one half of the year past JUNGLE_EVEN from even
    static final float JUNGLE_RAIN = 1100, JUNGLE_SEASON = 2400, JUNGLE_EVEN = 0.05f;

    /**
     * Format 156: which wet tropics grow tall jungle and which open jungle: the longer the dry season, the more rain tall forest
     * needs to last through it (Köppen's monsoon climate). classify gave every place with a dry season open jungle, however
     * wet, and the rest needed 1,800 mm, which our tropics seldom get: 1% of the land was jungle, 20% open (a player's report).
     */
    static Biome wetTropics(Biome b, float rain, float summer) {
        if (b != RAINFOREST && b != TROPICAL_SEASONAL_FOREST) return b;
        return rain > JUNGLE_RAIN + JUNGLE_SEASON * Math.max(0, Math.abs(summer - 0.5f) - JUNGLE_EVEN) ? JUNGLE : TROPICAL_SEASONAL_FOREST;
    }

    /**
     * Format 158: what grows on dry high ground: the vegetation of its own climate, thinned by wind and thin soil. All of it
     * was windswept hills, hot or cold, up against deserts too; with WWOO, whose windswept hills are volcanic waste, bare
     * brown ground (a player's screenshot, x 884 z -1324). Deserts, their scrub and what woods there are stay as they are.
     */
    static Biome upland(Biome b) {
        return switch (b) {
            case SAVANNA, TREE_SAVANNA -> UPLAND_SAVANNA;
            case GRASSLAND, STEPPE, PARKLAND, TUNDRA, SHRUB_TUNDRA -> UPLAND_HEATH;
            default -> b;
        };
    }

    // Format 155: how far from a border its steps reach: share more or less rain, °C, share of the rain in the warm half (the dry season that parts jungle from savanna)
    static final float STEP_RAIN = 0.15f, STEP_WARMTH = 1.5f, STEP_SUMMER = 0.05f;

    /**
     * Format 155: near a border the vegetation goes over in steps, each side its own: forest, forest full of clearings, fields
     * with groves, grassland; jungle, open jungle, savanna thick with trees, savanna. The nearest border decides. Format 120's
     * even mixes had no order, and the longer dry season, where jungle most often gives way to savanna, had none.
     */
    static Biome step(Biome b, float metres, float t, float rain, float swing, float summer) {
        if (mediterranean(b, t, swing, summer)) return MEDITERRANEAN;
        for (float by = 0.5f; by <= 1; by += 0.5f)
            for (int way = 0; way < 6; way++) {
                float d = (way & 1) == 0 ? by : -by;
                Biome e = toward(b, way < 2 ? classify(metres, t, rain * (1 + STEP_RAIN * d), swing, summer) : way < 4 ? classify(metres, t + STEP_WARMTH * d, rain, swing, summer)
                        : classify(metres, t, rain, swing, summer + STEP_SUMMER * d));
                if (e != null) return e;
            }
        return b;
    }

    /** The step on b's side of its border with o; null where they are alike enough. */
    private static Biome toward(Biome b, Biome o) {
        return switch (b) {
            case SAVANNA -> o == TROPICAL_SEASONAL_FOREST || o == RAINFOREST ? TREE_SAVANNA : o == DESERT ? DRY_SCRUB : o == TEMPERATE_FOREST ? DRY_WOODLAND : null;
            case TEMPERATE_FOREST -> o == GRASSLAND ? WOODLAND_EDGE : o == TAIGA ? MAPLE_FOREST : o == SAVANNA ? DRY_WOODLAND : null;
            case GRASSLAND -> o == TEMPERATE_FOREST ? PARKLAND : o == TAIGA ? OPEN_TAIGA : o == DESERT ? DRY_SCRUB : null;
            case STEPPE -> o == TAIGA ? OPEN_TAIGA : o == DESERT ? DRY_SCRUB : null;
            case TAIGA -> o == TUNDRA ? SNOWY_CLEARING : o == TEMPERATE_FOREST ? MAPLE_FOREST : o == GRASSLAND || o == STEPPE ? OPEN_TAIGA : null;
            case TUNDRA -> o == TAIGA ? SHRUB_TUNDRA : null;
            case DESERT -> o == STEPPE || o == SAVANNA || o == GRASSLAND ? DESERT_EDGE : null;
            default -> null; // the seasonal forest is itself the open step between rainforest and savanna
        };
    }

    private static boolean mediterranean(Biome b, float temperature, float swing, float summerShare) {
        return (b == GRASSLAND || b == TEMPERATE_FOREST) && summerShare < MED_SUMMER && temperature >= MED_MEAN && temperature < 20 && temperature - swing > MED_COLD;
    }

    private static Biome between(Biome a, Biome o) {
        if (a == o) return null;
        if (pair(a, o, TEMPERATE_FOREST, GRASSLAND)) return FOREST_STEPPE;
        if (pair(a, o, TAIGA, TUNDRA)) return FOREST_TUNDRA;
        if (pair(a, o, DESERT, STEPPE) || pair(a, o, DESERT, SAVANNA) || pair(a, o, DESERT, GRASSLAND)) return SEMI_DESERT;
        if (pair(a, o, SAVANNA, TROPICAL_SEASONAL_FOREST)) return WOODED_SAVANNA;
        if (pair(a, o, TAIGA, TEMPERATE_FOREST)) return MIXED_FOREST;
        return null;
    }

    private static boolean pair(Biome a, Biome o, Biome x, Biome y) {
        return a == x && o == y || a == y && o == x;
    }

    public static Biome classify(float metres, float temperature, float rainMm) {
        return classify(metres, temperature, rainMm, ICE_CAP_BELOW);
    }

    /**
     * With seasons (Köppen's climate types): swing is half the summer-winter range, summerShare the share of the rain
     * falling in the warm half. Trees need a summer above 10 °C; how much rain makes land dry rises with heat, and with
     * how much of it falls in summer, when it evaporates; rainforest needs rain all year round.
     */
    public static Biome classify(float metres, float temperature, float rainMm, float swing, float summerShare) {
        if (metres < 0) return classify(metres, temperature, rainMm);
        if (metres > 2000 && temperature < 0) return SNOWY_PEAKS;
        if (metres > 3000) return ROCKY_PEAKS;
        float warm = temperature + swing, cold = temperature - swing;
        if (warm < 0) return ICE_CAP;  // no month above freezing
        if (warm < 10) return TUNDRA;  // summers too short and cool for trees
        float dryBelow = 20 * temperature + (summerShare >= 0.7f ? 280 : summerShare >= 0.3f ? 140 : 0);
        if (rainMm < dryBelow / 2) return temperature >= 10 ? DESERT : STEPPE; // cold deserts are bare steppe
        if (rainMm < dryBelow) return temperature >= 18 ? SAVANNA : STEPPE;
        if (cold >= 18) { // tropical: no winter, only wet and dry seasons
            boolean drySeason = Math.abs(summerShare - 0.5f) > 0.25f;
            return drySeason ? (rainMm < 1500 ? SAVANNA : TROPICAL_SEASONAL_FOREST) : rainMm < 1800 ? TROPICAL_SEASONAL_FOREST : RAINFOREST;
        }
        if (cold < -3) return warm < 22 ? TAIGA : rainMm < 600 ? GRASSLAND : TEMPERATE_FOREST; // snowy winters; hot summers grow broadleaf forest
        return rainMm < 600 ? GRASSLAND : rainMm < 1800 ? TEMPERATE_FOREST : TEMPERATE_RAINFOREST;
    }

    /** iceCapBelow: planets from before continental climates used OLD_ICE_CAP_BELOW, and keep it so their biomes stay put. */
    public static Biome classify(float metres, float temperature, float rainMm, float iceCapBelow) {
        if (metres < 0) return temperature < -2 ? FROZEN_OCEAN : metres < -3000 ? DEEP_OCEAN : temperature > 24 ? WARM_OCEAN : OCEAN;
        if (metres > 2000 && temperature < 0) return SNOWY_PEAKS;
        if (metres > 3000) return ROCKY_PEAKS; // above the tree line
        if (temperature < iceCapBelow) return ICE_CAP;
        if (temperature < 0) return TUNDRA;
        if (temperature < 8) return rainMm < 300 ? STEPPE : TAIGA;
        if (temperature < 20) return rainMm < 250 ? DESERT : rainMm < 600 ? GRASSLAND : rainMm < 1800 ? TEMPERATE_FOREST : TEMPERATE_RAINFOREST;
        return rainMm < 300 ? DESERT : rainMm < 1000 ? SAVANNA : rainMm < 2000 ? TROPICAL_SEASONAL_FOREST : RAINFOREST;
    }
}
