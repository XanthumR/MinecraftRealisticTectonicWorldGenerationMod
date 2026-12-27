package com.realtectonics.sim;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Random;
import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.stream.IntStream;

/**
 * Plate tectonics on a cylinder: X wraps (east-west), Y is bounded (poles).
 * Each cell holds crust thickness; thickness above SEA_LEVEL is land.
 * Pure Java, no Minecraft classes, so the mod can reuse it unchanged.
 */
public final class Planet {
    public static final float OCEAN = 1.0f;       // old, cold oceanic crust
    public static final float RIDGE = 1.8f;       // fresh crust at spreading ridges
    public static final float CONTINENT = 4.0f;
    public static final float SEA_LEVEL = 2.5f;
    public static final float MAX_CRUST = 12f;     // thicker crust collapses under its own weight: plateaus, not spikes
    static final float OCEAN_AGING = 0.004f;      // ridges sink as they move away
    static final float SUBDUCTION_UPLIFT = 0.15f; // volcanic arcs (Andes, Japan)
    static final float COLLISION_UPLIFT = 1.0f;   // continents never sink: all mass folds up (Himalaya)
    static final float DIFFUSION = 0.04f;         // hillslope creep; rivers do the rest, interleaved with the plates
    static final float THICK = 5.5f;             // format 112: crust units past which thickened continental crust flows sideways under its own weight (~1.5 km high): belts 2-4 cells wide, not one-cell walls
    static final float THICK_FLOW = 0.2f;         // format 112: share of the thickness difference past THICK a cell passes to a neighbour a step (with DIFFUSION under 1/4: stable)
    static final float SPIN_RIM = 0.15f;          // format 116: cells a step a plate's edge moves at most from its turning, so small plates turn faster (Iberia 35 deg, Corsica-Sardinia 30)
    static final int NEAR_ROWS = 4;               // format 116: rows a turned plate's crust may move in a step (MAX_SPEED, the turn, the shears' rounding), so compositing skips the rest
    static final float SPIN_MAX = 0.004f;         // format 116: radians a step the smallest plates turn at most (~70 deg in a 300-step run)
    static final float COLLISION_DRAG = 0.03f;    // per overlapping continent cell: a 50-cell front stops a plate in a few steps (format 109; 0.002 before, ~30 steps, and colliding continents ate each other: 30% land to 17% in 1200 steps)
    static final float OLD_OCEAN = OCEAN + 0.2f;  // ocean floor this cold and dense sinks at trenches
    static final float SLAB_PULL = 0.00025f;      // per trench cell; terminal speed = pull * trench length / drag
    static final float MANTLE_DRAG = 0.05f;       // without trenches pulling, a plate stops in ~60 steps
    static final float MAX_SPEED = 0.9f;          // step() assumes plates shift at most one cell per step
    static final float MIN_PLATE_FRACTION = 1 / 400f; // smaller plates weld onto a neighbour
    static final float RIFT_SPEED = 0.3f;         // how hard the two halves of a rifted plate push apart
    static final float SPLIT_STRETCH = 0.4f; // format 110: back-arc stretching (backArc, 0-1) at which the crust behind a trench tears through
    static final int SPLIT_CELLS = 40;            // cells that stretched before a plate tears, and the least a strip or what is left may hold
    static final int SPLIT_DEPTH = Planet.ARC_MAX + 1; // cells from the trench the torn-off strip reaches: the arc and its forearc
    static final float SPLIT_SPEED = 0.15f; // cells per step a young strip rolls back off its parent toward its trench, opening the sea behind it
    static final int SPLIT_LIFE = 70;             // steps it rolls back: ~SPLIT_SPEED x SPLIT_LIFE cells of sea (the Sea of Japan ~10 cells at Medium)
    static final float SPLIT_REACH = 0.05f; // blurred stretching that takes a cell near the trench into the strip: the whole stretched coast, not its strongest patches
    static final int SPLIT_EVERY = 5, SPLIT_GRACE = 150, SPLIT_GAP = 60; // steps between looks for a tear; steps a strip keeps its own plate before it may be welded on; steps between two tears
    static final float SUBDUCTION_MEMORY = 0.97f; // trench activity fades over ~30 steps: only live arcs erupt
    static final float ARC_ACTIVITY = 5;          // recent subduction needed for an arc behind it
    public static final float RIDGE_ACTIVITY = 2; // recent spreading that makes a cell a ridge axis (a gap opens every 1/speed steps)
    static final int ARC_MIN = 3, ARC_MAX = 6;    // cells from trench to volcanic arc (~150-250 km, as on Earth)
    static final float ARC_LAND = 0.5f;           // format 109: share of an arc's length that rises as islands; the rest stays straits between them
    static final float ARC_GROWTH = 0.1f;         // format 109: crust units a step the arc behind an active trench adds to thin crust, peaking mid-arc
    static final int ARC_SPACING = 10;            // cells between arc volcanoes; Earth's are closer, but this is a game
    static final int HOTSPOT_PERIOD = 20;         // steps between eruptions of a hotspot
    static final int HOTSPOT_GAP = 4;             // format 106: cells (128 blocks) a plate must carry a hotspot volcano off before the next one is born
    static final float RIFT_SPREAD = 0.1f;        // cells per step two plates must separate by to tear a continent
    static final int RIFT_VOLCANO_SPACING = 40;   // cells between rift volcanoes: one or two per rift, or their cones fill it
    static final float COLLISION_MEMORY = 0.998f; // folding is all but permanent: old belts like the Appalachians stay deformed
    static final float OROGENY_MEMORY = 0.98f;    // format 112: a belt counts as still rising for ~50 steps after its last collision
    static final float SEAM_SPACING = 85;         // format 166: cells between the middles of the old continents the supercontinent was welded from (at a 1024 scale)
    static final float SEAM_SHARE = 0.5f;         // format 166: of the seams between them that are still weak enough to rise again
    static final int SEAM_COAST = 5;              // format 166: cells from the sea nearer than which a seam doesn't rise; at full strength at three times that
    static final float SEAM_PUSH = 50;            // format 166: cells inland over which the push of a colliding or subducting edge fades by e (the Tian Shan ~1500 km from India's)
    static final float SEAM_OLD = 0.45f;          // format 166: of the full rise a seam keeps far from any push: an old worn range (the Urals)
    static final float SEAM_FADE = 16;            // format 166: cells either side over which a seam's rise fades out
    static final float SEAM_CRUST = 3;            // format 166: crust units a full-strength seam stands over the land when the plates stop
    static final int FAULT_WINDOW = 3;            // cells around a boundary cell that give the boundary its direction
    static final int FAULT_REACH = 4;             // cells either side of a strike-slip boundary its distance field reaches; past it, the field stops signing sides
    static final float FAULT_MIN_SLIP = 0.05f;    // cells per step of sliding that make a boundary a fault worth showing
    static final int BACKARC_FROM = ARC_MAX, BACKARC_TO = 16; // cells behind a trench where back-arc extension stretches the crust (the Aegean: ~150-600 km)
    static final float BACKARC_HOLD = 0.05f, BACKARC_RANGE = 0.25f; // cells per step: an overriding plate advancing on its trench faster than HOLD is squeezed, not stretched; fully stretched once it pulls away at RANGE - HOLD
    // The supercontinent cycle (Wilson 1966; Nance et al. 1988): one continent insulates the mantle beneath it, the
    // heat lifts and tears it apart, the pieces drift off, and in time the oceans between them close again.
    static final float MANTLE_FLOW = 0.06f;       // per step, on a plate that is all continent: terminal ~1.2 cells/step against MANTLE_DRAG, capped at MAX_SPEED
    static final float FLOW_NORTH_SOUTH = 0.5f;   // the flow's north-south share: crust carried across a pole is lost
    static final int DISPERSE_STEPS = 100;        // steps the pieces of a supercontinent drift apart before the oceans start closing
    static final int FINAL_DRIFT = 150;           // the last breakup this many steps before the end, so the planet is left with drifting continents
    static final float GATHERED = 1.2f;           // continents this close together (times the first supercontinent's spread) are one again
    static final float COAST_ROUGHNESS = 0.68f;   // noise persistence of the supercontinent: ragged coasts, peninsulas, islands
    static final float COAST_WARP = 120;          // cells the supercontinent's outline is pushed around: arms and bays, not a disc
    static final float SUPERCONTINENT_PLATES = 0.4f; // share of the plates born under the supercontinent: the pieces it breaks into
    static final float RIFT_ROUGHNESS = 0.6f;     // noise persistence of the ground plates grow through: how ragged their edges are
    static final float RIFT_RAGGED = 40;          // format 102: cells a plate edge through a continent is pushed per unit of rough noise (coast-like, ~15 typical, at a 1024 scale)
    /**
     * From format 62: Earth's plates by share of its surface, largest first (PB2002, Bird 2003, rounded): 7 major plates
     * (~80%), 9 minor ones (~15%), then microplates. A planet of N plates aims for the N largest, rescaled to the whole.
     */
    static final double[] EARTH_PLATES = {0.205, 0.115, 0.114, 0.109, 0.095, 0.090, 0.082,
            0.037, 0.031, 0.024, 0.017, 0.011, 0.010, 0.0095, 0.0064, 0.0059};
    static final double MICRO_FIRST = 0.0045, MICRO_RATIO = 0.86; // the microplates after them: shares falling geometrically
    static final float SHAPE_PULL = 0.7f;         // how strongly the supercontinent's crust gathers round its centre, against the noise

    public final int w, h;
    public final int scaleWidth; // cells round the planet its continents, plates and climate are sized for: w, or 1024 for Medium-sized continents on a bigger planet
    public final Plate[] plates;
    private double[] shares;     // from format 62: the share of the surface each plate slot aims for (plateShares); null on Earth
    public final float[] height; // composited crust thickness per global cell
    public final int[] owner;    // plate index per global cell
    public final float[] subduction; // recent subduction per cell: arc volcanoes rise behind active trenches
    public final float[] collision;  // recent continent-continent collision per cell: mountain belts, folded rock
    public float[] orogeny;          // format 112: collision over the last ~OROGENY_MEMORY steps only, the belts still rising when the plates stop; not saved, null until a step
    public final float[] spreading;  // recent new crust per cell: where plates pull apart, the axis of a mid-ocean ridge
    public final boolean earth;      // today's Earth (EarthData), not simulated: it never steps, and Hydrology takes its relief as it is
    private final float[] earthSlip; // Earth's fault slip from PB2002's transform faults, in place of strikeSlip's; null otherwise
    public final boolean[] earthLakes; // Earth's real lakes (Natural Earth); null otherwise
    private final boolean[] gap;     // cells this step's new crust fills
    private final Random rnd, volcanic; // separate streams, so volcanoes don't reshuffle the continents
    private float[] rough;              // format 102: zero-mean rough noise (coast persistence) that rifts through continents follow; null on Earth
    private float[] arcIslands;         // format 109: 0-1 per plate-local cell, where along an arc the crust grows: islands and the straits between; null on Earth
    final long seed;
    private final int[] hotspots;       // fixed in the mantle; plates drift over them
    private final float volcanism;      // how many volcanoes, relative to normal
    private final double[] colCos, colSin; // per map column: its angle around the planet, for averaging plate centroids
    private final List<int[]> seamounts = new ArrayList<>(); // {cell, plate, birth step}: hotspot volcanoes riding their plates
    private final List<int[]> seams = new ArrayList<>(); // format 166: {cell, plate, strength in thousandths}: old sutures riding their plates
    public float[] inland;           // format 166: 0-1 per cell, how strongly an old suture inside a continent rises again; null until settleSeams
    private int stepCount;
    private double centreX, centreY;      // the supercontinent that last broke up, or the meeting point while they gather
    private double[][] homes;             // with Medium-sized continents: {x, y} of each first supercontinent, which its pieces drift away from; null otherwise
    private boolean gathering;
    private int phaseStart, lastBreakup = Integer.MAX_VALUE; // step the current phase began; step of the planned final breakup
    private int lastSplit = Integer.MIN_VALUE / 2; // format 110: step the last back-arc strip tore off
    private Random spinRnd;                // format 116: each new plate's spin, its own stream so the rest draws the same
    private final double firstSpread;     // mean distance of continental cells from their centre in the first supercontinent

    public static final class Plate {
        static final int TILE = 64; // cells per side of a tile of crust, a power of two; tiles never held stay null, so ~250 plates fit on a Huge planet
        private final float[][] tiles; // plate-local frame in TILE x TILE tiles; 0 (or a null tile) = no crust here
        private final int tilesX;
        final boolean[] rowHasCrust; // per local row: false means that whole row is empty, so compositing skips it
        final boolean[] nearRow;     // format 116, per global row: a turned plate may hold crust there (its rows run aslant)
        float ox, oy;        // offset of local frame in global cells
        int oxi, oyi;
        float vx, vy;        // cells per step, |v| < 1
        int born = Integer.MIN_VALUE / 2; // format 110: step a back-arc strip broke off as this plate; long ago for the rest
        int parent = -1;     // format 110: while young, the plate a back-arc strip tore from; -1 for the rest
        float pullX, pullY;  // format 110: unit direction toward the strip's trench, which it rolls back along
        float ang, spin;     // format 116: radians the plate has turned (counter-clockwise on the map) and turns a step
        float tn, sn;        // format 116: tan(-ang/2) and sin(-ang), the shears that turn a global cell back into the frame
        int px, py;          // format 116: the local cell the plate turns about: its middle when its frame was laid

        Plate(int width, int height, float vx, float vy) {
            tilesX = width / TILE;
            tiles = new float[tilesX * Math.ceilDiv(height, TILE)][];
            rowHasCrust = new boolean[height];
            nearRow = new boolean[height];
            this.vx = vx;
            this.vy = vy;
        }

        float get(int lx, int ly) {
            float[] t = tiles[(ly / TILE) * tilesX + lx / TILE];
            return t == null ? 0 : t[(ly % TILE) * TILE + lx % TILE];
        }

        void set(int lx, int ly, float c) {
            int i = (ly / TILE) * tilesX + lx / TILE;
            if (tiles[i] == null) {
                if (c == 0) return;
                tiles[i] = new float[TILE * TILE];
            }
            tiles[i][(ly % TILE) * TILE + lx % TILE] = c;
        }

        void clearRow(int ly) {
            for (int tx = 0; tx < tilesX; tx++) {
                float[] t = tiles[(ly / TILE) * tilesX + tx];
                if (t != null) Arrays.fill(t, (ly % TILE) * TILE, (ly % TILE + 1) * TILE, 0);
            }
        }

        void clear() {
            Arrays.fill(tiles, null);
        }
    }

    public Planet(int w, int h, int plateCount, long seed) {
        this(w, h, plateCount, PlanetSettings.DEFAULT.oceanFraction(), seed);
    }

    public Planet(int w, int h, int plateCount, float oceanFraction, long seed) {
        this(w, h, plateCount, oceanFraction, 1, seed);
    }

    /** volcanoes: 1 is Earth-like (for a game), 0 none, 2 twice as many arc volcanoes and hotspots. */
    public Planet(int w, int h, int plateCount, float oceanFraction, float volcanoes, long seed) {
        this(w, h, plateCount, oceanFraction, volcanoes, w, seed);
    }

    /**
     * scaleWidth: the width the continents, plates and climate are sized for. Below w, the planet is a bigger one with
     * Medium-sized continents: (w / scaleWidth)² supercontinents, each its own share of plates, as if that many Medium
     * planets lay side by side, but one sphere with no seams. Plate motion, arcs and rifts are per cell already.
     */
    public Planet(int w, int h, int plateCount, float oceanFraction, float volcanoes, int scaleWidth, long seed) {
        this.w = w;
        this.h = h;
        this.scaleWidth = scaleWidth;
        volcanism = volcanoes;
        colCos = new double[w];
        colSin = new double[w];
        for (int x = 0; x < w; x++) {
            colCos[x] = Math.cos(2 * Math.PI * x / w);
            colSin[x] = Math.sin(2 * Math.PI * x / w);
        }
        this.seed = seed;
        earth = false;
        earthSlip = null;
        earthLakes = null;
        rnd = new Random(seed);
        height = continents(oceanFraction, rnd);
        rough = Noise.fbm(w, h, scaleWidth / 32, 2, new Random(seed * 131 + 3), COAST_ROUGHNESS); // own stream: same continents and plates
        float mean = 0;
        for (float v : rough) mean += v / rough.length;
        for (int g = 0; g < rough.length; g++) rough[g] -= mean;
        arcIslands = Noise.fbm(w, h, Math.max(8, scaleWidth / 64), 4, new Random(seed * 53 + 5)); // own stream too; islands of a few cells, no specks
        float[] sorted = arcIslands.clone();
        Arrays.sort(sorted);
        float from = sorted[(int) (sorted.length * (1 - ARC_LAND))], to = sorted[(int) (sorted.length * Math.min(0.99, 1 - ARC_LAND + 0.1))];
        for (int g = 0; g < arcIslands.length; g++) arcIslands[g] = Math.clamp((arcIslands[g] - from) / (to - from), 0, 1);
        owner = growPlates(plateCount, rnd);
        raggedEdges(owner, g -> true);
        plates = new Plate[plateCount];
        for (int p = 0; p < plateCount; p++) {
            double angle = rnd.nextDouble() * Math.PI * 2, speed = 0.2 + rnd.nextDouble() * 0.6;
            plates[p] = new Plate(w, h, (float) (Math.cos(angle) * speed), (float) (Math.sin(angle) * speed));
        }
        for (int g = 0; g < w * h; g++) plates[owner[g]].set(g % w, g / w, height[g]);
        spinRnd = new Random(seed * 97 + 11);
        Centroids c0 = centroids();
        for (int p = 0; p < plateCount; p++) { // format 116: every plate turns a little about its middle
            plates[p].px = (int) c0.x()[p];
            plates[p].py = (int) Math.round(c0.y()[p]);
            setSpin(plates[p], c0.area()[p]);
        }
        double[] spread = continentSpread();
        firstSpread = spread[2];
        mantleFlow(1 / MANTLE_DRAG); // the breakup has begun: the pieces already move apart at their full pace
        markRows();
        subduction = new float[w * h];
        collision = new float[w * h];
        spreading = new float[w * h];
        gap = new boolean[w * h];
        volcanic = new Random(seed * 31 + 7);
        hotspots = new int[Math.round(Math.max(2, w * h / 131072f) * volcanism)]; // 4 on a medium planet
        for (int i = 0; i < hotspots.length; i++) // not under the ice caps
            hotspots[i] = volcanic.nextInt(w) + (int) (h * (0.15 + 0.7 * volcanic.nextDouble())) * w;
        weldSeams();
    }

    /**
     * Irregular plates of varied size: randomized flood fill from random seeds. From format 39 the fill crosses ground
     * of varying toughness, a fractal noise field, so plate edges (the rifts that later tear the continents) wander at
     * every scale like real rifts along old weak zones, instead of running as straight lines between seeds.
     */
    private int[] growPlates(int count, Random rnd) {
        float[] tough = Noise.fbm(w, h, scaleWidth / 16, 2, rnd, RIFT_ROUGHNESS);
        int[] own = new int[w * h];
        Arrays.fill(own, -1);
        double[] growth = new double[count], target = plateShares(count, regions());
        shares = target;
        int[] starts = new int[count];
        for (int p = 0; p < count; p++) {
            growth[p] = 1 / Math.sqrt(target[p]); // a plate's area goes about as 1 / growth²: low = big plate
            int start = rnd.nextInt(w * h);
            // From format 39 a share of the plates start inside the supercontinent, so it is always torn into pieces.
            // The largest come first, as Earth's continents ride its biggest plates.
            for (int tries = 0; p < SUPERCONTINENT_PLATES * count && height[start] < SEA_LEVEL && tries < 1000; tries++) start = rnd.nextInt(w * h);
            starts[p] = start;
        }
        // Each plate grows until it holds its share; the fastest would otherwise run over the slow ones. Ground walled in
        // by full plates then goes to whichever reaches it first, in a second round without limits.
        int[] area = new int[count];
        PriorityQueue<double[]> queue = new PriorityQueue<>((a, b) -> Double.compare(a[0], b[0]));
        for (int p = 0; p < count; p++) queue.add(new double[]{0, starts[p], p});
        for (int round = 0; round < 2; round++) {
            while (!queue.isEmpty()) {
                double[] e = queue.poll();
                int g = (int) e[1], p = (int) e[2];
                if (own[g] != -1 || round == 0 && area[p] >= target[p] * w * h) continue;
                own[g] = p;
                area[p]++;
                int x = g % w, y = g / w;
                for (int n : new int[]{Math.floorMod(x - 1, w) + y * w, (x + 1) % w + y * w, y > 0 ? g - w : -1, y < h - 1 ? g + w : -1})
                    if (n >= 0 && own[n] == -1) queue.add(new double[]{e[0] + growth[p] * (0.2 + tough[n] * tough[n]) * (1 + rnd.nextDouble()), n, p});
            }
            for (int g = 0; g < w * h; g++) {
                if (own[g] != -1) continue;
                int x = g % w, y = g / w;
                for (int n : new int[]{Math.floorMod(x - 1, w) + y * w, (x + 1) % w + y * w, y > 0 ? g - w : -1, y < h - 1 ? g + w : -1})
                    if (n >= 0 && own[n] != -1) queue.add(new double[]{0, g, own[n]});
            }
        }
        return own;
    }

    /**
     * From format 102 plate edges through continents are as ragged as the coasts, so a rift leaves capes, bays and
     * islands on both shores instead of a smooth curve: where two fronts of the plates' flood fill met, the fill's fine
     * noise averaged out along each path, and the rift coasts drawn across the supercontinent's ragged outline looked
     * cut with a knife. Each continental cell within reach of another plate's continental cell goes over to it where the
     * rough noise (signed by the pair, so it pushes one way) outruns its distance from the edge: the edge becomes the
     * level line of distance plus noise, as the coast is of shape plus noise. Cells go over only next to the plate they
     * join, so no piece of one plate is left adrift inside the other to plough through it as they part. Only cells
     * where moves(g) holds take part. Returns the cells that changed plate, nearest the edge first.
     */
    private int[] raggedEdges(int[] own, java.util.function.IntPredicate moves) {
        float scale = scaleWidth / 1024f, reach = RIFT_RAGGED * scale * 1.4f; // ~the noise's largest swing
        int[] dist = new int[w * h], other = new int[w * h], order = new int[w * h];
        Arrays.fill(dist, Integer.MAX_VALUE);
        int head = 0, tail = 0;
        for (int g = 0; g < w * h; g++) {
            if (height[g] < SEA_LEVEL || !moves.test(g)) continue;
            for (int n : neighbours(g))
                if (n >= 0 && own[n] != own[g] && height[n] >= SEA_LEVEL && moves.test(n)) { dist[g] = 0; other[g] = own[n]; order[tail++] = g; break; }
        }
        while (head < tail) { // distance from the edge within each plate, and the plate across it
            int g = order[head++];
            if (dist[g] + 1 > reach) continue;
            for (int n : neighbours(g))
                if (n >= 0 && dist[n] == Integer.MAX_VALUE && own[n] == own[g] && height[n] >= SEA_LEVEL && moves.test(n)) {
                    dist[n] = dist[g] + 1;
                    other[n] = other[g];
                    order[tail++] = n;
                }
        }
        IntStream.Builder moved = IntStream.builder();
        for (int i = 0; i < tail; i++) {
            int g = order[i], a = own[g], b = other[g];
            if (a == b || RIFT_RAGGED * scale * rough[g] * (a < b ? 1 : -1) <= dist[g] + 0.5f) continue;
            for (int n : neighbours(g)) if (n >= 0 && own[n] == b) { own[g] = b; moved.add(g); break; }
        }
        return moved.build().toArray();
    }

    /**
     * Format 166: the supercontinent was itself welded together from older continents, and the seams stay weak long after (the
     * Urals, the Central Asian belts inside Pangaea). Borders between scattered old cratons, their lines bent by noise;
     * a share of them still weak, stronger and weaker along their length.
     */
    private void weldSeams() {
        Random r = new Random(seed * 71 + 13); // own stream: same continents and plates
        float scale = scaleWidth / 1024f;
        int k = Math.round(w * h / (SEAM_SPACING * SEAM_SPACING * scale * scale));
        float[] cx = new float[k], cy = new float[k];
        for (int i = 0; i < k; i++) { cx[i] = r.nextFloat() * w; cy[i] = r.nextFloat() * h; }
        int base = scaleWidth / 16;
        float[] wx = Noise.fbm(w, h, base, 16, r), wy = Noise.fbm(w, h, base, 16, r), along = Noise.fbm(w, h, base / 2, 8, r);
        int[] craton = new int[w * h];
        IntStream.range(0, w * h).parallel().forEach(g -> {
            double best = Double.MAX_VALUE, x = g % w + 60 * scale * (wx[g] - 0.75), y = g / w + 60 * scale * (wy[g] - 0.75);
            for (int i = 0; i < k; i++) {
                if (Math.abs(y - cy[i]) >= best) continue; // most are too far north or south: 224 plates' worth of old continents on Huge
                double d = Math.hypot(dx(cx[i], x), y - cy[i]);
                if (d < best) { best = d; craton[g] = i; }
            }
        });
        for (int g = 0; g < w * h; g++) {
            if (height[g] < SEA_LEVEL) continue;
            for (int n : new int[]{(g % w + 1) % w + g / w * w, g + w < w * h ? g + w : g}) {
                int a = Math.min(craton[g], craton[n]), b = Math.max(craton[g], craton[n]);
                if (a == b || new Random(seed * 31 + a * 7919L + b).nextInt(1000) >= 1000 * SEAM_SHARE) continue;
                seams.add(new int[]{g, owner[g], (int) (1000 * Math.clamp(0.75f + 1.2f * (along[g] - 0.8f), 0.3f, 1))});
                break;
            }
        }
    }

    /**
     * When the plates stop: seams well inside a continent are squeezed up again by the push of its colliding and
     * subducting edges, the harder the nearer (the Tian Shan behind India's collision); far from any push an old range
     * is still held up by its root (the Urals). Their rock is folded like any belt's.
     */
    void settleSeams() {
        inland = new float[w * h];
        int[] sea = cellsFrom(g -> height[g] < SEA_LEVEL), push = cellsFrom(g -> orogeny != null && orogeny[g] > 0.3f || subduction[g] > ARC_ACTIVITY);
        for (int[] s : seams) {
            int g = s[0];
            float deep = Math.clamp((sea[g] - SEAM_COAST) / (2f * SEAM_COAST), 0, 1), pushed = (float) Math.exp(-push[g] / (SEAM_PUSH * scaleWidth / 1024f));
            if (deep == 0) continue;
            inland[g] = Math.max(inland[g], deep * s[2] / 1000f * (SEAM_OLD + (1 - SEAM_OLD) * pushed));
            collision[g] = Math.max(collision[g], 3);
        }
        fadeOut(inland, w, h, SEAM_FADE);
        for (int g = 0; g < w * h; g++) {
            if (height[g] < SEA_LEVEL) inland[g] = 0;
            inland[g] *= inland[g] * Math.clamp(sea[g] / (2f * SEAM_COAST), 0, 1);
            if (inland[g] > 0) setLandHeight(g, Math.min(MAX_CRUST, height[g] + SEAM_CRUST * inland[g]));
        }
    }

    private int[] cellsFrom(java.util.function.IntPredicate source) {
        int[] dist = new int[w * h], queue = new int[w * h];
        Arrays.fill(dist, 9999);
        int n = 0;
        for (int g = 0; g < w * h; g++) if (source.test(g)) { dist[g] = 0; queue[n++] = g; }
        for (int i = 0; i < n; i++)
            for (int o : neighbours(queue[i])) if (o >= 0 && dist[o] == 9999) { dist[o] = dist[queue[i]] + 1; queue[n++] = o; }
        return dist;
    }

    /** Spreads each cell's value out, falling by 1 over fade cells; there and back, twice as the rows wrap. */
    static void fadeOut(float[] u, int w, int h, float fade) {
        for (int sweep = 0; sweep < 4; sweep++)
            for (int k = 0; k < u.length; k++) {
                int g = sweep % 2 == 0 ? k : u.length - 1 - k, y = g / w;
                for (int dy = -1; dy <= 1; dy++)
                    for (int dx = -1; dx <= 1; dx++)
                        if (y + dy >= 0 && y + dy < h) u[g] = Math.max(u[g], u[Math.floorMod(g % w + dx, w) + (y + dy) * w] - (dx != 0 && dy != 0 ? 1.4142f : 1) / fade);
            }
    }

    /** The four neighbours of cell g, -1 past a pole; X wraps. */
    private int[] neighbours(int g) {
        int x = g % w, y = g / w;
        return new int[]{Math.floorMod(x - 1, w) + y * w, (x + 1) % w + y * w, y > 0 ? g - w : -1, y < h - 1 ? g + w : -1};
    }

    /** Supercontinents on this planet: one, or one per Medium planet's worth of surface. */
    private int regions() {
        return (w / scaleWidth) * (w / scaleWidth);
    }

    /** As below for each of regions Medium planets' worth: each share regions times over, largest first. */
    static double[] plateShares(int count, int regions) {
        if (regions == 1) return plateShares(count);
        double[] one = plateShares(Math.ceilDiv(count, regions)), s = new double[count];
        double sum = 0;
        for (int p = 0; p < count; p++) sum += s[p] = one[p / regions];
        for (int p = 0; p < count; p++) s[p] /= sum;
        return s;
    }

    /** Share of the surface each of count plates aims for, largest first: Earth's largest count plates, rescaled. */
    public static double[] plateShares(int count) {
        double[] s = new double[count];
        double sum = 0, micro = MICRO_FIRST;
        for (int p = 0; p < count; p++) {
            s[p] = p < EARTH_PLATES.length ? EARTH_PLATES[p] : micro;
            if (p >= EARTH_PLATES.length) micro *= MICRO_RATIO;
            sum += s[p];
        }
        for (int p = 0; p < count; p++) s[p] /= sum;
        return s;
    }

    /**
     * The first supercontinent (a Pangaea): all the continental crust gathered in one landmass around a random centre,
     * its outline from rough fractal noise pushed around by two more noise fields, so it has arms, bays, peninsulas
     * and offshore islands instead of a smooth blob. oceanFraction of the planet starts as ocean. With Medium-sized
     * continents there is one such landmass in each Medium planet's worth of the map, each placed as a Medium planet's.
     */
    private float[] continents(float oceanFraction, Random rnd) {
        int base = scaleWidth / 8;
        float[] n = Noise.fbm(w, h, base, 2, rnd, COAST_ROUGHNESS), wx = Noise.fbm(w, h, base, 8, rnd), wy = Noise.fbm(w, h, base, 8, rnd);
        float norm = 0, wmean = 0;
        for (int cell = base; cell >= 2; cell /= 2) norm += (float) Math.pow(COAST_ROUGHNESS, Math.log((double) base / cell) / Math.log(2));
        for (int cell = base; cell >= 8; cell /= 2) wmean += 0.5f * (float) Math.pow(0.5, Math.log((double) base / cell) / Math.log(2));
        int k = w / scaleWidth, sh = h / k; // regions across and the height of one
        centreX = rnd.nextInt(scaleWidth);
        centreY = sh * (0.4 + 0.2 * rnd.nextDouble());
        if (k > 1) {
            homes = new double[k * k][];
            for (int i = 0; i < homes.length; i++)
                homes[i] = i == 0 ? new double[]{centreX, centreY} : new double[]{i % k * scaleWidth + rnd.nextInt(scaleWidth), i / k * sh + sh * (0.4 + 0.2 * rnd.nextDouble())};
        }
        double land = (1 - oceanFraction) * w * h / (k * k), a = Math.sqrt(land / (Math.PI * 0.75)), b = Math.min(0.75 * a, 0.4 * sh); // a little wider than tall
        float[] score = new float[w * h];
        for (int g = 0; g < w * h; g++) {
            int x = g % w, y = g / w;
            int sx = Math.floorMod(Math.round(x + COAST_WARP * (wx[g] - wmean)), w), sy = Math.clamp(Math.round(y + COAST_WARP * (wy[g] - wmean)), 0, h - 1);
            double d = Math.hypot(dx(centreX, x) / a, (y - centreY) / b);
            if (homes != null) for (double[] c : homes) d = Math.min(d, Math.hypot(dx(c[0], x) / a, (y - c[1]) / b));
            score[g] = n[sx + sy * w] / norm + SHAPE_PULL * (float) (1 - d);
        }
        float[] sorted = score.clone();
        Arrays.sort(sorted);
        float threshold = sorted[(int) (sorted.length * oceanFraction)];
        float[] crust = new float[w * h];
        for (int g = 0; g < crust.length; g++)
            crust[g] = score[g] > threshold ? CONTINENT + Math.min(1, (score[g] - threshold) * 3) : OCEAN + rnd.nextFloat() * 0.3f; // old shields stand low: mountains come from collisions
        return crust;
    }

    /**
     * Today's Earth on a w x h planet: real elevation and PB2002's plates, with the histories the rest of the
     * simulation reads (trenches and arcs, collision belts, ridges, fault slip) drawn from PB2002's boundary steps.
     * The plates do not move; climate, rivers, lakes and glaciers run on it as on any planet.
     */
    public static Planet earth(int w, int h, long seed) {
        return new Planet(w, h, seed, new EarthData(w, h));
    }

    private Planet(int w, int h, long seed, EarthData e) {
        this.w = w;
        this.h = h;
        scaleWidth = w;
        this.seed = seed;
        earth = true;
        volcanism = 1;
        colCos = new double[w];
        colSin = new double[w];
        for (int x = 0; x < w; x++) {
            colCos[x] = Math.cos(2 * Math.PI * x / w);
            colSin[x] = Math.sin(2 * Math.PI * x / w);
        }
        rnd = new Random(seed);
        volcanic = new Random(seed * 31 + 7);
        height = new float[w * h];
        for (int g = 0; g < w * h; g++) height[g] = SEA_LEVEL + fromMetres(e.elevation[g]);
        owner = e.plate.clone();
        plates = new Plate[e.plateCount];
        for (int p = 0; p < plates.length; p++) plates[p] = new Plate(w, h, 0, 0);
        for (int g = 0; g < w * h; g++) plates[owner[g]].set(g % w, g / w, height[g]);
        markRows();
        subduction = e.subduction;
        collision = e.collision;
        spreading = e.spreading;
        earthSlip = e.slip;
        earthLakes = e.lake;
        gap = new boolean[w * h];
        hotspots = new int[0]; // ponytail: Earth's hotspots (Hawaii, Iceland...) and volcanoes are not placed yet
        firstSpread = 0;
    }

    /** Where the continents are: {centre x, centre y, mean distance of continental cells from that centre}. */
    private double[] continentSpread() {
        double cs = 0, sn = 0, cy = 0, spread = 0;
        int n = 0;
        for (int g = 0; g < w * h; g++)
            if (height[g] >= SEA_LEVEL) { cs += colCos[g % w]; sn += colSin[g % w]; cy += g / w; n++; }
        if (n == 0) return new double[]{0, h / 2.0, 0};
        double cx = Math.floorMod((long) (Math.atan2(sn, cs) * w / (2 * Math.PI)), w);
        cy /= n;
        for (int g = 0; g < w * h; g++) if (height[g] >= SEA_LEVEL) spread += Math.hypot(dx(cx, g % w), g / w - cy);
        return new double[]{cx, cy, spread / n};
    }

    /** The planned length of the run: the last supercontinent breaks up FINAL_DRIFT steps before its end. */
    public void plan(int steps) {
        lastBreakup = Math.max(0, steps - FINAL_DRIFT);
    }

    /**
     * The mantle's slow push on the continents. While a supercontinent breaks up, each plate carrying continent is
     * driven away from its centre; after DISPERSE_STEPS the flow turns and draws them back toward their common centre,
     * closing the young oceans between them (as the Iapetus closed), until they are one again and the next breakup
     * begins. The push scales with the plate's share of continent: ocean plates move by slab pull alone.
     * With Medium-sized continents (homes) each piece drifts away from its own first supercontinent the whole run.
     * ponytail: no gathering there, so runs past ~350 steps never close their oceans; gather each home's pieces if wanted.
     */
    private void mantleFlow(double scale) {
        if (homes == null) {
            double[] where = continentSpread();
            boolean breakup = gathering && (where[2] < GATHERED * firstSpread || stepCount >= lastBreakup);
            if (breakup || !gathering && stepCount - phaseStart >= DISPERSE_STEPS && lastBreakup - stepCount > DISPERSE_STEPS) { // no time to gather: keep drifting
                gathering = !breakup;
                phaseStart = stepCount;
                if (breakup) lastBreakup = stepCount >= lastBreakup ? Integer.MAX_VALUE : lastBreakup;
                centreX = where[0];
                centreY = where[1];
            } else if (gathering) {
                centreX = where[0];
                centreY = h / 2.0; // continents meet at low latitudes, away from the poles
            }
        }
        int n = plates.length;
        double[] cos = new double[n], sin = new double[n], cy = new double[n];
        int[] cont = new int[n], area = new int[n];
        for (int g = 0; g < w * h; g++) {
            int p = owner[g];
            area[p]++;
            if (height[g] < SEA_LEVEL) continue;
            cos[p] += colCos[g % w];
            sin[p] += colSin[g % w];
            cy[p] += g / w;
            cont[p]++;
        }
        for (int p = 0; p < n; p++) {
            if (cont[p] == 0) continue;
            double px = Math.atan2(sin[p], cos[p]) * w / (2 * Math.PI), ddx = dx(centreX, px), ddy = cy[p] / cont[p] - centreY, len = Math.hypot(ddx, ddy);
            if (homes != null) for (double[] c : homes) { // the nearest home
                double hx = dx(c[0], px), hy = cy[p] / cont[p] - c[1];
                if (Math.hypot(hx, hy) < len) { ddx = hx; ddy = hy; len = Math.hypot(hx, hy); }
            }
            if (len < 1) continue;
            double push = (gathering ? -1 : 1) * MANTLE_FLOW * scale * cont[p] / (double) area[p] / len;
            setVelocity(plates[p], plates[p].vx + ddx * push, plates[p].vy + ddy * push * FLOW_NORTH_SOUTH);
        }
    }

    /** Elevation above sea level, in crust units, to metres. Non-linear so plains stay low and MAX_CRUST lands near Everest. */
    public static float metres(float e) {
        return e >= 0 ? 250 * (float) Math.pow(e, 1.6) : 2700 * e;
    }

    /** The inverse of metres(). */
    public static float fromMetres(float m) {
        return m >= 0 ? (float) Math.pow(m / 250, 1 / 1.6) : m / 2700;
    }

    private float crustAt(Plate p, int gx, int gy) {
        int l = local(p, gx, gy);
        return p.get(l % w, l / w);
    }

    private void setCrust(Plate p, int gx, int gy, float c) {
        int l = local(p, gx, gy);
        p.set(l % w, l / w, c);
    }

    /**
     * Format 116: the plate-local cell (lx + ly * w) under global cell (gx, gy): the frame's offset, then turned back
     * by the plate's angle about its pivot in three shears (Paeth 1986). Each shear moves whole rows or columns round
     * the wrap, so the map is one to one: no crust doubled or lost however far a plate turns, and rows stay
     * independent for compositing. Plates turn as they do on a sphere about their Euler poles, so the motion changes
     * along a boundary: one end closing while the other slides past or opens (Pacific-North America).
     */
    private int local(Plate p, int gx, int gy) {
        int tx = Math.floorMod(gx - p.oxi, w), ty = Math.floorMod(gy - p.oyi, h);
        if (p.ang == 0) return tx + ty * w;
        int x = wrapW(tx - p.px), y = wrapH(ty - p.py);
        x = wrapW(x - Math.round(p.tn * y));
        y = wrapH(y + Math.round(p.sn * x));
        x = wrapW(x - Math.round(p.tn * y));
        return Math.floorMod(p.px + x, w) + Math.floorMod(p.py + y, h) * w;
    }

    /** Format 116: the inverse of local, the global cell over local cell l. */
    private int global(Plate p, int l) {
        int x = l % w, y = l / w;
        if (p.ang != 0) {
            x = wrapW(x - p.px);
            y = wrapH(y - p.py);
            x = wrapW(x + Math.round(p.tn * y));
            y = wrapH(y - Math.round(p.sn * x));
            x = wrapW(x + Math.round(p.tn * y)) + p.px;
            y += p.py;
        }
        return Math.floorMod(x + p.oxi, w) + Math.floorMod(y + p.oyi, h) * w;
    }

    private int wrapW(int v) {
        return Math.floorMod(v + w / 2, w) - w / 2;
    }

    private int wrapH(int v) {
        return Math.floorMod(v + h / 2, h) - h / 2;
    }

    /** Format 116: a plate's spin, random in sign and size, at most SPIN_RIM cells a step at its edge. */
    private void setSpin(Plate p, int area) {
        double r = Math.sqrt(Math.max(1, area) / Math.PI);
        p.spin = (float) Math.clamp((spinRnd.nextDouble() * 2 - 1) * SPIN_RIM / r, -SPIN_MAX, SPIN_MAX);
    }

    /** Format 116: how fast plate p moves at global cell g, its turning included, in cells a step. */
    private float velX(int p, int g) {
        Plate q = plates[p];
        return q.spin == 0 ? q.vx : q.vx - q.spin * wrapH(g / w - q.py - q.oyi);
    }

    private float velY(int p, int g) {
        Plate q = plates[p];
        return q.spin == 0 ? q.vy : q.vy + q.spin * wrapW(g % w - q.px - q.oxi);
    }

    /**
     * Format 116: lays a plate's crust afresh in an unturned frame (local = global) turning about (px, py), so a piece
     * rifted or torn off turns about its own middle, not the old plate's. A plate holds crust only where it owns the cell.
     */
    private void relay(int p, int px, int py) {
        Plate q = plates[p];
        float[] crust = new float[w * h];
        for (int g = 0; g < w * h; g++) if (owner[g] == p) crust[g] = crustAt(q, g % w, g / w);
        q.clear();
        q.ox -= q.oxi;
        q.oy -= q.oyi;
        q.oxi = q.oyi = 0;
        q.ang = q.tn = q.sn = 0;
        q.px = px;
        q.py = py;
        for (int g = 0; g < w * h; g++) if (crust[g] != 0) q.set(g % w, g / w, crust[g]);
    }

    public void step() {
        List<int[]> riders = new ArrayList<>(seamounts);
        riders.addAll(seams);
        int[] riding = new int[riders.size()]; // each hotspot volcano's and old seam's cell on its plate, before the plates move
        for (int i = 0; i < riding.length; i++) riding[i] = local(plates[riders.get(i)[1]], riders.get(i)[0] % w, riders.get(i)[0] / w);
        for (Plate p : plates) {
            p.ox += p.vx;
            p.oy += p.vy;
            p.oxi = Math.round(p.ox);
            if (p.spin != 0) { // format 116
                p.ang += p.spin;
                p.tn = (float) Math.tan(-p.ang / 2);
                p.sn = (float) Math.sin(-p.ang);
            }
            int noy = Math.round(p.oy);
            if (noy != p.oyi) {
                // The local frame is a torus but the poles are not: drop the row that wrapped across them.
                // ponytail: crust is destroyed/created at the poles; fine while poles are ice caps
                int gy = noy < p.oyi ? h - 1 : 0;
                p.oyi = noy;
                if (p.ang == 0) p.clearRow(Math.floorMod(gy - noy, h));
                else for (int x = 0; x < w; x++) { int l = local(p, x, gy); p.set(l % w, l / w, 0); } // the turned frame's cells there
            }
        }
        // Hotspot volcanoes ride their plate; off the poles they are gone.
        for (int i = 0; i < riding.length; i++) {
            int[] s = riders.get(i);
            int g = global(plates[s[1]], riding[i]);
            if (Math.abs(g / w - s[0] / w) > h / 2) s[1] = -1;
            else s[0] = g;
        }
        seamounts.removeIf(s -> s[1] < 0);
        seams.removeIf(s -> s[1] < 0);
        // Rows are independent: each global cell maps to a distinct local cell of every plate.
        AtomicIntegerArray collisions = new AtomicIntegerArray(plates.length);
        int[] area = new int[plates.length];
        for (int o : owner) area[o]++;
        if (orogeny == null) orogeny = new float[w * h];
        IntStream.range(0, h).parallel().forEach(y -> compositeRow(y, collisions, area));
        spreadEvenly();
        growArcs();
        // Continents are too buoyant to subduct, so colliding plates grind to a halt instead of eating each other.
        for (int p = 0; p < plates.length; p++) {
            float drag = 1 / (1 + COLLISION_DRAG * collisions.get(p));
            plates[p].vx *= drag;
            plates[p].vy *= drag;
            plates[p].spin *= drag; // format 116: a collision brakes the turning too
        }
        float[] next = height.clone();
        IntStream.range(0, h).parallel().forEach(y -> diffuseRow(y, next));
        System.arraycopy(next, 0, height, 0, height.length);
        seamounts.removeIf(s -> owner[s[0]] != s[1]); // subducted or overridden with their crust
        seams.removeIf(s -> owner[s[0]] != s[1] || height[s[0]] < SEA_LEVEL);
        Centroids c = centroids();
        slabPull(c);
        mantleFlow(1);
        for (Plate q : plates) { // format 110: a young back-arc strip rolls back off the plate it tore from, the sea behind it widening; then moves with it, so the sea stays open
            if (q.parent < 0) continue;
            float roll = stepCount - q.born < SPLIT_LIFE ? SPLIT_SPEED : 0;
            setVelocity(q, plates[q.parent].vx + q.pullX * roll, plates[q.parent].vy + q.pullY * roll);
        }
        for (int i = 0; recyclePlate(c) && ++i < regions(); ) c = centroids(); // one per Medium planet's worth of plates, so each continent rifts as often
        if (stepCount % SPLIT_EVERY == 0 && stepCount - lastSplit >= SPLIT_GAP) splitBackArc();
        for (int[] s : seams) s[1] = owner[s[0]];
        for (int[] s : seamounts) s[1] = owner[s[0]]; // a rift or merger hands them to the plate now under them
        if (++stepCount % HOTSPOT_PERIOD == 0)
            for (int g : hotspots) { // format 106: a plate that hasn't carried the last volcano HOTSPOT_GAP away feeds it again: one bigger shield, not a heap of cones
                int[] near = null;
                for (int[] s : seamounts) if (s[1] == owner[g] && Math.hypot(dx(s[0] % w, g % w), s[0] / w - g / w) < HOTSPOT_GAP) near = s;
                if (near != null) near[2] = stepCount;
                else seamounts.add(new int[]{g, owner[g], stepCount});
            }
        markRows();
    }

    /** A plate has crust exactly where it owns the cell (compositing zeroes every loser), so ownership says which rows hold any. */
    private void markRows() {
        for (Plate p : plates) { Arrays.fill(p.rowHasCrust, false); Arrays.fill(p.nearRow, false); }
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                Plate p = plates[owner[x + y * w]];
                p.rowHasCrust[Math.floorMod(y - p.oyi, h)] = true;
                for (int k = Math.max(0, y - NEAR_ROWS); k <= Math.min(h - 1, y + NEAR_ROWS); k++) p.nearRow[k] = true;
            }
    }

    /** 1 on cells of old ocean floor diving under a plate that closes on it now: where a trench runs (Peru-Chile, Japan). */
    public float[] trenches() {
        float[] trench = new float[w * h];
        for (int y = 0; y < h - 1; y++)
            for (int x = 0; x < w; x++) {
                int g = x + y * w;
                for (int k = 0; k < 2; k++) { // east and south neighbours: each boundary once
                    int n = k == 0 ? (x + 1) % w + y * w : g + w, s = sinker(g, n);
                    if (s < 0) continue;
                    float closing = k == 0 ? velX(owner[g], g) - velX(owner[n], n) : velY(owner[g], g) - velY(owner[n], n);
                    if (closing > RIFT_SPREAD) trench[s] = 1;
                }
            }
        return trench;
    }

    /** 1 on land cells where two plates pull apart now: the floor of a young continental rift (East Africa). */
    public float[] rifts() {
        float[] rift = new float[w * h];
        for (int y = 0; y < h - 1; y++)
            for (int x = 0; x < w; x++) {
                int g = x + y * w;
                for (int k = 0; k < 2; k++) { // east and south neighbours: each boundary once
                    int n = k == 0 ? (x + 1) % w + y * w : g + w, a = owner[g], b = owner[n];
                    if (a == b || height[g] < SEA_LEVEL || height[n] < SEA_LEVEL) continue;
                    float apart = k == 0 ? velX(b, n) - velX(a, g) : velY(b, n) - velY(a, g);
                    if (apart > RIFT_SPREAD) rift[g] = rift[n] = 1;
                }
            }
        return rift;
    }

    /**
     * Strike-slip on cells at a plate boundary now: how fast the plate across the boundary slides past along it,
     * in cells per step (San Andreas, North Anatolian, Alpine Fault). The boundary's direction comes from the plate
     * cells around within FAULT_WINDOW, so a staircase of cells still reads as one straight fault.
     */
    public float[] strikeSlip() {
        if (earthSlip != null) return earthSlip.clone();
        float[] slip = new float[w * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int g = x + y * w, a = owner[g];
                boolean edge = false;
                for (int nb : new int[]{Math.floorMod(x - 1, w) + y * w, (x + 1) % w + y * w, y > 0 ? g - w : g, y < h - 1 ? g + w : g})
                    edge |= owner[nb] != a;
                if (!edge) continue;
                float nx = 0, ny = 0, vx = 0, vy = 0; // toward the other plate; its velocity, weighted the same
                for (int dy = -FAULT_WINDOW; dy <= FAULT_WINDOW; dy++)
                    for (int dx = -FAULT_WINDOW; dx <= FAULT_WINDOW; dx++) {
                        int yy = y + dy;
                        if (yy < 0 || yy >= h || dx == 0 && dy == 0) continue;
                        int nbc = Math.floorMod(x + dx, w) + yy * w, b = owner[nbc];
                        if (b == a) continue;
                        float k = 1f / (dx * dx + dy * dy);
                        nx += dx * k;
                        ny += dy * k;
                        vx += velX(b, nbc) * k;
                        vy += velY(b, nbc) * k;
                    }
                float len = (float) Math.hypot(nx, ny), wsum = 0;
                if (len == 0) continue;
                for (int dy = -FAULT_WINDOW; dy <= FAULT_WINDOW; dy++) // the same weights again, to average the velocity
                    for (int dx = -FAULT_WINDOW; dx <= FAULT_WINDOW; dx++) {
                        int yy = y + dy;
                        if (yy >= 0 && yy < h && !(dx == 0 && dy == 0) && owner[Math.floorMod(x + dx, w) + yy * w] != a) wsum += 1f / (dx * dx + dy * dy);
                    }
                float rx = vx / wsum - velX(a, g), ry = vy / wsum - velY(a, g); // the other side's motion, seen from this plate
                slip[g] = Math.abs(rx * ny - ry * nx) / len; // along the boundary; the rest opens a rift or builds a range
            }
        return slip;
    }

    /**
     * The zones around boundaries where plates slide past each other. [0]: signed distance in cells to the boundary,
     * up to FAULT_REACH, negative on the lower-numbered plate: its zero line is the fault's trace. [1]: the slip rate,
     * spread over the zone. Both blurred, so the trace runs as a smooth line instead of a staircase of cells.
     */
    public float[][] faultZones() {
        float[] slip = strikeSlip(), side = new float[w * h], rate = new float[w * h];
        int[] dist = new int[w * h], across = new int[w * h], queue = new int[w * h];
        Arrays.fill(dist, Integer.MAX_VALUE);
        Arrays.fill(side, FAULT_REACH);
        int n = 0;
        for (int g = 0; g < w * h; g++) {
            if (slip[g] < FAULT_MIN_SLIP) continue;
            int x = g % w, y = g / w;
            for (int nb : new int[]{Math.floorMod(x - 1, w) + y * w, (x + 1) % w + y * w, y > 0 ? g - w : g, y < h - 1 ? g + w : g})
                if (owner[nb] != owner[g]) across[g] = owner[nb];
            dist[g] = 0;
            rate[g] = slip[g];
            queue[n++] = g;
        }
        for (int i = 0; i < n; i++) { // outward through each plate, carrying the plate across and the slip
            int c = queue[i], x = c % w, y = c / w;
            side[c] = (owner[c] > across[c] ? 1 : -1) * (dist[c] + 0.5f); // the boundary lies half a cell out
            if (dist[c] == FAULT_REACH - 1) continue;
            for (int nb : new int[]{Math.floorMod(x - 1, w) + y * w, (x + 1) % w + y * w, y > 0 ? c - w : -1, y < h - 1 ? c + w : -1})
                if (nb >= 0 && dist[nb] == Integer.MAX_VALUE && owner[nb] == owner[c]) {
                    dist[nb] = dist[c] + 1;
                    across[nb] = across[c];
                    rate[nb] = 0; // only the boundary cells slip; the blur spreads it 2 cells, well inside the reach, so the field's far edge is no trace
                    queue[n++] = nb;
                }
        }
        Geology.blur(side, w, h);
        for (int pass = 0; pass < 2; pass++) Geology.blur(rate, w, h);
        return new float[][]{side, rate};
    }

    /**
     * Back-arc extension (format 75). Behind an active trench the overriding plate is squeezed where it advances on the
     * trench (the Andes), but where it holds back or pulls away, the sinking slab rolls back and the crust behind the arc
     * is stretched and breaks into fault blocks (the Aegean, the Sea of Japan). [0]: how stretched, 0-1, on land
     * BACKARC_FROM to BACKARC_TO cells behind the trench; [1]: straight distance in cells to the nearest trench cell, so
     * the faults can run along the trench. Both blurred. ponytail: none on Earth (its plates hold still); continental rifts
     * and collapsing old ranges (the Basin and Range) stretch too, and could feed the same field.
     */
    public float[][] backArc() {
        float[] stretch = new float[w * h], dist = new float[w * h];
        if (earth) return new float[][]{stretch, dist};
        int[] steps = new int[w * h], source = new int[w * h], queue = new int[w * h];
        Arrays.fill(steps, Integer.MAX_VALUE);
        int n = 0;
        for (int g = 0; g < w * h; g++) if (subduction[g] > ARC_ACTIVITY) { steps[g] = 0; source[g] = g; queue[n++] = g; }
        for (int i = 0; i < n; i++) { // inland through the overriding plate, remembering the trench cell each came from
            int c = queue[i], x = c % w, y = c / w;
            float tx = (float) dx(x, source[c] % w), ty = source[c] / w - y, len = (float) Math.hypot(tx, ty);
            dist[c] = len;
            if (len > 0 && height[c] >= SEA_LEVEL) {
                Plate p = plates[owner[c]];
                float advance = (velX(owner[c], c) * tx + velY(owner[c], c) * ty) / len; // toward the trench
                float zone = Math.clamp((len - BACKARC_FROM) / 2, 0, 1) * Math.clamp((BACKARC_TO - len) / 4, 0, 1);
                stretch[c] = zone * Math.clamp((BACKARC_HOLD - advance) / BACKARC_RANGE, 0, 1);
            }
            if (steps[c] == BACKARC_TO + 2) continue;
            for (int nb : new int[]{Math.floorMod(x - 1, w) + y * w, (x + 1) % w + y * w, y > 0 ? c - w : -1, y < h - 1 ? c + w : -1})
                if (nb >= 0 && steps[nb] == Integer.MAX_VALUE && owner[nb] == owner[c]) { steps[nb] = steps[c] + 1; source[nb] = source[c]; queue[n++] = nb; }
        }
        for (int pass = 0; pass < 2; pass++) { Geology.blur(stretch, w, h); Geology.blur(dist, w, h); }
        return new float[][]{stretch, dist};
    }

    /** Erosion lowered a land cell: the crust under it thins too. */
    void setLandHeight(int g, float crust) {
        height[g] = crust;
        setCrust(plates[owner[g]], g % w, g / w, crust);
    }

    /** Cells inland from an active trench, through the overriding plate, up to maxDist; MAX_VALUE beyond. */
    public int[] trenchDistance(int maxDist) {
        int[] dist = new int[w * h], queue = new int[w * h];
        Arrays.fill(dist, Integer.MAX_VALUE);
        int n = 0;
        for (int g = 0; g < w * h; g++) if (subduction[g] > ARC_ACTIVITY) { dist[g] = 0; queue[n++] = g; }
        for (int i = 0; i < n; i++) {
            int c = queue[i], x = c % w, y = c / w;
            if (dist[c] == maxDist) continue;
            for (int nb : new int[]{Math.floorMod(x - 1, w) + y * w, (x + 1) % w + y * w, y > 0 ? c - w : -1, y < h - 1 ? c + w : -1})
                if (nb >= 0 && dist[nb] == Integer.MAX_VALUE && owner[nb] == owner[c]) { dist[nb] = dist[c] + 1; queue[n++] = nb; }
        }
        return dist;
    }

    /** Arc volcanoes behind the trenches active now, plus every hotspot volcano still riding a plate. */
    public List<Volcano> volcanoes() {
        if (earth) return List.of(); // the real ones stand in the elevation already
        int[] dist = trenchDistance(ARC_MAX);
        List<Integer> candidates = new ArrayList<>();
        for (int g = 0; g < w * h; g++) if (dist[g] >= ARC_MIN && dist[g] <= ARC_MAX) candidates.add(g);
        Collections.shuffle(candidates, volcanic);
        List<Volcano> out = new ArrayList<>();
        double spacing = ARC_SPACING / Math.sqrt(volcanism); // twice the volcanoes along the same arcs
        for (int c : volcanism > 0 ? candidates : List.<Integer>of()) {
            boolean crowded = false;
            for (Volcano v : out)
                crowded |= Math.hypot(dx(v.u(), c % w), v.v() - c / w) < spacing;
            if (!crowded) out.add(new Volcano(c % w, c / w, false, 0, volcanic.nextFloat(), Float.NaN, Volcano.ARC_SPREAD));
        }
        for (int[] s : seamounts)
            out.add(new Volcano(s[0] % w, s[0] / w, true, stepCount - s[2], volcanic.nextFloat(), Float.NaN, Volcano.SHIELD_SPREAD));
        float[] rift = rifts(); // continental rifts have their volcanoes too (Kilimanjaro), more widely spaced
        for (int g = 0; g < rift.length && volcanism > 0; g++) {
            if (rift[g] == 0) continue;
            boolean crowded = false;
            for (Volcano v : out) crowded |= Math.hypot(dx(v.u(), g % w), v.v() - g / w) < RIFT_VOLCANO_SPACING / Math.sqrt(volcanism);
            if (!crowded) out.add(new Volcano(g % w, g / w, false, 0, volcanic.nextFloat(), Float.NaN, Volcano.ARC_SPREAD));
        }
        return out;
    }

    private record Centroids(double[] x, double[] y, int[] area) {}

    private Centroids centroids() {
        int n = plates.length;
        double[] cos = new double[n], sin = new double[n], cy = new double[n];
        int[] area = new int[n];
        for (int g = 0; g < w * h; g++) { // centroids; X is a circle, so average it as an angle
            int p = owner[g];
            cos[p] += colCos[g % w];
            sin[p] += colSin[g % w];
            cy[p] += g / w;
            area[p]++;
        }
        double[] cx = new double[n];
        for (int p = 0; p < n; p++) {
            cx[p] = Math.floorMod((long) (Math.atan2(sin[p], cos[p]) * w / (2 * Math.PI)), w);
            if (area[p] > 0) cy[p] /= area[p];
        }
        return new Centroids(cx, cy, area);
    }

    /** Wrapped east-west distance from a to b, in -w/2..w/2. */
    private double dx(double a, double b) {
        return Math.floorMod((long) (b - a + w / 2), w) - w / 2;
    }

    /** Old ocean floor sinking at a trench drags its plate toward that trench (Forsyth & Uyeda 1975). */
    private void slabPull(Centroids c) {
        double[] fx = new double[plates.length], fy = new double[plates.length];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int g = x + y * w;
                for (int k = 0; k < 2; k++) { // east and south neighbours: every boundary once
                    int nb = k == 0 ? (x + 1) % w + y * w : y < h - 1 ? g + w : -1;
                    if (nb < 0 || owner[nb] == owner[g]) continue;
                    int sink = sinker(g, nb);
                    if (sink < 0) continue;
                    int p = owner[sink];
                    double dx = dx(c.x[p], sink % w), dy = sink / w - c.y[p];
                    double len = Math.hypot(dx, dy);
                    if (len > 0) { fx[p] += dx / len; fy[p] += dy / len; }
                }
            }
        for (int p = 0; p < plates.length; p++)
            setVelocity(plates[p], plates[p].vx * (1 - MANTLE_DRAG) + fx[p] * SLAB_PULL, plates[p].vy * (1 - MANTLE_DRAG) + fy[p] * SLAB_PULL);
    }

    private static void setVelocity(Plate p, double vx, double vy) {
        double speed = Math.hypot(vx, vy), k = speed > MAX_SPEED ? MAX_SPEED / speed : 1;
        p.vx = (float) (vx * k);
        p.vy = (float) (vy * k);
    }

    /**
     * Keeps the plate count steady (the Wilson cycle): a plate subducted down to a sliver welds onto
     * the neighbour it touches most, and its slot is reused to rift the largest plate in two.
     */
    private boolean recyclePlate(Centroids c) {
        int dead = -1, largest = 0;
        for (int p = 0; p < plates.length; p++) {
            // From format 62 the slot rifts the plate furthest past its share, not simply the largest: halving the
            // largest every time a microplate died ground the big plates down until all were alike.
            if (shares == null ? c.area[p] > c.area[largest] : c.area[p] / shares[p] > c.area[largest] / shares[largest]) largest = p;
            // From format 62 a microplate is welded on only once it has shrunk to a quarter of its share: at a fixed
            // 1/400 Earth's microplates died at once, their slots split the largest plates, and all ended alike.
            double min = shares == null ? MIN_PLATE_FRACTION : Math.min(MIN_PLATE_FRACTION, shares[p] / 4);
            if (c.area[p] < w * h * min && stepCount - plates[p].born >= SPLIT_GRACE && (dead < 0 || c.area[p] < c.area[dead])) dead = p; // a young back-arc strip is left to drift off
        }
        if (dead < 0) return false;
        Plate d = plates[dead], big = plates[largest];

        weldOn(dead);

        // Rift: everything on one side of a wiggly line through the centroid moves to the reused slot.
        double angle = rnd.nextDouble() * Math.PI * 2, nx = Math.cos(angle), ny = Math.sin(angle);
        double phase = rnd.nextDouble() * Math.PI * 2, scale = scaleWidth / 1024.0;
        d.ox = big.ox;
        d.oy = big.oy;
        d.oxi = big.oxi;
        d.oyi = big.oyi;
        d.ang = big.ang; // format 116: the whole frame, turn and pivot too
        d.tn = big.tn;
        d.sn = big.sn;
        d.px = big.px;
        d.py = big.py;
        for (int g = 0; g < w * h; g++) {
            if (owner[g] != largest) continue;
            double dx = dx(c.x[largest], g % w), dy = g / w - c.y[largest], along = -dx * ny + dy * nx;
            double wiggle = 16 * scale * (Math.sin(along / (23 * scale) + phase) + 0.5 * Math.sin(along / (9 * scale) + 2 * phase));
            if (dx * nx + dy * ny + wiggle <= 0) continue;
            int l = local(big, g % w, g / w), lx = l % w, ly = l / w; // d has big's frame, so the same local cell
            d.set(lx, ly, big.get(lx, ly));
            big.set(lx, ly, 0);
            owner[g] = dead;
        }
        if (rough != null) { // format 102: a ragged rift where it crosses continent
            int split = dead, whole = largest;
            for (int g : raggedEdges(owner, k -> owner[k] == whole || owner[k] == split)) {
                int l = local(big, g % w, g / w), lx = l % w, ly = l / w;
                Plate to = owner[g] == split ? d : big, from = to == d ? big : d;
                to.set(lx, ly, from.get(lx, ly));
                from.set(lx, ly, 0);
            }
        }
        Centroids after = centroids(); // format 116: each half turns about its own middle, the new one at its own pace
        relay(dead, (int) after.x[dead], (int) Math.round(after.y[dead]));
        relay(largest, (int) after.x[largest], (int) Math.round(after.y[largest]));
        setSpin(d, after.area[dead]);
        d.parent = -1;
        setVelocity(d, big.vx + nx * RIFT_SPEED, big.vy + ny * RIFT_SPEED);
        setVelocity(big, big.vx - nx * RIFT_SPEED, big.vy - ny * RIFT_SPEED);
        return true;
    }

    /** The cell that subducts at the boundary between neighbours a and b, or -1. Same rule as compositeRow. */
    private int sinker(int a, int b) {
        int pa = owner[a], pb = owner[b];
        if (pa == pb) return -1;
        if (height[a] < OLD_OCEAN && (height[b] >= SEA_LEVEL || pb > pa)) return a;
        if (height[b] < OLD_OCEAN && (height[a] >= SEA_LEVEL || pa > pb)) return b;
        return -1;
    }

    /** Decide who owns each cell and resolve plate boundaries. */
    private void compositeRow(int y, AtomicIntegerArray collisions, int[] area) {
        int[] row = new int[plates.length], shift = new int[plates.length]; // local cell of x = 0 is (shift, row)
        int[] active = new int[plates.length]; // plates with any crust in this row, in index order
        int actives = 0;
        for (int p = 0; p < plates.length; p++) {
            int ly = Math.floorMod(y - plates[p].oyi, h);
            row[p] = ly;
            shift[p] = Math.floorMod(-plates[p].oxi, w);
            if (plates[p].ang != 0 ? plates[p].nearRow[y] : plates[p].rowHasCrust[ly]) active[actives++] = p; // a turned plate's rows run aslant: by the global rows it held
        }
        int[] present = new int[plates.length]; // plates with crust over this cell, in index order
        int[] at = new int[plates.length];      // each plate's local cell (lx + ly * w) under this one
        for (int x = 0; x < w; x++) {
            int g = x + y * w, best = -1, count = 0;
            float bestC = 0;
            boolean subducting = false, colliding = false;
            // Continents float on top. Between two oceanic plates the higher index wins, so a
            // whole plate subducts along the boundary instead of the plates shredding cell by cell.
            // Between two continents the plate that held the cell keeps it and the newcomer's crust folds up onto it:
            // continents are too buoyant to be overridden, so a plate driving into one piles a range up along the
            // suture (the Himalaya on Asia's side) and never cuts into it. The higher index used to win here too, so a
            // small plate, or a few-cell tooth of a larger one, sawed straight through a continent and left a channel
            // of new sea floor behind it. Where neither held it the larger plate takes it.
            for (int a = 0; a < actives; a++) {
                int p = active[a];
                at[p] = plates[p].ang == 0 ? wrapX(x + shift[p]) + row[p] * w : local(plates[p], x, y);
                float c = plates[p].get(at[p] % w, at[p] / w);
                if (c > 0) present[count++] = p;
                if (c > 0 && (best < 0 || bestC < SEA_LEVEL || c >= SEA_LEVEL && (owner[g] == p || owner[g] != best && area[p] >= area[best]))) { bestC = c; best = p; }
            }
            boolean spreads = best < 0;
            if (spreads) { // divergent: plates pulled apart, new crust wells up
                best = owner[g];
                bestC = RIDGE;
            } else {
                for (int i = 0; i < count; i++) { // convergent: the loser goes under
                    int p = present[i];
                    if (p == best) continue;
                    int lx = at[p] % w, ly = at[p] / w;
                    float c = plates[p].get(lx, ly);
                    if (c == 0) continue;
                    plates[p].set(lx, ly, 0);
                    if (c >= SEA_LEVEL) { // only a continent can win against a continent
                        bestC += c * COLLISION_UPLIFT;
                        colliding = true;
                        collisions.incrementAndGet(p);
                        collisions.incrementAndGet(best);
                    }
                    else {
                        subducting = true; // ocean crust diving under: feeds an arc of volcanoes inland
                        // ponytail: ocean-ocean subduction adds no uplift here (it streaked the sea floor); the arc volcanoes make those islands
                        if (bestC >= SEA_LEVEL) bestC += c * SUBDUCTION_UPLIFT;
                    }
                }
            }
            subduction[g] = subduction[g] * SUBDUCTION_MEMORY + (subducting ? 1 : 0);
            collision[g] = collision[g] * COLLISION_MEMORY + (colliding ? 1 : 0);
            orogeny[g] = orogeny[g] * OROGENY_MEMORY + (colliding ? 1 : 0);
            spreading[g] = spreading[g] * SUBDUCTION_MEMORY + (spreads ? 1 : 0);
            gap[g] = spreads;
            if (bestC < SEA_LEVEL) bestC = Math.max(OCEAN, bestC - OCEAN_AGING);
            bestC = Math.min(bestC, 2 * MAX_CRUST); // format 112: diffuseRow spreads it inland before MAX_CRUST; past twice that it vanishes
            int lb = plates[best].ang == 0 ? wrapX(x + shift[best]) + row[best] * w : local(plates[best], x, y);
            plates[best].set(lb % w, lb / w, bestC);
            owner[g] = best;
            height[g] = bestC;
        }
    }

    /**
     * New crust welling up between two plates freezes onto both, not just the one that moved off: each gap cell joins
     * the neighbouring plate whose edge there is older, so the flanks take turns and the ridge stays in the middle of
     * its ocean (the Mid-Atlantic Ridge), not stuck to the coast of the plate that stood still. Sequential, so the
     * result is the same on every run.
     */
    private void spreadEvenly() {
        for (int g = 0; g < w * h; g++) {
            if (!gap[g]) continue;
            int x = g % w, y = g / w, from = owner[g], to = from;
            float oldest = -1;
            for (int k = 0; k < 4; k++) {
                int ny = y + (k == 2 ? -1 : k == 3 ? 1 : 0);
                if (ny < 0 || ny >= h) continue;
                int n = Math.floorMod(x + (k == 0 ? -1 : k == 1 ? 1 : 0), w) + ny * w;
                if (gap[n]) continue;
                float age = height[n] >= SEA_LEVEL ? Float.MAX_VALUE : RIDGE - height[n]; // a continent's edge is the oldest of all
                if (age > oldest || age == oldest && owner[n] < to) { oldest = age; to = owner[n]; }
            }
            if (to == from) continue;
            setCrust(plates[from], x, y, 0);
            setCrust(plates[to], x, y, height[g]);
            owner[g] = to;
        }
    }

    /**
     * Format 109: arcs make new crust. Behind an active trench the diving slab's water melts the mantle, and the melt
     * thickens the overriding plate along the volcanic arc; where that plate is ocean the arc rises out of the sea as
     * a chain of islands (Japan, the Aleutians), light enough to count as continent from then on: it no longer dives,
     * and collisions weld it onto the continents as terranes. That is how Earth keeps its land while collisions
     * consume it; without it a 1200-step planet went from 30% land to 17%. Thick crust is left to the arc uplift.
     */
    private void growArcs() {
        int[] dist = trenchDistance(ARC_MAX);
        for (int g = 0; g < w * h; g++) {
            if (dist[g] < ARC_MIN || dist[g] > ARC_MAX || height[g] >= CONTINENT) continue;
            Plate p = plates[owner[g]];
            float peak = dist[g] > ARC_MIN && dist[g] < ARC_MAX ? 1 : 0.6f; // the arc's middle rows, so islands rise a few cells wide, not a one-cell thread
            if (arcIslands != null) peak *= arcIslands[local(p, g % w, g / w)]; // fixed to the plate, so an island keeps growing where it began
            height[g] = Math.min(CONTINENT, height[g] + ARC_GROWTH * peak);
            setCrust(p, g % w, g / w, height[g]);
        }
    }

    /** The dead plate's crust goes to the neighbour it touches most, and its slot is left empty. */
    private void weldOn(int dead) {
        Plate d = plates[dead];
        int[] contact = new int[plates.length];
        for (int g = 0; g < w * h; g++) {
            if (owner[g] != dead) continue;
            int x = g % w, y = g / w;
            for (int nb : new int[]{Math.floorMod(x - 1, w) + y * w, (x + 1) % w + y * w, y > 0 ? g - w : -1, y < h - 1 ? g + w : -1})
                if (nb >= 0 && owner[nb] != dead) contact[owner[nb]]++;
        }
        int host = 0;
        for (int p = 1; p < plates.length; p++) if (contact[p] > contact[host]) host = p;
        for (int g = 0; g < w * h; g++) {
            if (owner[g] != dead) continue;
            setCrust(plates[host], g % w, g / w, height[g]);
            owner[g] = host;
        }
        d.clear();
        d.ang = d.spin = d.tn = d.sn = 0; // format 116
        d.parent = -1;
        d.born = Integer.MIN_VALUE / 2; // the slot is no young strip any more
        for (Plate q : plates) if (q.parent == dead) q.parent = -1; // its strips go their own way
    }

    /**
     * Format 110: back-arc seas. Where the crust behind a trench is stretched hard (a trench rolling back, backArc), it
     * tears through: the strip on the trench side (the arc and its forearc) breaks off as its own plate and moves off
     * toward the trench, and the gap behind fills with new sea floor, a sea that widens as it goes (the Sea of Japan
     * opening behind Japan, the Tyrrhenian behind Calabria). The strip keeps its trench, so its arc keeps growing. The
     * plate count is fixed: the smallest other plate welds onto its neighbour to give the strip a slot. Thinning the
     * stretched crust in place could not open one: land creep refilled it, and only coasts sank.
     */
    private void splitBackArc() {
        float[] stretch = backArc()[0];
        int n = plates.length, torn = -1;
        int[] strong = new int[n], area = new int[n];
        for (int g = 0; g < w * h; g++) {
            area[owner[g]]++;
            if (stretch[g] >= SPLIT_STRETCH) strong[owner[g]]++;
        }
        for (int p = 0; p < n; p++)
            if (strong[p] >= SPLIT_CELLS && stepCount - plates[p].born >= SPLIT_GRACE && (torn < 0 || strong[p] > strong[torn])) torn = p;
        if (torn < 0) return;
        float[] reach = stretch.clone(); // the stretching spread a few cells trenchward, over the strip in front of it
        for (int pass = 0; pass < 3; pass++) Geology.blur(reach, w, h);
        int[] dist = trenchDistance(SPLIT_DEPTH);
        boolean[] strip = new boolean[w * h];
        int count = 0;
        double sx = 0, sy = 0, rx = 0, ry = 0, ax = -1; // the strip's and the rest's mean place, round the wrap from a point on the plate
        for (int g = 0; g < w * h; g++) {
            if (owner[g] != torn) continue;
            if (ax < 0) ax = g % w;
            double x = dx(ax, g % w), y = g / w;
            if (dist[g] <= SPLIT_DEPTH && reach[g] > SPLIT_REACH) { strip[g] = true; count++; sx += x; sy += y; }
            else { rx += x; ry += y; }
        }
        int rest = area[torn] - count;
        if (count < SPLIT_CELLS || rest < SPLIT_CELLS) return;
        int dead = -1;
        for (int p = 0; p < n; p++) if (p != torn && (dead < 0 || area[p] < area[dead])) dead = p;
        weldOn(dead);
        Plate d = plates[dead], big = plates[torn];
        d.ox = big.ox;
        d.oy = big.oy;
        d.oxi = big.oxi;
        d.oyi = big.oyi;
        d.ang = big.ang; // format 116: the whole frame, turn and pivot too
        d.tn = big.tn;
        d.sn = big.sn;
        d.px = big.px;
        d.py = big.py;
        for (int g = 0; g < w * h; g++) {
            if (!strip[g] || owner[g] != torn) continue;
            int l = local(big, g % w, g / w), lx = l % w, ly = l / w; // d has big's frame, so the same local cell
            d.set(lx, ly, big.get(lx, ly));
            big.set(lx, ly, 0);
            owner[g] = dead;
        }
        if (rough != null) { // a ragged tear where it crosses continent, as format 102's rifts
            int split = dead, whole = torn;
            for (int g : raggedEdges(owner, k -> owner[k] == whole || owner[k] == split)) {
                int l = local(big, g % w, g / w), lx = l % w, ly = l / w;
                Plate to = owner[g] == split ? d : big, from = to == d ? big : d;
                to.set(lx, ly, from.get(lx, ly));
                from.set(lx, ly, 0);
            }
        }
        Centroids after = centroids(); // format 116: the strip turns about its own middle as it rolls back (Japan's two halves swung opposite ways)
        relay(dead, (int) after.x[dead], (int) Math.round(after.y[dead]));
        relay(torn, (int) after.x[torn], (int) Math.round(after.y[torn]));
        setSpin(d, after.area[dead]);
        double ux = sx / count - rx / rest, uy = sy / count - ry / rest, len = Math.max(1e-6, Math.hypot(ux, uy)); // from the rest toward the strip: toward the trench
        setVelocity(d, big.vx + ux / len * SPLIT_SPEED, big.vy + uy / len * SPLIT_SPEED);
        d.born = stepCount;
        d.parent = torn;
        d.pullX = (float) (ux / len);
        d.pullY = (float) (uy / len);
        lastSplit = stepCount;
    }

    /** x in 0..2w-1 back into 0..w-1. */
    private int wrapX(int x) {
        return x >= w ? x - w : x;
    }

    /** Smooth within a plate so collisions make ranges, not one-cell spikes. Never across the coast, so continents keep their shape. */
    private void diffuseRow(int y, float[] next) {
        for (int x = 0; x < w; x++) {
            int g = x + y * w, p = owner[g];
            float sum = 0, thick = 0;
            boolean land = height[g] > SEA_LEVEL;
            for (int k = 0; k < 4; k++) {
                int n = k == 0 ? (x == 0 ? w - 1 : x - 1) + y * w : k == 1 ? (x == w - 1 ? 0 : x + 1) + y * w : k == 2 ? (y > 0 ? g - w : -1) : y < h - 1 ? g + w : -1;
                if (n >= 0 && owner[n] == p && (height[n] > SEA_LEVEL) == land) sum += height[n] - height[g];
                if (n >= 0 && owner[n] == p && land && height[n] > SEA_LEVEL) thick += Math.max(0, height[n] - THICK) - Math.max(0, height[g] - THICK);
            }
            next[g] = Math.min(MAX_CRUST, height[g] + DIFFUSION * sum + THICK_FLOW * thick);
            setCrust(plates[p], x, y, next[g]);
        }
    }
}
