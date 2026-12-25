package com.realtectonics.mod;

import com.mojang.serialization.MapCodec;
import com.realtectonics.sim.Terrain;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.SurfaceRules;

/**
 * Our ground for mods that read a world's noise settings instead of asking its generator. Distant Horizons' fast "Surface"
 * pass takes the height from final_density and the top block from surface_rule (noise_settings/planet.json); with a density
 * of 0 it drew the whole planet as sea until the full chunks came. Our own generation reads neither, but vanilla's carvers
 * ask the rule for a tunnel floor's top block: they pass their chunk, and still get plain grass.
 */
final class DistantGround {
    private DistantGround() {}

    static final int NEAR = 8; // blocks from our top within which the rule is asked about our land, not about a made-up flat one (tree samples)

    private static final int SIDE = 128; // columns, a power of two: a 64-block section and the chunks round it whose trees reach in

    /** Columns this thread looked at last, by position: the height search asks for one column up to 48 times, a slope for its neighbours'. */
    private static final class Cache {
        final long[] keys = new long[SIDE * SIDE];
        final Terrain.Column[] cols = new Terrain.Column[SIDE * SIDE];
        Terrain owner;
    }

    private static final ThreadLocal<Cache> CACHE = ThreadLocal.withInitial(Cache::new);

    static Terrain.Column column(Terrain terrain, int x, int z) {
        Cache c = CACHE.get();
        if (c.owner != terrain) {
            java.util.Arrays.fill(c.cols, null);
            c.owner = terrain;
        }
        long key = (long) x << 32 | z & 0xffffffffL;
        int slot = (x & SIDE - 1) + (z & SIDE - 1) * SIDE;
        if (c.cols[slot] == null || c.keys[slot] != key) {
            c.cols[slot] = terrain.coarseColumn(x, z); // no rockfall tiles nor fine valleys: this looks at land out to the horizon
            c.keys[slot] = key;
        }
        return c.cols[slot];
    }

    /** The column's top block: the ground, or the ice, lava, lake or river on it; the sea is left out, as it is added at sea level. */
    static int top(Terrain.Column c) {
        return Math.max(Math.max(c.ground(), c.ice()), Math.max(c.lava(), c.water() >= Terrain.SEA_Y ? c.water() : c.ground()));
    }

    /** Above 0 in the ground, below 0 over it, one per block. */
    enum Density implements DensityFunction.SimpleFunction {
        INSTANCE;

        static final MapCodec<Density> MAP_CODEC = MapCodec.unit(INSTANCE);
        private static final KeyDispatchDataCodec<Density> CODEC = KeyDispatchDataCodec.of(MAP_CODEC);

        @Override
        public double compute(FunctionContext at) {
            Terrain terrain = RealTectonics.terrainOrNull();
            return terrain == null ? 0 : top(column(terrain, at.blockX(), at.blockZ())) + 1 - at.blockY();
        }

        @Override public double minValue() { return -4096; }
        @Override public double maxValue() { return 4096; }
        @Override public KeyDispatchDataCodec<? extends DensityFunction> codec() { return CODEC; }
    }

    enum Rule implements SurfaceRules.RuleSource {
        INSTANCE;

        static final MapCodec<Rule> MAP_CODEC = MapCodec.unit(INSTANCE);
        private static final KeyDispatchDataCodec<Rule> CODEC = KeyDispatchDataCodec.of(MAP_CODEC);

        @Override
        public SurfaceRules.SurfaceRule apply(SurfaceRules.Context context) {
            if (context.chunk != null) return (x, y, z) -> TectonicChunkGenerator.PLAIN_TOP; // a carver
            return (x, y, z) -> {
                Terrain terrain = RealTectonics.terrainOrNull();
                Terrain.Column c = terrain == null ? null : column(terrain, x, z);
                if (c == null || Math.abs(y - top(c)) > NEAR) return TectonicChunkGenerator.PLAIN_TOP;
                return TectonicChunkGenerator.distantBlock(terrain, c, context.biome.get(), x, y, z);
            };
        }

        @Override public KeyDispatchDataCodec<? extends SurfaceRules.RuleSource> codec() { return CODEC; }
    }
}
