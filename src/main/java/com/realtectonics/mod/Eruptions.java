package com.realtectonics.mod;

import com.realtectonics.sim.Terrain;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRuleCategory;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleBuilder;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Eruptions in real time at the planet's still-active volcanoes, sized to each crater: the ground shakes harder and harder
 * (camera shake, dust off the ground), a blast tears across the crater, an ash column with lightning stands over it, a
 * lava fountain plays and bombs land on the flanks, and lava pours over the rim's low points as several rivers down every
 * side at once. When the eruption ends the lava cools to basalt, leaving fresh black flows. Not world generation: no
 * format flag; the gamerule turns the automatic ones off (`/tectonic erupt` still works).
 */
final class Eruptions {
    private Eruptions() {}

    static final GameRule<Boolean> RULE = GameRuleBuilder.forBoolean(true).category(GameRuleCategory.MISC)
            .buildAndRegister(Identifier.fromNamespaceAndPath(RealTectonics.MODID, "eruptions")); // /gamerule realtectonics:eruptions

    static final int NEAR = 160;            // blocks from a vent within which a player wakes it
    static final int MEAN_WAIT = 20 * 60;   // seconds a player near an active volcano waits for an eruption, on average
    static final int BLAST_AT = 200;        // ticks of rumbling, ever stronger, before the blast
    static final int ERUPT_FOR = 1800;      // ticks the vent erupts after the blast (90 s)
    static final int COOL_AFTER = 400;      // ticks after the vent quiets before the lava sets as rock
    static final int COOL_PER_TICK = 200;   // laid lava blocks set as rock per tick, so cooling never stalls the server
    static final int RAYS = 16;             // directions the crater's rim is found along
    static final int RIM_REACH = 200;       // blocks from the vent a rim is looked for
    static final int RIVERS = 5;            // lava rivers at most, from the rim's lowest points, at least 3 rays (~70°) apart
    static final int RIVER_LENGTH = 260;    // blocks a river runs at most
    static final int STEP_TICKS = 2;        // ticks per block a river's front advances
    static final float SHAKE_BLAST = 4;     // degrees the camera swings at the blast, beside the vent
    static final float SHAKE_ERUPT = 1;     // and while the vent erupts

    private static final List<Eruption> running = new ArrayList<>();

    /** A lava river: its front, the way over a notch still to flow, its length. */
    private static final class River {
        BlockPos front;
        final ArrayDeque<BlockPos> path = new ArrayDeque<>();
        int length;
        boolean done;

        final BlockPos vent;
        final double inside; // squared distance from the vent it never comes back within: it stays outside the rim

        River(BlockPos rim, BlockPos vent) {
            front = rim;
            this.vent = vent;
            double d = Math.max(0, Math.sqrt(dist2(rim.getX(), rim.getZ())) - 1);
            inside = d * d;
        }

        double dist2(int x, int z) {
            double dx = x - vent.getX(), dz = z - vent.getZ();
            return dx * dx + dz * dz;
        }
    }

    /** One eruption: the vent, the crater's radius, its age in ticks, the rivers, and the lava they laid (to cool). */
    private static final class Eruption {
        final BlockPos vent;
        final int radius, half; // crater radius; river half-width
        final List<River> rivers = new ArrayList<>();
        final Set<Long> visited = new HashSet<>();
        final List<BlockPos> laid = new ArrayList<>();
        int age, cooled;

        Eruption(BlockPos vent, int radius) {
            this.vent = vent;
            this.radius = radius;
            this.half = Math.clamp(1 + radius / 25, 2, 5);
        }
    }

    /** Starts an eruption at the vent column (x, z), if its ground is loaded. Returns false when it is not. */
    static boolean start(ServerLevel level, int x, int z) {
        if (!level.isLoaded(new BlockPos(x, 0, z))) return false;
        for (Eruption e : running) if (e.vent.distSqr(new BlockPos(x, e.vent.getY(), z)) < 64 * 64) return true;
        BlockPos vent = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
        // The rim along each ray: the highest ground before the land falls away outside.
        BlockPos[] rim = new BlockPos[RAYS];
        int[] reach = new int[RAYS];
        for (int k = 0; k < RAYS; k++) {
            double a = 2 * Math.PI * k / RAYS;
            rim[k] = vent;
            for (int r = 2; r <= RIM_REACH; r++) {
                int rx = x + (int) Math.round(r * Math.cos(a)), rz = z + (int) Math.round(r * Math.sin(a));
                if (!level.isLoaded(new BlockPos(rx, 0, rz))) break;
                int ry = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, rx, rz);
                if (ry > rim[k].getY()) { rim[k] = new BlockPos(rx, ry, rz); reach[k] = r; }
                else if (ry < rim[k].getY() - 8 && r > reach[k] + 4) break; // over the rim and going down
            }
        }
        int[] sorted = reach.clone();
        java.util.Arrays.sort(sorted);
        Eruption e = new Eruption(vent, Math.max(8, sorted[RAYS / 2]));
        // Rivers over the lowest points of the rim, spread round it.
        Integer[] byHeight = new Integer[RAYS];
        for (int k = 0; k < RAYS; k++) byHeight[k] = k;
        java.util.Arrays.sort(byHeight, (a, b) -> Integer.compare(rim[a].getY(), rim[b].getY()));
        List<Integer> chosen = new ArrayList<>();
        for (int k : byHeight) {
            if (chosen.size() >= RIVERS || reach[k] == 0) continue;
            boolean apart = true;
            for (int c : chosen) apart &= Math.min(Math.floorMod(k - c, RAYS), Math.floorMod(c - k, RAYS)) >= 3;
            if (apart) { chosen.add(k); e.rivers.add(new River(rim[k], vent)); }
        }
        running.add(e);
        return true;
    }

    /** The nearest active vent to (x, z), across the world's east-west wrap: {x, z, distance}, or null. */
    static int[] nearestVent(Terrain t, double x, double z) {
        int[] best = null;
        double bestD = Double.MAX_VALUE;
        for (int[] v : t.activeVents()) {
            double dx = Math.IEEEremainder(v[0] - x, t.circumference), dz = v[1] - z, d = Math.hypot(dx, dz);
            if (d < bestD) { bestD = d; best = new int[]{(int) Math.round(x + dx), v[1], (int) d}; }
        }
        return best;
    }

    static void tick(MinecraftServer server) {
        Terrain t = RealTectonics.terrainOrNull();
        ServerLevel level = server.getLevel(Level.OVERWORLD);
        if (t == null || level == null) return;
        if (level.getGameTime() % 20 == 0 && level.getGameRules().get(RULE)) // a player near a quiet active volcano may wake it
            for (ServerPlayer p : level.players()) {
                int[] v = nearestVent(t, p.getX(), p.getZ());
                if (v != null && v[2] < NEAR && level.getRandom().nextInt(MEAN_WAIT) == 0) start(level, v[0], v[1]);
            }
        for (Iterator<Eruption> it = running.iterator(); it.hasNext(); ) {
            Eruption e = it.next();
            if (!level.isLoaded(e.vent)) continue; // ponytail: waits while nobody is near; lost on a restart, its lava then stays lava
            if (step(level, e)) it.remove();
        }
    }

    /** One tick of an eruption; true when it is over. */
    private static boolean step(ServerLevel level, Eruption e) {
        RandomSource r = level.getRandom();
        double x = e.vent.getX() + 0.5, y = e.vent.getY(), z = e.vent.getZ() + 0.5;
        float size = e.radius / 25f; // 1 for a crater 50 blocks across
        int age = e.age++;
        if (age < BLAST_AT) { // the ground shakes ever harder: deep booms and the first steam
            float build = age / (float) BLAST_AT;
            if (age % 10 == 0) quake(level, e, 0.3f + 1.5f * build * build, 15);
            if (age % 30 == 0) level.playSound(null, x, y, z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 16, 0.3f + 0.2f * build);
            column(level, e, x, y, z, 0.3 + 0.5 * build, 4);
            return false;
        }
        if (age == BLAST_AT) blast(level, e, r, x, y, z, size);
        if (age < BLAST_AT + ERUPT_FOR) {
            if (age % 10 == 0) quake(level, e, SHAKE_ERUPT, 15);
            if (age < BLAST_AT + 200 && age % 25 == 0) burst(level, e, r, x, y, z, 2); // the first paroxysms
            column(level, e, x, y, z, 1, 10);
            if (age % 50 == 0) level.playSound(null, x, y, z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 16, 0.4f + 0.2f * r.nextFloat());
            for (int i = 0; i < Math.max(1, Math.round(size)); i++) {
                if (r.nextInt(5) == 0) bomb(level, r, x, y, z, 0.8 + 0.8 * size, 2.4, 1.2); // thrown high and far onto the flanks
                if (r.nextInt(8) == 0) bomb(level, r, x, y, z, 0.2, 3.2, 1.2);                 // the fountain, falling back in: a spatter cone grows
            }
            if (r.nextInt(40) == 0) lightning(level, r, x, y, z, e.radius);
            if (age % STEP_TICKS == 0) for (River v : e.rivers) flow(level, e, v);
            return false;
        }
        if (age < BLAST_AT + ERUPT_FOR + COOL_AFTER) { // the vent smokes on while the flows crust over
            if (age % 4 == 0) column(level, e, x, y, z, 0.2, 3);
            return false;
        }
        for (int i = 0; i < COOL_PER_TICK && e.cooled < e.laid.size(); i++) cool(level, r, e.laid.get(e.cooled++));
        return e.cooled >= e.laid.size();
    }

    /** The blast: explosions across the crater floor, a wall of explosion clouds, the loudest boom, the hardest shake. */
    private static void blast(ServerLevel level, Eruption e, RandomSource r, double x, double y, double z, float size) {
        level.explode(null, x, y, z, 8, true, Level.ExplosionInteraction.BLOCK);
        for (int i = 0; i < Math.min(8, Math.round(2 * size)); i++) {
            double a = r.nextDouble() * 2 * Math.PI, d = 0.6 * e.radius * Math.sqrt(r.nextDouble());
            int bx = (int) Math.round(x + d * Math.cos(a)), bz = (int) Math.round(z + d * Math.sin(a));
            level.explode(null, bx + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz), bz + 0.5, 6, true, Level.ExplosionInteraction.BLOCK);
        }
        burst(level, e, r, x, y, z, 4 + Math.round(6 * size));
        level.playSound(null, x, y, z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 32, 0.35f);
        level.playSound(null, x, y, z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, 32, 0.5f);
        quake(level, e, SHAKE_BLAST, 60);
        for (int i = 0; i < 20 + 20 * size; i++) bomb(level, r, x, y, z, 1 + size, 2.8, 1.4);
    }

    /** Explosion clouds over the crater and up the column: what makes a blast look as big as its volcano. */
    private static void burst(ServerLevel level, Eruption e, RandomSource r, double x, double y, double z, int count) {
        for (ServerPlayer p : level.players())
            for (int i = 0; i < count; i++) {
                double a = r.nextDouble() * 2 * Math.PI, d = 0.7 * e.radius * Math.sqrt(r.nextDouble());
                level.sendParticles(p, ParticleTypes.EXPLOSION_EMITTER, true, true, x + d * Math.cos(a), y + 2 + 30 * r.nextDouble(), z + d * Math.sin(a), 1, 0, 0, 0, 0);
            }
    }

    /**
     * The ground shakes for every player within reach, harder nearer the vent: their camera (Quake) and dust jumping off
     * the ground round their feet.
     */
    private static void quake(ServerLevel level, Eruption e, float strength, int ticks) {
        double reach = Math.max(256, 6 * e.radius);
        for (ServerPlayer p : level.players()) {
            double d = Math.sqrt(p.distanceToSqr(e.vent.getX(), p.getY(), e.vent.getZ()));
            if (d > reach) continue;
            float s = strength * (float) (1 - d / reach);
            if (ServerPlayNetworking.canSend(p, Quake.TYPE)) ServerPlayNetworking.send(p, new Quake(s, ticks));
            BlockState ground = level.getBlockState(p.blockPosition().below());
            if (!ground.isAir())
                level.sendParticles(p, new BlockParticleOption(ParticleTypes.BLOCK, ground), true, true, p.getX(), p.getY() + 0.1, p.getZ(), (int) (20 * s), 3, 0.1, 3, 0.2);
        }
    }

    /**
     * The ash column: dark ash clouds rising off the whole crater mouth (client/AshCloud, as many as the crater is big),
     * steam, lava spatter and falling ash, sent to every player within 512 blocks (longDistance).
     */
    private static void column(ServerLevel level, Eruption e, double x, double y, double z, double force, int count) {
        double w = Math.max(2, e.radius / 6.0) * force, mouth = 0.6 * e.radius;
        int clouds = (int) Math.ceil(force * (1 + e.radius / 10.0));
        for (ServerPlayer p : level.players()) {
            level.sendParticles(p, RealTectonics.ASH_CLOUD, true, true, x, y + 3, z, clouds, mouth / 2, 1, mouth / 2, 0);
            if (force < 1) level.sendParticles(p, ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, true, x, y + 2, z, 2 * count, w, 1, w, 0.08 * force); // pale steam before the blast
            level.sendParticles(p, ParticleTypes.LARGE_SMOKE, true, true, x, y + 6, z, count, 1.5 * w, 4, 1.5 * w, 0.1 * force);
            if (force >= 1) level.sendParticles(p, ParticleTypes.LAVA, true, true, x, y + 1, z, 8, w, 0.5, w, 0);
            level.sendParticles(p, ParticleTypes.ASH, true, true, x, y + 30, z, 8 * count, 4 * w, 14, 4 * w, 0);
        }
    }

    /** A lava bomb: a clot thrown out of the vent that lands as a block. out: horizontal speed; up: vertical; spread: randomness. */
    private static void bomb(ServerLevel level, RandomSource r, double x, double y, double z, double out, double up, double spread) {
        BlockPos at = BlockPos.containing(x + r.nextGaussian() * 2, y + 3, z + r.nextGaussian() * 2);
        if (!level.getBlockState(at).isAir()) return;
        BlockState s = r.nextInt(3) == 0 ? Blocks.MAGMA_BLOCK.defaultBlockState() : r.nextBoolean() ? Blocks.BLACKSTONE.defaultBlockState() : Blocks.BASALT.defaultBlockState();
        FallingBlockEntity b = FallingBlockEntity.fall(level, at, s);
        double a = r.nextDouble() * 2 * Math.PI, h = out * (0.5 + 0.5 * spread * r.nextDouble());
        b.setDeltaMovement(new Vec3(h * Math.cos(a), up * (0.8 + 0.4 * r.nextDouble()), h * Math.sin(a)));
        b.dropItem = false;
        b.setHurtsEntities(2, 20);
    }

    /** Lightning in the ash cloud, as in real eruption columns; it only flashes and booms, it sets nothing alight. */
    private static void lightning(ServerLevel level, RandomSource r, double x, double y, double z, int radius) {
        LightningBolt bolt = net.minecraft.world.entity.EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.TRIGGERED);
        if (bolt == null) return;
        double spread = Math.max(12, radius / 2.0);
        bolt.snapTo(x + r.nextGaussian() * spread, y + 25 + 25 * r.nextDouble(), z + r.nextGaussian() * spread);
        bolt.setVisualOnly(true);
        level.addFreshEntity(bolt);
    }

    /**
     * Advances a river's front one block, downhill to its lowest neighbour not yet flowed over. Where it can only climb (a
     * hollow) it fills like a pool and spills over the lowest notch round it (`spillPath`), as lava does. A river stops in
     * water (it sets there as stone and obsidian on its own), past RIVER_LENGTH, or in a hollow too big to fill.
     */
    private static void flow(ServerLevel level, Eruption e, River v) {
        if (v.done) return;
        BlockPos next = v.path.isEmpty() ? null : v.path.removeFirst();
        if (next == null) {
            int bestY = Integer.MAX_VALUE;
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++) {
                    int nx = v.front.getX() + dx, nz = v.front.getZ() + dz;
                    if ((dx != 0 || dz != 0) && !e.visited.contains(BlockPos.asLong(nx, 0, nz)) && v.dist2(nx, nz) >= v.inside && level.isLoaded(new BlockPos(nx, 0, nz))) {
                        int ny = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, nx, nz);
                        if (ny < bestY) { bestY = ny; next = new BlockPos(nx, ny, nz); }
                    }
                }
            if (next == null || bestY > v.front.getY()) { // only uphill: pool and spill over the rim
                v.path.addAll(spillPath(level, v, e.visited));
                next = v.path.isEmpty() ? null : v.path.removeFirst();
            }
        }
        FluidState there = next == null ? null : level.getFluidState(next.below());
        if (next == null || v.length >= RIVER_LENGTH || there.is(Fluids.WATER) || there.is(Fluids.FLOWING_WATER)) {
            if (next != null && there.is(Fluids.WATER)) level.setBlock(next, Blocks.LAVA.defaultBlockState(), 3); // into the water: it hisses and sets
            v.done = true;
            return;
        }
        e.visited.add(BlockPos.asLong(next.getX(), 0, next.getZ()));
        for (int dx = -e.half; dx <= e.half; dx++) // a broad sheet, not a thread: lava fills the ground beside its path as deep as the path
            for (int dz = -e.half; dz <= e.half; dz++) {
                if (dx * dx + dz * dz > e.half * e.half + 1) continue;
                int sx = next.getX() + dx, sz = next.getZ() + dz;
                if (!level.isLoaded(new BlockPos(sx, 0, sz))) continue;
                BlockPos s = new BlockPos(sx, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, sx, sz), sz);
                if (s.getY() > next.getY() || s.getY() < next.getY() - 3 || !level.getFluidState(s.below()).isEmpty()) continue;
                level.setBlock(s, Blocks.LAVA.defaultBlockState(), 3);
                e.laid.add(s);
            }
        v.front = next;
        v.length++;
    }

    static final int SPILL_CELLS = 20000;   // columns a pooling flow may search for its way out (a hollow ~80 blocks round)
    static final int SPILL_DROP = 3;         // blocks below the notch a column must stand to count as the way down

    /**
     * The way a pool at `from` spills: a priority flood over the surface, lowest columns first (then the nearest, so no
     * wandering on the flat), so the level rises until it reaches the lowest notch round the hollow; the first column found
     * SPILL_DROP below that notch is outside, and the path to it runs over the notch. Empty when the hollow is too big.
     */
    private static List<BlockPos> spillPath(ServerLevel level, River v, Set<Long> visited) {
        BlockPos from = v.front;
        PriorityQueue<long[]> open = new PriorityQueue<>((a, b) -> a[0] != b[0] ? Long.compare(a[0], b[0]) : Long.compare(a[2], b[2]));
        Map<Long, Long> parent = new HashMap<>();
        long start = BlockPos.asLong(from.getX(), from.getY(), from.getZ());
        parent.put(BlockPos.asLong(from.getX(), 0, from.getZ()), start);
        open.add(new long[]{from.getY(), start, 0});
        int notch = from.getY();
        for (int popped = 0; !open.isEmpty() && popped < SPILL_CELLS; popped++) {
            long[] c = open.poll();
            BlockPos p = BlockPos.of(c[1]);
            if (p.getY() <= notch - SPILL_DROP) { // over the notch and going down: walk back to the pool
                List<BlockPos> path = new ArrayList<>();
                for (long k = c[1]; k != start; k = parent.get(BlockPos.asLong(BlockPos.getX(k), 0, BlockPos.getZ(k)))) path.addFirst(BlockPos.of(k));
                return path;
            }
            notch = Math.max(notch, p.getY());
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++) {
                    int nx = p.getX() + dx, nz = p.getZ() + dz;
                    long key = BlockPos.asLong(nx, 0, nz);
                    if (parent.containsKey(key) || visited.contains(key) || v.dist2(nx, nz) < v.inside || !level.isLoaded(new BlockPos(nx, 0, nz))) continue;
                    int ny = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, nx, nz);
                    parent.put(key, c[1]);
                    open.add(new long[]{ny, BlockPos.asLong(nx, ny, nz), c[2] + 1});
                }
        }
        return List.of();
    }

    /** The lava round a laid source sets as rock: basalt, blackstone, and magma where the core is still hot. */
    private static void cool(ServerLevel level, RandomSource r, BlockPos source) {
        if (!level.isLoaded(source)) return; // ponytail: a flow in unloaded ground stays lava
        for (BlockPos p : BlockPos.betweenClosed(source.offset(-3, -3, -3), source.offset(3, 1, 3))) {
            if (!level.getFluidState(p).is(Fluids.LAVA) && !level.getFluidState(p).is(Fluids.FLOWING_LAVA)) continue;
            int roll = r.nextInt(8);
            level.setBlock(p, roll == 0 ? Blocks.MAGMA_BLOCK.defaultBlockState() : roll < 3 ? Blocks.BLACKSTONE.defaultBlockState() : Blocks.BASALT.defaultBlockState(), 2);
        }
    }
}
