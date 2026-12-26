package com.realtectonics.sim;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CancellationException;
import java.util.function.DoubleConsumer;
import java.util.function.IntPredicate;

/**
 * Rivers, lakes and fluvial erosion on the finished tectonic height map.
 * Stream power law solved implicitly (Braun & Willett 2013) on a depression-filled
 * surface (Priority-Flood, Barnes et al. 2014), so every drop of rain reaches the sea.
 */
public final class Hydrology {
    static final int[] DX = {-1, 0, 1, -1, 1, -1, 0, 1}, DY = {-1, -1, -1, 0, 0, 1, 1, 1};
    static final float ERODIBILITY = 0.01f;  // K in the stream power law
    static final float AREA_EXPONENT = 0.5f; // m; slope exponent n = 1 keeps the implicit solve exact
    static final float CREEP = 0.03f;         // hillslope diffusion per pass: soil creeping downhill keeps valleys apart
    static final float CREEP_FASTEST = 0.2f / CREEP; // format 117: times CREEP soft rock creeps at most: 4 neighbours at 4 x 0.2 stay under 1, past it the update swings into a checkerboard
    static final float CHANNEL_AREA = 50;     // flow above which water, not creep, shapes the ground: valley floors stay cut
    public static final float RIVER_AREA = 200; // flow before a stream counts as a river
    static final float MIN_EVAPORATION = 0.1f;  // metres per year off a lake surface near freezing (Siberia, Canada)
    static final float EVAPORATION_PER_DEGREE = 0.07f; // more per °C above that: ~2 m/yr on a hot desert lake
    static final float ROUTE_WANDER = 0.5f;     // how much chance bends water off the steepest way down: streams merge
    static final float COAST_RAMP = 6;          // cells over which land climbs from the shore to full height
    static final float RIFT_SINK = 0.7f;        // share of its height a rift floor drops between the faults (East Africa: 1500 m to ~500)
    static final float RIFT_SHOULDER = 300, RIFT_KEEL = 5; // metres the shoulders rise; the floor stays at least this far above the sea
    static final float FAULT_GOUGE = 8, FAULT_FULL_SLIP = 0.4f; // times faster crushed rock along a strike-slip fault erodes; slip (cells/step) for all of it
    static final float DOMES = 4;               // format 107: dome mountains on a Medium planet's worth of land
    static final int DOME_CALM = 8;             // cells a dome keeps from the coast, trenches, collision belts and rifts: deep in the craton
    static final float DOME_LOWLAND = 1000;     // metres: only on plains and low plateaus, not on a range
    static final float DOME_MIN = 4, DOME_MAX = 7;    // cells: half its length (the Black Hills ~100 km, the Adirondacks ~130, the Ozarks ~200; 1.2 km a block at Medium)
    static final int DOME_SPACING = 20;         // cells between dome middles
    static final float PLATEAUS = 3; // format 117: uplifted sedimentary plateaus on a Medium planet's worth of land (the Colorado, the Ozark-sized ones)
    static final float PLATEAU_MIN = 7, PLATEAU_MAX = 13; // format 117: cells, half its length (the Colorado Plateau ~600 km across; 1.2 km a block at Medium, 32 a cell)
    static final float PLATEAU_METRES = 3200; // format 117: metres a typical plateau was lifted, flat-lying beds and all (the Colorado Plateau 1.5-2 km)
    static final float PLATEAU_EDGE = 0.3f;     // format 117: of its radius, the rim over which a plateau rises to its full lift
    static final float PLATEAU_RAGGED = 0.25f;  // format 117: of its radius, how far its outline wanders in and out
    static final int PLATEAU_CALM = 5, PLATEAU_SPACING = 40; // format 117: cells a plateau's middle keeps from the coast; between plateau middles
    // Format 135: stalled rifts (Baikal, Tanganyika, Malawi). Where a continent is pulled apart slowly, without tearing
    // open into an ocean, the region swells over the hot mantle while the rift floor keeps sinking faster than the rivers
    // fill it, in basins a few hundred km long between sills that sink little, each holding its own deep lake. The plates
    // here tear a continent straight open (seed 777: 8 rift cells left at the end, all at coasts), so they are placed
    // like domes and plateaus, and sink and swell through the erosion passes while the rivers and lakes work on them.
    static final float STALLED_RIFTS = 2;      // on a Medium planet's worth of land
    static final float RIFT_HALF_MIN = 6, RIFT_HALF_MAX = 10;   // cells, half a rift's length (Baikal 636 km: ~8.5)
    static final float RIFT_HALF_WIDTH = 1.2f;  // cells, half the sinking floor's width (Baikal 80 km)
    static final float RIFT_SWELL = 15;        // metres a pass the region round a stalled rift swells
    static final float RIFT_SWELL_WIDTH = 5;    // cells either side the swell reaches
    static final float RIFT_LIFT = 20;          // metres a pass the shoulders beside the floor rise, as the floor sinks (Baikal's ranges 1-2 km over the water)
    static final float RIFT_SUBSIDE = 80;      // metres a pass a rift basin's middle sinks
    static final float RIFT_SILL = 0.6f;        // share of that the sills between its basins sink
    static final int RIFT_CALM = 3, RIFT_SPACING = 60; // cells the ends keep from the coast; between rift middles
    static final float DOME_METRES = 2500;      // how far a typical dome bowed the beds up at its middle (the Black Hills ~2.5 km; erosion takes about half back off the top)
    static final float VOLCANO_YOUTH = 0.33f;   // share of the erosion the volcanoes stand through: they are young beside the land
    // Format 134: fresh lava is so cracked that rain soaks in instead of running off, so a volcano wears down only as it
    // ages: Mauna Loa, still erupting, has no valleys; Kohala, long dead, is cut by amphitheatre valleys 1 km deep. Before,
    // every cone eroded alike, and a young shield's one-cell gullies came out as round bowls 150 blocks across.
    static final float YOUNG_LAVA = 0.1f;       // times the land's erosion rate on an erupting volcano's lava; rising to 1 as it dies
    static final float CAP_MIN = 300;       // format 117: metres uplifted platform stands at least before it has a caprock to protect it (the Colorado Plateau ~1.5-2 km)
    static final float CAP_THICK = 100; // format 117: metres of hard rock (sandstone, limestone) at the top of each bed, over its soft shale
    static final float CAP_BED = 250; // format 117: metres of each bed, hard over soft, stacked down through the platform (the Grand Staircase's)
    static final float CAP_HARD = 0.3f; // format 117: times as fast as other rock the hard beds wear
    static final float CAP_SOFT = 12;       // format 117: times as fast the shale wears once the caprock over it is gone
    static final float CAP_UNDERCUT = 80; // format 117: metres a neighbour lies below the caprock's base before the shale under its edge is worn out and it breaks off
    static final float CAP_UNDERMINED = 1; // format 117: times as fast an undercut edge of caprock wears: the cliff retreats
    static final float CAP_HUMID = 1500;  // format 117: mm of rain a year at which plants and soil halve the contrast (in powers): mesas are a dry land's
    static final float CAP_PATCHY = 0.8f; // format 117: how much the caprock's thickness and hardness vary in patches a few cells wide: the strong ones outlast the rest as mesas
    static final int CAP_PATCH = 128; // format 117: noise cells round a Medium planet for the caprock's patches (power of two)
    static final float BELT_UPLIFT = 0.1f;       // format 112: crust units a pass a still-active collision belt rises while the rivers cut it (0.3 ran belts into MAX_CRUST; 0.15 before format 159: wide belts wear slower, and at that rate stood 1.5x as high)
    static final float BELT_FULL = 1;           // format 112: Planet.orogeny (blurred) at which a belt rises at the full rate
    static final float BELT_FADE = 15;          // format 159: cells either side of a belt over which its rise fades out (as the square: a crest over long foothills; a straight fade stood up as a plateau)
    static final int BELT_REACH = 3;            // format 112: blurs of the suture's activity: how many cells inland the belt rises
    // Format 151: foreland basins. A range is heavy enough to bend the plate it stands on, so the land beside it sags into
    // a long trough that the range's own rubble fills: a low plain with the big rivers (the Ganges, the Po, the Persian Gulf).
    static final float FLEX_WIDTH = 5;       // cells, how far the plate bends (flexural parameter, ~200 km at Medium; the trough ends 2.4x as far out)
    static final float FLEX_SAG = 0.15f;       // metres of sag at the foot per metre of range a cell away, summed over the range
    static final float FLEX_MAX = 1000;        // metres the trough sinks at most over the whole erosion
    static final float FLEX_BACK = 0.35f;       // share of the sag on the range's own plate; the plate pushed under bends most (the Ganges plain on India's side)
    static final float FLEX_KEEL = 30;          // metres over the sea the filled trough stays, so it takes no land
    static final float FLEX_FILLS = 2;          // metres a pass a trough sinks at least for the range's rubble to fill its lakes
    static final float CALDERA_SINK = 0.4f;     // of a collapsing volcano's height its summit sinks by, at most Volcano.CALDERA_DEPTH
    static final float CONE_BLEND = 400;        // metres over which two overlapping volcanoes' slopes round into each other
    static final float SUPER_DEPTH = 600;       // metres a supervolcano's caldera block sinks (Toba's lake is 500 m deep)
    static final float SUPER_FILL = 0.5f;       // share of the sunken block's relief that ignimbrite and lake sediments level out
    static final float SUPER_FLOOR = 150;       // metres over the sea a caldera floor stays at least, so it holds a lake, not an inlet
    static final float SUPER_RIM = 250;         // metres the ignimbrite sheets raise the land at the rim, thinning out to SUPER_APRON radii
    static final float SUPER_APRON = 1.8f;      // of the caldera radius: where the ignimbrite sheets end
    static final float SUPER_SKIN = 0.3f;       // format 89: share of SUPER_RIM the sheets leave on ridges they flowed over
    static final float SUPER_PONDING = 600;     // format 89: metres the ash flows filled a valley at most
    static final float SUPER_WALL = 0.25f;      // of the radius: the wall from floor to rim
    static final float SUPER_DOME = 1.2f, SUPER_DOME_R = 0.45f, SUPER_DOME_OFF = 0.2f; // resurgent dome: of the depth it rises; its radius and offset, of the caldera's (Samosir)
    // Continental shelves: the drowned rim of a continent, shallow out to the shelf break, then the slope to the deep floor.
    static final float SHELF_MIN = 1, SHELF_MAX = 6; // cells wide on quiet (passive) coasts, by broad noise
    static final float ACTIVE_SHELF = 0.5f;     // cells: next to a trench the floor drops away almost at once (Chile, Japan)
    static final int ACTIVE_REACH = 4;          // cells from an active trench that count as an active margin
    static final float SHELF_DEPTH = 60, SHELF_BREAK = 180; // metres at the shore and at the outer edge
    static final float SLOPE = 2000;            // metres per cell down the continental slope
    static final float EARTH_LAKE_CUT = 30;     // metres a real lake (Earth planet) is cut below the flat water the elevation shows
    static final float RIDGE_CREST = -2300, RIDGE_FLANK = 16; // metres at a ridge's axis; cells its flanks take to sink to the old floor
    static final float TRENCH_FLOOR = -7500, TRENCH_HALF = 2; // metres at a trench's axis; cells from the axis to its rims
    // Ice Age glaciers: they left the U-shaped valleys, and where they cut down to the sea, the fjords.
    static final float ICE_AGE_COOLING = 8;     // °C colder at the last glacial maximum, at high latitudes
    static final float ICE_ACCUMULATION = -2;   // °C, ice-age annual mean: snow outlasts summer and builds glaciers
    static final float TYPICAL_SWING = 6;       // °C half-range the yearly-mean thresholds were tuned for: a maritime mid-latitude
    static final float ICE_REACH = 3;           // °C: glacier tongues flow down into this much warmth before melting
    static final float ICE_MIN_RAIN = 250;      // mm: drier land stayed bare, as Siberia and interior Alaska did
    static final float GLACIAL_EROSION = 3;     // glaciers deepen valleys this many times faster than rivers
    // From format 78: the Ice Age glaciers dug their troughs far below sea level near the coast (Sognefjord 1,300 m),
    // where the ice was thickest, and the sea flooded them when it melted. Erosion here stops at sea level, as rivers
    // do, so a glacial valley among mountains whose floor ends up this low, from the sea inward, stands for one (400 m left round bays at the coast). Before
    // it was 15 m: hardly any valley ended that low, and a planet had a few fjord cells, none in Norway on Earth.
    static final float FJORD_METRES = 1000;
    static final float FJORD_RELIEF = 350;      // metres within 3 cells: only valleys among mountains are fjords; lowland ones stay rivers
    public static final float GLACIER_AREA = 20; // flow that gathers enough ice to carve its own trough
    public static final byte GLACIATED = 1, FJORD = 2;
    // Format 134: ice flows by the slope of its own surface, not its bed's, so a glacier can scour its bed below the land
    // past its front, deepest where the most ice gathers; when it melts the hollow holds a lake: the Great Lakes, Como
    // (425 m), Geneva (310), Loch Ness, Finland's thousands. Before, erosion stopped at each cell's receiver, as a
    // river's does, so no glacier left a hollow and lakes stood a median 10 m deep.
    // Only trunk glaciers (flow GLACIER_AREA, scaled down below it) dig: thin ice in the high side valleys just follows its bed.
    static final float OVERDEEPEN = 300;        // metres at most the bed sinks below the land past the ice front
    static final float ICE_STEP = 50;           // metres a bed may lie below the next cell down (~2.4°: an overdeepening's back slope)
    static final float ICE_KEEL = 5;            // metres above the sea an inland bed stays, or it would join the ocean

    public final int w, h;
    public final float[] elevation; // relative to sea level
    public final float[] surface;   // water surface; above elevation where a lake sits
    public final int[] receiver;    // next cell downstream, -1 for sea and outlets
    public final float[] flow;      // rain from upstream, in cells x metres per year
    public final List<Volcano> volcanoes = new ArrayList<>(); // with their bases, as built into this landscape
    public final List<Dome> domes = new ArrayList<>(); // format 107: dome mountains bowed up in calm continent, before the erosion
    public float[] plateau;          // format 117: 0-1 per cell, how much of an uplifted sedimentary plateau's lift it got; null for none
    public final byte[] ice;        // 0, GLACIATED or FJORD: what the Ice Age glaciers did here
    private final boolean[] lake;
    private final float[] lakeLevel; // lake surface where lake is true: the spill level, or lower in a shrunken lake
    private final float[] sink;      // metres per year a lake evaporates, taken from the flow at its basin's outlet
    private final int[] order;      // outlets first, every cell after its receiver
    private final float[] rainMm;
    private final float[] warmth;
    private float[] swing;           // °C half the summer-winter range, or null: no seasons
    private long routeSeed;         // for the random weights in wander()
    private int count;
    private float erodibility = ERODIBILITY;
    private float[] iceFront;        // format 134: metres the land past each glacier cell's front stands, this pass
    private float[] riftMove;        // format 135: metres a pass each cell of a stalled rift rises (swell) or sinks (floor); null for none
    private float[] lavaRate;        // format 134: per cell, times the erosion rate of the volcano's rock on top; null before the cones or on Earth
    private float[] weakness;        // per cell, times faster the rock erodes: crushed along faults; null for all alike
    private float[] capTop, rockRate, capStrength; // format 117: metres the beds' top lay at (NaN: none); times faster the rock at the surface erodes this pass; the hard beds' patchy strength, ~1

    public Hydrology(Planet planet, float[] rainMm, int iterations, long seed) {
        this(planet, rainMm, new float[planet.w * planet.h], iterations, seed, done -> {});
    }

    /**
     * warmth: °C the oceans and continentality add to each cell, as Climate.anomaly; it moves the Ice Age ice too.
     * progress: 0..1 through the erosion passes; interrupting the thread cancels between passes.
     */
    public Hydrology(Planet planet, float[] rainMm, float[] warmth, int iterations, long seed, DoubleConsumer progress) {
        this(planet, rainMm, warmth, null, iterations, seed, progress);
    }

    /**
     * swing: °C half the summer-winter range per cell, as Climate.amplitude; null for no seasons. Ice Age glaciers then
     * need cool summers, not just a cold year, and lakes evaporate by the warmth of their summers.
     */
    public Hydrology(Planet planet, float[] rainMm, float[] warmth, float[] swing, int iterations, long seed, DoubleConsumer progress) {
        this(planet.w, planet.h, rainMm, warmth);
        this.swing = swing;
        routeSeed = seed;
        int n = w * h;
        // Roughen the smooth tectonic domes so channels branch instead of running in parallel.
        float[] noise = Noise.fbm(w, h, planet.scaleWidth / 64, 4, new Random(seed)); // no 2-cell octave: it shows as an egg-crate grid in game
        for (int g = 0; g < n; g++) {
            float e = planet.height[g] - Planet.SEA_LEVEL;
            elevation[g] = e < 0 ? e : Math.max(0.001f, planet.earth ? e : e + (noise[g] - 0.875f) * (0.3f + 0.15f * e)); // fbm mean is ~0.875; mountains get rougher
        }
        if (!planet.earth) shape(planet, seed); // Earth's relief is real: its coasts, rifts, shelves, ridges and trenches are in it
        else drainEarth(planet.earthLakes);
        // Strike-slip faults grind their rock to gouge, which wears away fast: rivers find the fault and follow it, so
        // it shows as a long straight valley (the North Anatolian Fault, the San Andreas, the Great Glen).
        float[] slip = planet.strikeSlip();
        weakness = new float[n];
        for (int g = 0; g < n; g++) weakness[g] = Math.min(1, slip[g] / FAULT_FULL_SLIP);
        Geology.blur(weakness, w, h);
        for (int g = 0; g < n; g++) weakness[g] = 1 + FAULT_GOUGE * Math.min(1, 3 * weakness[g]); // the blur spreads a line over 3 cells
        if (!planet.earth) caprock(planet);
        erodeAndBuild(planet, iterations, progress);
    }

    /**
     * Earth's relief averaged into cells closes the gorges real rivers leave basins by (the Congo's, the Niger's), so
     * nearly every basin would hold a lake. Real ones drain: fill every hollow up to where it spills, so the water runs
     * on as it does. Real lakes are flat water in the elevation, not hollows: cut them EARTH_LAKE_CUT metres in, and
     * markLakes fills them back to where they spill, their own level.
     */
    private void drainEarth(boolean[] lakes) {
        for (int g = 0; g < w * h; g++)
            if (lakes[g] && elevation[g] > 0) elevation[g] = Planet.fromMetres(Math.max(1, Planet.metres(elevation[g]) - EARTH_LAKE_CUT));
        route();
        for (int g = 0; g < w * h; g++)
            if (!lakes[g] && elevation[g] >= 0) elevation[g] = Math.max(elevation[g], surface[g]);
    }

    /** The made-up planet's relief, shaped where plate crust alone would be wrong: coasts, rifts, shelves, ridges, trenches. */
    private void shape(Planet planet, long seed) {
        int n = w * h;
        // Continents rise gently from the shore; tectonic crust alone makes every coast a cliff.
        int[] shore = distanceFrom(g -> elevation[g] < 0);
        for (int g = 0; g < n; g++)
            if (elevation[g] > 0) elevation[g] = Math.max(0.001f, elevation[g] * Math.min(1, shore[g] / COAST_RAMP));
        // Rift valleys: where a continent is pulled apart its floor drops between faults and the shoulders rise.
        float[] floor = planet.rifts(), shoulders = floor.clone();
        blur(floor);
        for (int pass = 0; pass < 4; pass++) blur(shoulders);
        for (int g = 0; g < n; g++) {
            if (elevation[g] <= 0 || shoulders[g] == 0) continue;
            float down = Math.min(1, 3 * floor[g]), up = Math.max(0, Math.min(1, 4 * shoulders[g]) - down);
            float m = Planet.metres(elevation[g]);
            elevation[g] = Planet.fromMetres(Math.max(RIFT_KEEL, m * (1 - RIFT_SINK * down) + RIFT_SHOULDER * up));
        }
        domes(planet, seed, shore, floor);
        plateaus(planet, seed, shore);
        stalledRifts(seed, shore);
        int[] offshore = distanceFrom(g -> elevation[g] >= 0), trench = distanceFrom(g -> planet.subduction[g] > Planet.ARC_ACTIVITY);
        float[] breadth = Noise.fbm(w, h, planet.scaleWidth / 32, 4, new Random(seed * 13 + 5)), shelf = new float[n];
        for (int g = 0; g < n; g++) {
            float width = trench[g] <= ACTIVE_REACH ? ACTIVE_SHELF : SHELF_MIN + (SHELF_MAX - SHELF_MIN) * Math.clamp((breadth[g] - 0.5f) / 0.75f, 0, 1);
            float d = Math.max(offshore[g] - 0.5f, 0); // the shore lies half a cell out from the last land cell
            shelf[g] = d <= width ? -SHELF_DEPTH - (SHELF_BREAK - SHELF_DEPTH) * d / width : -SHELF_BREAK - SLOPE * (d - width);
        }
        for (int pass = 0; pass < 2; pass++) blur(shelf); // whole-cell distances would leave the slope in steps
        for (int g = 0; g < n; g++) // shelves only ever fill the deep floor in
            if (elevation[g] < 0) elevation[g] = Math.max(elevation[g], Planet.fromMetres(Math.min(shelf[g], -SHELF_DEPTH)));
        // Mid-ocean ridges and trenches. The crust's age sinks the floor evenly; a real ridge's flanks deepen with the
        // square root of their distance from the axis as the crust cools (Parsons & Sclater 1977), so it stands as a
        // rounded crest, and where a plate's age broke off (a ridge that jumped) it still slopes both ways. Where old
        // floor dives under a plate a narrow trench runs along the hinge, 3 km below the abyss (Peru-Chile, Mariana).
        float[] diving = planet.trenches();
        int[] axis = distanceFrom(g -> planet.spreading[g] > Planet.RIDGE_ACTIVITY), hinge = distanceFrom(g -> diving[g] > 0);
        float[] ridge = new float[n], deep = new float[n];
        for (int g = 0; g < n; g++) {
            ridge[g] = RIDGE_CREST + (Planet.metres(Planet.OCEAN - Planet.SEA_LEVEL) - RIDGE_CREST) * (float) Math.sqrt(Math.min(1, axis[g] / RIDGE_FLANK));
            deep[g] = Math.max(0, 1 - hinge[g] / TRENCH_HALF);
        }
        for (int pass = 0; pass < 2; pass++) { blur(ridge); blur(deep); }
        for (int g = 0; g < n; g++) {
            if (elevation[g] >= 0) continue; // ponytail: trenches cut the overriding side too, and no outer rise
            float m = Math.max(Planet.metres(elevation[g]), ridge[g]), k = Math.min(1, 1.5f * deep[g]); // the blur takes a third off the axis
            elevation[g] = Planet.fromMetres(Math.min(m, m + (TRENCH_FLOOR - m) * k));
        }
    }

    private void erodeAndBuild(Planet planet, int iterations, DoubleConsumer progress) {
        // Volcanoes are young beside the land they stand on: they go up for the last part of the erosion, so they come
        // out sharp, and still before the last rivers, so water runs off their flanks instead of under them.
        float[] beforeCones = null;
        int conesAt = (int) (iterations * (1 - VOLCANO_YOUTH));
        float[] uplift = beltUplift(planet), sag = uplift == null ? null : foreland(planet, uplift, iterations);
        if (!planet.earth) iceFront = new float[w * h]; // Earth's real lakes come from its data
        for (int i = 0; i < iterations; i++) {
            if (Thread.currentThread().isInterrupted()) throw new CancellationException();
            if (i == conesAt) beforeCones = buildCones(planet);
            route();
            fillTroughs(sag);
            markGlaciers();
            if (rockRate != null) rockRates();
            erode();
            creep();
            if (uplift != null) for (int g = 0; g < uplift.length; g++) if (uplift[g] > 0 && elevation[g] > 0) elevation[g] = Math.min(Planet.MAX_CRUST - Planet.SEA_LEVEL, elevation[g] + uplift[g]);
            if (riftMove != null) for (int g = 0; g < riftMove.length; g++) if (riftMove[g] != 0 && elevation[g] > 0) elevation[g] = Planet.fromMetres(Math.max(RIFT_KEEL, Planet.metres(elevation[g]) + riftMove[g]));
            if (sag != null) for (int g = 0; g < sag.length; g++) if (sag[g] > 0) { // sinks, never under the keel; land already lower stays
                float m = Planet.metres(elevation[g]);
                if (m > FLEX_KEEL) elevation[g] = Planet.fromMetres(Math.max(FLEX_KEEL, m - sag[g]));
            }
            progress.accept((i + 1) / (double) (iterations + 1));
        }
        if (beforeCones == null) beforeCones = buildCones(planet); // no erosion at all
        collapseCalderas(beforeCones);
        route();
        fillTroughs(sag);
        markGlaciers();
        markFjords();
        markLakes();
        accumulate(); // lakes keep what they evaporate: below a lake with no outlet, the river is gone
    }

    /**
     * Format 112: a range still being pushed together keeps rising while its rivers cut it, as the Himalaya rise about
     * as fast as they wear down; before, the 50 passes ran with the plates stopped and wore every belt down like a dead
     * one (the Appalachians), 7-9 km sutures to ~1.2 km. The rise follows each cell's recent collision (Planet.orogeny),
     * spread inland as the thickened crust is (format 159: far, or the rivers left belts 3-7 cells wide). Null when the planet never stepped (Earth).
     */
    private float[] beltUplift(Planet planet) {
        if (planet.orogeny == null || BELT_UPLIFT <= 0) return null;
        float[] u = planet.orogeny.clone();
        for (int pass = 0; pass < BELT_REACH; pass++) blur(u);
        for (int g = 0; g < u.length; g++) u[g] = Math.min(1, u[g] / BELT_FULL);
        for (int sweep = 0; sweep < 4; sweep++) // format 159: wide ranges, the rise fades out over BELT_FADE cells either side; there and back, twice as the rows wrap
            for (int k = 0; k < u.length; k++) {
                int g = sweep % 2 == 0 ? k : u.length - 1 - k, y = g / w;
                for (int dy = -1; dy <= 1; dy++)
                    for (int dx = -1; dx <= 1; dx++)
                        if (y + dy >= 0 && y + dy < h) u[g] = Math.max(u[g], u[Math.floorMod(g % w + dx, w) + (y + dy) * w] - (dx != 0 && dy != 0 ? 1.4142f : 1) / BELT_FADE);
            }
        for (int g = 0; g < u.length; g++) u[g] = BELT_UPLIFT * u[g] * u[g];
        return u;
    }

    /**
     * Format 151: metres a pass the land beside each rising belt sags under the belt's weight: a thin plate's bend under
     * a load, deepest at the range's foot and gone ~2.4 FLEX_WIDTH out. The belt itself is held up by its thick crust.
     * The range piles up on the plate that held the land (Planet.compositeRow); the other one is the one pushed under.
     * ponytail: no forebulge (tens of metres).
     */
    private float[] foreland(Planet planet, float[] uplift, int iterations) {
        int reach = (int) Math.ceil(2.4f * FLEX_WIDTH);
        float[] sag = new float[w * h];
        for (int g = 0; g < sag.length; g++) {
            if (planet.orogeny[g] < 0.01f || elevation[g] <= 0) continue;
            float load = Planet.metres(elevation[g]) * Math.min(1, planet.orogeny[g] / BELT_FULL);
            for (int dy = -reach; dy <= reach; dy++)
                for (int dx = -reach; dx <= reach; dx++) {
                    double r = Math.hypot(dx, dy) / FLEX_WIDTH;
                    int y = g / w + dy, at = Math.floorMod(g % w + dx, w) + y * w;
                    if (y < 0 || y >= h || r >= 2.35) continue;
                    sag[at] += (float) (load * (planet.owner[at] == planet.owner[g] ? FLEX_BACK : 1) * Math.exp(-r) * (Math.cos(r) + Math.sin(r)));
                }
        }
        for (int g = 0; g < sag.length; g++) sag[g] = Math.min(FLEX_MAX, FLEX_SAG * sag[g]) * (1 - uplift[g] / BELT_UPLIFT) / iterations;
        return sag;
    }

    /** Format 151: the rivers' rubble fills a sagging trough up to where it spills, so it is a plain they cross, not a lake. */
    private void fillTroughs(float[] sag) {
        if (sag != null) for (int g = 0; g < sag.length; g++) if (sag[g] > FLEX_FILLS && elevation[g] > 0 && riftMove(g) >= 0) elevation[g] = Math.max(elevation[g], surface[g]);
    }

    private float riftMove(int g) {
        return riftMove == null ? 0 : riftMove[g];
    }

    /**
     * Format 117: mesas by differential erosion. Uplifted flat-lying beds (Geology.platform) carry a hard caprock
     * CAP_THICK deep over soft shale. The caprock wears slowly and keeps the top flat; once a river cuts through it the
     * shale wears fast, so valleys widen and deepen into plains; where a neighbour lies well below an edge's base the
     * shale under the edge is worn out, the caprock breaks off and the cliff retreats. What the widening valleys leave
     * between them stands alone as flat-topped mesas, shrinking to buttes (the Colorado Plateau, Monument Valley).
     */
    private void caprock(Planet planet) {
        int n = w * h;
        float[] metres = new float[n];
        for (int g = 0; g < n; g++) metres[g] = Planet.metres(elevation[g]);
        boolean[] beds = Geology.platform(planet, metres, CAP_MIN);
        for (int g = 0; plateau != null && g < n; g++) beds[g] |= plateau[g] > 0.3f && elevation[g] > 0; // lifted beds stay beds, however high
        capStrength = Noise.fbm(w, h, planet.scaleWidth / 1024 * CAP_PATCH, 3, new Random(planet.seed * 59 + 7)); // ~0.875 mean, about +-0.5
        for (int g = 0; g < n; g++) capStrength[g] = Math.clamp(1 + CAP_PATCHY * 2 * (capStrength[g] - 0.875f), 0.1f, 2);
        capTop = new float[n];
        boolean any = false;
        for (int g = 0; g < n; g++) {
            capTop[g] = beds[g] ? metres[g] : Float.NaN;
            any |= beds[g];
        }
        if (any) rockRate = new float[n];
    }

    /** Format 117: how fast the rock at each cell's surface wears this pass: caprock, undercut caprock, or shale; drier, the starker. */
    private void rockRates() {
        for (int g = 0; g < w * h; g++) {
            if (Float.isNaN(capTop[g])) { rockRate[g] = 1; continue; }
            float m = Planet.metres(elevation[g]), rate = CAP_SOFT, depth = Math.max(0, capTop[g] - m), k = (float) Math.floor(depth / CAP_BED);
            float hardBase = capTop[g] - k * CAP_BED - CAP_THICK * capStrength[g]; // the foot of the hard bed of this layer
            if (m > hardBase) { // in a hard bed
                int x = g % w, y = g / w;
                float low = m;
                for (int nb : new int[]{Math.floorMod(x - 1, w) + y * w, (x + 1) % w + y * w, y > 0 ? g - w : g, y < h - 1 ? g + w : g})
                    low = Math.min(low, Planet.metres(Math.max(elevation[nb], 0)));
                rate = low < hardBase - CAP_UNDERCUT * capStrength[g] ? CAP_UNDERMINED : (float) Math.pow(CAP_HARD, capStrength[g]); // a strong patch holds harder and longer
            }
            float dry = Math.clamp(1 - rainMm[g] / CAP_HUMID, 0, 1);
            rockRate[g] = (float) Math.pow(rate, 0.5 + 0.5 * dry);
        }
    }

    /** Puts every volcano's cone into the land; returns the land as it was before them. */
    private float[] buildCones(Planet planet) {
        int n = w * h;
        // Every base is measured before any cone goes up: neighbours in a chain must not stack on each other.
        for (Volcano v : planet.volcanoes())
            if (!v.gone()) volcanoes.add(v.withBase(Planet.metres(elevation[(int) v.u() + (int) v.v() * w])));
        // Overlapping cones blend with a smooth maximum, so neighbours in a chain merge without a straight crease.
        float[] cones = new float[n], debris = new float[n], rate = new float[n];
        Arrays.fill(cones, Float.NaN);
        for (Volcano placed : volcanoes) {
            if (placed.supervolcano()) { // its magma pooled underground: no cone, but the ash flows of its eruption
                ignimbrite(placed);
                continue;
            }
            int cu = (int) placed.u(), cv = (int) placed.v();
            int style = placed.tuya(h) ? Volcano.TUYA : Volcano.NATURAL; // from format 97
            float radius = Volcano.NATURAL_LOBE_MAX * placed.radiusBlocks() / Terrain.BLOCKS_PER_CELL;
            float dead = placed.hotspot() ? placed.age() / (float) Volcano.HOTSPOT_LIFETIME : placed.active() ? 0 : 1; // a shield dies as its plate carries it off the hotspot
            for (int dy = -(int) radius; dy <= radius; dy++)
                for (int dx = -(int) radius; dx <= radius; dx++) {
                    double d = Math.hypot(dx, dy);
                    if (d >= radius || cv + dy < 0 || cv + dy >= h) continue;
                    int g = Math.floorMod(cu + dx, w) + (cv + dy) * w;
                    float s = placed.surfaceMetres(dx * Terrain.BLOCKS_PER_CELL, dy * Terrain.BLOCKS_PER_CELL, style);
                    if (style != Volcano.TUYA) debris[g] = Math.max(debris[g], Volcano.DEBRIS_THICK * placed.riseMetres() * (float) placed.debris(dx * Terrain.BLOCKS_PER_CELL, dy * Terrain.BLOCKS_PER_CELL));
                    if (s <= placed.baseMetres() + 1) continue; // past this side's footprint (a metre: rounding left some cones 0.0002 m over their base out there, a disc of flat land in the sea)
                    if (Float.isNaN(cones[g]) || s > cones[g]) rate[g] = YOUNG_LAVA + (1 - YOUNG_LAVA) * dead; // the topmost cone's lava is what wears
                    cones[g] = Float.isNaN(cones[g]) ? s : smoothMax(cones[g], s, CONE_BLEND);
                }
        }
        float[] before = elevation.clone();
        for (int g = 0; g < n; g++)
            if (!Float.isNaN(cones[g])) elevation[g] = Math.max(elevation[g], Planet.fromMetres(cones[g]));
        if (!planet.earth) {
            lavaRate = new float[n];
            for (int g = 0; g < n; g++) lavaRate[g] = elevation[g] > before[g] ? rate[g] : 1;
        }
        // From format 85 a blown volcano's debris avalanche lies on the land below its scar, valleys and all.
        for (int g = 0; g < n; g++)
            if (debris[g] > 0) elevation[g] = Planet.fromMetres(Planet.metres(elevation[g]) + debris[g]);
        return before;
    }

    /**
     * Calderas are young beside the volcanoes they cut: the cone went up and wore down with the land around it; now
     * the summit of each volcano that drained its magma chamber falls in. The summit as erosion left it sinks by up to
     * CALDERA_SINK of the volcano's height, a flat floor under walls steepening to the rim. Only the volcano's own
     * rock goes, never below the land it was built on, so a range beside it stands untouched. Lakes fill the basins
     * up to the lowest notch in their rims in markLakes, like any other lake.
     */
    private void collapseCalderas(float[] beforeCones) {
        for (Volcano v : volcanoes) {
            if (v.supervolcano()) collapseSuper(v);
            if (v.supervolcano() || !v.caldera()) continue;
            int cu = (int) v.u(), cv = (int) v.v();
            float r = Volcano.CALDERA_SHARE * v.radiusBlocks() / Terrain.BLOCKS_PER_CELL;
            float summit = Planet.metres(elevation[cu + cv * w]), rim = summit;
            for (int dy = -(int) r; dy <= r; dy++) // the highest of the cone within the caldera: its rim stands there
                for (int dx = -(int) r; dx <= r; dx++)
                    if (cv + dy >= 0 && cv + dy < h && Math.hypot(dx, dy) < r) rim = Math.max(rim, Planet.metres(elevation[Math.floorMod(cu + dx, w) + (cv + dy) * w]));
            float sink = Math.min(Volcano.CALDERA_DEPTH, CALDERA_SINK * (summit - v.baseMetres()));
            // From format 79 the floor stays within CALDERA_DEPTH of the rim: sunk from a centre the rivers had already
            // worn down, a volcano grown from the sea floor fell 2,300 m (seed -4666279112198633610, x 15742 z 2194).
            float floor = Planet.fromMetres(rim - Volcano.CALDERA_DEPTH);
            if (sink <= 0) continue;
            for (int dy = -(int) r; dy <= r; dy++)
                for (int dx = -(int) r; dx <= r; dx++) {
                    double d = Math.hypot(dx, dy) / r;
                    if (d >= 1 || cv + dy < 0 || cv + dy >= h) continue;
                    int g = Math.floorMod(cu + dx, w) + (cv + dy) * w;
                    float t = (float) Math.clamp((d - 0.6) / 0.4, 0, 1), wall = t * t * (3 - 2 * t);
                    float sunk = Planet.fromMetres(Planet.metres(elevation[g]) - sink * (1 - wall * wall));
                    elevation[g] = Math.max(Math.max(beforeCones[g], floor), Math.min(elevation[g], sunk));
                }
        }
    }

    /**
     * A supervolcano's caldera: the roof over its emptied chamber, dozens of kilometres across, fell in as one block.
     * The block sinks SUPER_DEPTH like a piston under steep walls, its hills and valleys with it, half levelled by the
     * ignimbrite and lake sediments that filled it: everywhere lower than it was, so the rim closes all round, but a
     * level floor cut into a range beside it left walls kilometres high. The ignimbrite it blew out lies as sheets thickest at the rim, and magma rising again under the floor
     * lifted a resurgent dome off its middle, so a lake markLakes fills in it is a ring round an island (Toba and
     * Samosir, Yellowstone's two domes); in a dry climate it is a dry basin (the Puna's calderas).
     */
    private void collapseSuper(Volcano v) {
        int cu = (int) v.u(), cv = (int) v.v();
        float r = v.superBlocks() / Terrain.BLOCKS_PER_CELL, reach = SUPER_APRON * r, low = Float.MAX_VALUE;
        for (int dy = -(int) r; dy <= r; dy++) // the lowest land the block took down with it: the fill levels toward it
            for (int dx = -(int) r; dx <= r; dx++)
                if (cv + dy >= 0 && cv + dy < h && Math.hypot(dx, dy) < r) low = Math.min(low, Planet.metres(elevation[Math.floorMod(cu + dx, w) + (cv + dy) * w]));
        double a = v.domeAngle(), ox = SUPER_DOME_OFF * r * Math.cos(a), oy = SUPER_DOME_OFF * r * Math.sin(a);
        for (int dy = -(int) reach; dy <= reach; dy++)
            for (int dx = -(int) reach; dx <= reach; dx++) {
                double d = Math.hypot(dx, dy) / r;
                if (d >= SUPER_APRON || cv + dy < 0 || cv + dy >= h) continue;
                int g = Math.floorMod(cu + dx, w) + (cv + dy) * w;
                float sheet = (float) (d < 1 ? 1 : 1 - (d - 1) / (SUPER_APRON - 1)), land = Planet.metres(elevation[g]) + SUPER_RIM * sheet * sheet;
                if (d >= 1) { elevation[g] = Planet.fromMetres(land); continue; } // from format 89 over the plain of ignimbrite(): the welded top, thickest at the rim, closes it over canyons cut since
                float t = (float) Math.clamp((d - 1 + SUPER_WALL) / SUPER_WALL, 0, 1), wall = t * t * (3 - 2 * t);
                double e = Math.hypot(dx - ox, dy - oy) / (SUPER_DOME_R * r);
                float floor = Math.max(SUPER_FLOOR, land - SUPER_DEPTH - SUPER_FILL * (land - low)) + (e < 1 ? SUPER_DOME * SUPER_DEPTH * (float) (1 - e * e) : 0);
                elevation[g] = Planet.fromMetres(floor + (land - floor) * wall);
            }
    }

    /**
     * From format 89: the ignimbrite of a supervolcano's eruption, laid when the volcanoes go up, so the last erosion
     * passes cut canyons into it. Its ash flows ran over the land as a dense hot fluid and pooled in the valleys:
     * they filled them up to a near-level plain (the mean land round the caldera, plus SUPER_RIM thinning out to
     * SUPER_APRON radii), at most SUPER_PONDING deep, and left a thin skin on the ridges they crossed (the Bishop
     * Tuff, Cappadocia's plateaus, the Altiplano's). The caldera block itself falls in later (collapseSuper), and its
     * rim sheet goes on then too: without it the canyons the plain shed through the future rim drained the lake.
     */
    private void ignimbrite(Volcano v) {
        int cu = (int) v.u(), cv = (int) v.v();
        float r = v.superBlocks() / Terrain.BLOCKS_PER_CELL, reach = SUPER_APRON * r, sum = 0;
        int n = 0;
        for (int dy = -(int) reach; dy <= reach; dy++) // the land round the caldera: the plain levels out over it
            for (int dx = -(int) reach; dx <= reach; dx++) {
                double d = Math.hypot(dx, dy) / r;
                if (d < 1 || d >= SUPER_APRON || cv + dy < 0 || cv + dy >= h) continue;
                sum += Planet.metres(elevation[Math.floorMod(cu + dx, w) + (cv + dy) * w]);
                n++;
            }
        float mean = n > 0 ? sum / n : v.baseMetres();
        for (int dy = -(int) reach; dy <= reach; dy++)
            for (int dx = -(int) reach; dx <= reach; dx++) {
                double d = Math.hypot(dx, dy) / r;
                if (d >= SUPER_APRON || cv + dy < 0 || cv + dy >= h) continue;
                int g = Math.floorMod(cu + dx, w) + (cv + dy) * w;
                float sheet = (float) (d < 1 ? 1 : 1 - (d - 1) / (SUPER_APRON - 1)), land = Planet.metres(elevation[g]);
                elevation[g] = Planet.fromMetres(Math.max(land + SUPER_SKIN * SUPER_RIM * sheet * sheet, Math.min(mean + SUPER_RIM * sheet, land + SUPER_PONDING)));
            }
    }

    private Hydrology(int w, int h, float[] rainMm, float[] warmth) {
        this.w = w;
        this.h = h;
        this.rainMm = rainMm;
        this.warmth = warmth;
        int n = w * h;
        elevation = new float[n];
        surface = new float[n];
        receiver = new int[n];
        flow = new float[n];
        order = new int[n];
        lake = new boolean[n];
        lakeLevel = new float[n];
        sink = new float[n];
        ice = new byte[n];
    }

    /**
     * Rivers cutting the land while the plates still move (Cordonnier 2016): erosion passes on the bare crust, written
     * back into the plates, so valleys deepen as ranges rise and ride along with them. Uniform rain: the climate
     * only exists once the continents have settled. Basins are closed while they form: their water evaporates
     * instead of spilling, so no river saws through the rim and drains the lake before the world even exists.
     */
    static void erodeCrust(Planet planet, int passes, float erodibility) {
        float[] rain = new float[planet.w * planet.h];
        Arrays.fill(rain, 1000);
        Hydrology hy = new Hydrology(planet.w, planet.h, rain, new float[rain.length]);
        hy.erodibility = erodibility;
        for (int g = 0; g < rain.length; g++) hy.elevation[g] = planet.height[g] - Planet.SEA_LEVEL;
        for (int i = 0; i < passes; i++) {
            hy.route();
            for (int g = 0; g < rain.length; g++) hy.sink[g] = hy.inBasin(g) ? Float.MAX_VALUE : 0;
            hy.accumulate();
            hy.erode();
            hy.creep();
        }
        for (int g = 0; g < rain.length; g++)
            if (hy.elevation[g] >= 0) planet.setLandHeight(g, hy.elevation[g] + Planet.SEA_LEVEL);
    }

    /** Snow builds glaciers where the ice age was cold and wet enough; the ice then flows down the valleys until it melts. */
    private void markGlaciers() {
        Arrays.fill(ice, (byte) 0);
        for (int i = count - 1; i >= 0; i--) { // donors before receivers
            int c = order[i], r = receiver[c];
            if (elevation[c] < 0) continue;
            // Ice builds where summers are too cool to melt the winter's snow: a cold year alone is not enough, as the
            // Ice Age left dry, hot-summered Siberia bare. Without seasons a typical swing stands in.
            if (iceAgeSummer(c) < ICE_ACCUMULATION + TYPICAL_SWING && rainMm[c] >= ICE_MIN_RAIN) ice[c] = GLACIATED;
            if (ice[c] != 0 && r >= 0 && elevation[r] >= 0 && iceAgeSummer(r) < ICE_REACH + TYPICAL_SWING) ice[r] = GLACIATED;
        }
    }

    private float iceAgeSummer(int g) {
        return iceAgeTemperature(g) + (swing == null ? TYPICAL_SWING : swing[g]);
    }

    private float iceAgeTemperature(int g) {
        return Climate.seaLevelTemperature(Climate.latitude(g / w, h)) + warmth[g] - ICE_AGE_COOLING
                - Climate.LAPSE_RATE * Planet.metres(Math.max(elevation[g], 0));
    }

    /** Glacial valleys cut down to sea level, all the way from the sea: the sea flooded them when the ice melted. */
    private void markFjords() {
        for (int i = 0; i < count; i++) { // receivers before donors
            int c = order[i], r = receiver[c];
            if (ice[c] == GLACIATED && r >= 0 && Planet.metres(elevation[c]) < FJORD_METRES && (elevation[r] < 0 || ice[r] == FJORD)
                    && Planet.metres(highestNear(c, 3)) >= FJORD_RELIEF) ice[c] = FJORD;
        }
    }

    private float highestNear(int g, int radius) {
        float top = elevation[g];
        for (int dy = -radius; dy <= radius; dy++)
            for (int dx = -radius; dx <= radius; dx++) {
                int y = g / w + dy;
                if (y >= 0 && y < h) top = Math.max(top, elevation[Math.floorMod(g % w + dx, w) + y * w]);
            }
        return top;
    }

    public boolean isLake(int g) {
        return lake[g];
    }

    /** Lake surface, relative to sea level; only meaningful where isLake. */
    public float lakeLevel(int g) {
        return lakeLevel[g];
    }

    /** Metres per year a lake loses at this cell, by today's annual mean temperature. */
    private float evaporation(int g) {
        float t = Climate.seaLevelTemperature(Climate.latitude(g / w, h)) + warmth[g] - Climate.LAPSE_RATE * Planet.metres(Math.max(elevation[g], 0));
        return MIN_EVAPORATION + EVAPORATION_PER_DEGREE * Climate.warmMean(t, swing == null ? 0 : swing[g]); // summer heat dries lakes
    }

    private boolean inBasin(int g) {
        return surface[g] > elevation[g] + 1e-3f;
    }

    /**
     * A basin's lake grows until evaporation off its surface uses up the water flowing in. If inflow keeps up with
     * the whole basin, it fills to the brim and spills; otherwise it shrinks into the deepest part and has no outlet
     * (Great Salt Lake, the Caspian). Too little water at all and the basin is a dry salt flat.
     */
    // ponytail: evaporation by temperature alone; dry air evaporates more, add aridity if desert lakes look too big
    private void markLakes() {
        boolean[] seen = new boolean[w * h];
        int[] basin = new int[w * h];
        for (int start = 0; start < w * h; start++) {
            if (seen[start] || !inBasin(start)) continue;
            int size = 0;
            float inflow = 0; // the basin's lowest-draining cell gathers everything that enters it
            int outlet = start;
            basin[size++] = start;
            seen[start] = true;
            for (int i = 0; i < size; i++) {
                int c = basin[i], cx = c % w, cy = c / w;
                if (flow[c] > inflow) { inflow = flow[c]; outlet = c; }
                for (int k = 0; k < 8; k++) {
                    int ny = cy + DY[k];
                    if (ny < 0 || ny >= h) continue;
                    int nb = Math.floorMod(cx + DX[k], w) + ny * w;
                    if (!seen[nb] && inBasin(nb)) { seen[nb] = true; basin[size++] = nb; }
                }
            }
            // Fill from the deepest cell up while the inflow still covers the evaporation.
            Integer[] byDepth = new Integer[size];
            for (int i = 0; i < size; i++) byDepth[i] = basin[i];
            java.util.Arrays.sort(byDepth, (a, b) -> Float.compare(elevation[a], elevation[b]));
            float lost = 0;
            int filled = 0;
            while (filled < size && lost + evaporation(byDepth[filled]) <= inflow) lost += evaporation(byDepth[filled++]);
            // A full basin sits at its spill level; a shrunken lake at the rim of the next cell up, which encloses it.
            for (int i = 0; i < filled; i++) {
                lake[byDepth[i]] = true;
                lakeLevel[byDepth[i]] = filled == size ? surface[byDepth[i]] : elevation[byDepth[filled]];
            }
            sink[outlet] = lost;
        }
    }

    public boolean isRiver(int g) {
        return elevation[g] >= 0 && flow[g] > RIVER_AREA;
    }

    // ponytail: land on the map's top and bottom rows drains off the edge; fine while poles are ice caps
    private boolean outlet(int g) {
        return elevation[g] < 0 || g < w || g >= w * (h - 1);
    }

    /** Priority-Flood: fill depressions into lakes, pick each cell's steepest receiver, accumulate flow. */
    private void route() {
        boolean[] seen = new boolean[w * h];
        LongHeap queue = new LongHeap(w * h);
        for (int g = 0; g < w * h; g++) {
            if (!outlet(g)) continue;
            seen[g] = true;
            surface[g] = elevation[g];
            receiver[g] = -1;
            if (elevation[g] >= 0 || touchesLand(g)) queue.add(key(g)); // open sea never needs visiting
        }
        count = 0;
        while (!queue.isEmpty()) {
            int c = (int) queue.poll(), cx = c % w, cy = c / w;
            order[count++] = c;
            boolean pickReceiver = !outlet(c);
            if (pickReceiver) receiver[c] = -1;
            float steepest = 0;
            for (int k = 0; k < 8; k++) {
                int ny = cy + DY[k];
                if (ny < 0 || ny >= h) continue;
                int nb = Math.floorMod(cx + DX[k], w) + ny * w;
                if (!seen[nb]) { // unvisited neighbours are uphill or in a hollow behind c: flood them
                    seen[nb] = true;
                    surface[nb] = Math.max(elevation[nb], Math.nextUp(surface[c]));
                    queue.add(key(nb));
                } else if (pickReceiver) { // visited neighbours are final; strictly lower ones can take c's water
                    // Rho8: steepness weighted by a fixed random factor per cell and direction. Pure steepest descent
                    // sends every cell of a plain slope the same way, in parallel streams that never meet.
                    float slope = (surface[c] - surface[nb]) / (DX[k] != 0 && DY[k] != 0 ? 1.4142135f : 1) * wander(c, k);
                    if (slope > steepest) { steepest = slope; receiver[c] = nb; }
                }
            }
        }
        accumulate();
    }

    /** Rain gathered downstream, minus what each lake evaporates where its basin drains. */
    private void accumulate() {
        Arrays.fill(flow, 0);
        for (int i = count - 1; i >= 0; i--) {
            int c = order[i];
            if (elevation[c] >= 0) flow[c] += rainMm[c] / 1000;
            flow[c] = Math.max(0, flow[c] - sink[c]);
            if (receiver[c] >= 0) flow[receiver[c]] += flow[c];
        }
    }

    /**
     * Soil creep: land relaxes toward its neighbours. Without it every cell grows its own channel and the land
     * corrugates at the grid's own spacing; with it, small ridges round off and only real valleys survive.
     */
    private void creep() {
        float[] before = elevation.clone();
        for (int g = 0; g < before.length; g++) {
            if (before[g] <= 0 || flow[g] > CHANNEL_AREA || iceFront != null && ice[g] != 0 && flow[g] > GLACIER_AREA) continue; // river beds keep their cut; format 134: glacier troughs too, the ice carries off what falls in
            int x = g % w, y = g / w;
            float sum = 0;
            for (int k = 0; k < 4; k++) {
                int n = k == 0 ? Math.floorMod(x - 1, w) + y * w : k == 1 ? (x + 1) % w + y * w : k == 2 ? (y > 0 ? g - w : g) : y < h - 1 ? g + w : g;
                float d = Math.max(before[n], 0) - before[g]; // the sea pulls a coast down only to sea level
                sum += rockRate == null ? d : d * Math.min(CREEP_FASTEST, d > 0 ? rockRate[n] : rockRate[g]); // format 117: each side's rock sets how fast it gives way, up to what creep stays stable at
            }
            elevation[g] = Math.max(0.001f, before[g] + CREEP * sum);
        }
    }

    /**
     * Format 107: dome mountains. Far inside a continent, away from trenches, collisions, rifts and the coast, the
     * crust bowed up into an oval dome (the Black Hills: 200 km by 100, ~1,200 m over the plains). Raised before the
     * erosion, so rivers drain it outward and cut it the way they cut everything else; Terrain bows the rock beds over
     * it, which wear into rings of hogbacks round a granite core.
     */
    private void plateaus(Planet planet, long seed, int[] shore) {
        int n = w * h;
        float[] metres = new float[n];
        for (int g = 0; g < n; g++) metres[g] = Planet.metres(elevation[g]);
        boolean[] beds = Geology.platform(planet, metres, 0);
        Random rnd = new Random(seed * 43 + 11);
        List<Integer> sites = new ArrayList<>();
        for (int g = 0; g < n; g++) if (beds[g] && shore[g] > PLATEAU_CALM) sites.add(g);
        java.util.Collections.shuffle(sites, rnd);
        int want = Math.round(PLATEAUS * n / (1024 * 512f)); // as many per Medium planet's worth of land as domes
        List<float[]> placed = new ArrayList<>();
        for (int g : sites) {
            if (placed.size() >= want) break;
            boolean crowded = false;
            for (float[] p : placed) { double dx = p[0] - g % w; dx -= w * Math.rint(dx / w); crowded |= Math.hypot(dx, p[1] - g / w) < PLATEAU_SPACING; }
            if (crowded) continue;
            float a = PLATEAU_MIN + (PLATEAU_MAX - PLATEAU_MIN) * rnd.nextFloat();
            placed.add(new float[]{g % w + 0.5f, g / w + 0.5f, a, a * (0.55f + 0.4f * rnd.nextFloat()), (float) (Math.PI * rnd.nextFloat()), PLATEAU_METRES * (0.8f + 0.4f * rnd.nextFloat())});
        }
        if (placed.isEmpty()) return;
        plateau = new float[n];
        float[] wander = Noise.fbm(w, h, planet.scaleWidth / 32, 3, new Random(seed * 47 + 13)), flat = new float[n]; // ~0.875 mean; how much of the land round is flat-lying beds
        for (int g = 0; g < n; g++) flat[g] = beds[g] ? 1 : 0;
        for (int pass = 0; pass < 2; pass++) blur(flat); // only the beds rise: a collision belt or arc the oval reaches keeps its height, without a wall at the edge
        for (float[] p : placed)
            for (int dy = (int) -Math.ceil(1.3 * p[2]); dy <= Math.ceil(1.3 * p[2]); dy++)
                for (int dx = (int) -Math.ceil(1.3 * p[2]); dx <= Math.ceil(1.3 * p[2]); dx++) {
                    int y = (int) p[1] + dy, x = Math.floorMod((int) p[0] + dx, w), g = x + y * w;
                    if (y < 0 || y >= h || elevation[g] <= 0) continue;
                    double ddx = x + 0.5 - p[0], ddy = y + 0.5 - p[1];
                    ddx -= w * Math.rint(ddx / w);
                    double c = Math.cos(p[4]), s = Math.sin(p[4]), along = (ddx * c + ddy * s) / p[2], across = (ddy * c - ddx * s) / p[3];
                    float r = (float) Math.hypot(along, across) + PLATEAU_RAGGED * 2 * (wander[g] - 0.875f);
                    float lift = smoothstep((1 - r) / PLATEAU_EDGE) * smoothstep(flat[g]);
                    if (lift <= plateau[g]) continue;
                    elevation[g] = Planet.fromMetres(Planet.metres(elevation[g]) + p[5] * (lift - plateau[g])); // the beds lifted flat, a broad rim round them
                    plateau[g] = lift;
                }
    }

    /** Format 135: chooses the stalled rifts and how fast each of their cells swells or sinks a pass (riftMove). */
    private void stalledRifts(long seed, int[] shore) {
        int n = w * h, want = Math.round(STALLED_RIFTS * n / (1024 * 512f));
        Random rnd = new Random(seed * 67 + 17);
        List<Integer> sites = new ArrayList<>();
        for (int g = 0; g < n; g++) if (elevation[g] > 0 && shore[g] > RIFT_HALF_MAX + RIFT_CALM) sites.add(g);
        java.util.Collections.shuffle(sites, rnd);
        List<int[]> placed = new ArrayList<>();
        for (int g : sites) {
            if (placed.size() >= want) break;
            boolean crowded = false;
            for (int[] p : placed) { double dx = p[0] - g % w; dx -= w * Math.rint(dx / w); crowded |= Math.hypot(dx, p[1] - g / w) < RIFT_SPACING; }
            if (crowded) continue;
            placed.add(new int[]{g % w, g / w});
            if (riftMove == null) riftMove = new float[n];
            float half = RIFT_HALF_MIN + (RIFT_HALF_MAX - RIFT_HALF_MIN) * rnd.nextFloat(), angle = (float) (Math.PI * rnd.nextFloat());
            float bend = half * 0.25f * (2 * rnd.nextFloat() - 1); // cells the ends curve aside: Baikal's crescent
            int basins = 2 + rnd.nextInt(2), reach = (int) Math.ceil(1.3 * half + RIFT_SWELL_WIDTH);
            double c = Math.cos(angle), s = Math.sin(angle);
            for (int dy = -reach; dy <= reach; dy++)
                for (int dx = -reach; dx <= reach; dx++) {
                    int y = g / w + dy, cell = Math.floorMod(g % w + dx, w) + y * w;
                    if (y < 0 || y >= h) continue;
                    double along = (dx * c + dy * s) / half, across = dy * c - dx * s - bend * along * along;
                    float swell = smoothstep((float) (1 - Math.hypot(along / 1.3, across / RIFT_SWELL_WIDTH)) / 0.5f);
                    float floor = smoothstep((float) (1 - Math.abs(across) / RIFT_HALF_WIDTH) / 0.6f) * smoothstep((float) (1 - Math.abs(along)) / 0.2f);
                    float basin = (float) (0.5 - 0.5 * Math.cos(Math.PI * basins * (along + 1))); // a hump per basin, sills between
                    double out = Math.abs(across) - RIFT_HALF_WIDTH; // cells beyond the floor's edge: the footwalls rising
                    float shoulder = out > 0 ? smoothstep((float) (1 - Math.abs(out - 1) / 1.5)) * smoothstep((float) (1.15 - Math.abs(along)) / 0.3f) : 0;
                    riftMove[cell] += RIFT_SWELL * swell + RIFT_LIFT * shoulder - RIFT_SUBSIDE * floor * (RIFT_SILL + (1 - RIFT_SILL) * basin);
                }
        }
    }

    private static float smoothstep(float t) {
        t = Math.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private void domes(Planet planet, long seed, int[] shore, float[] rift) {
        Random rnd = new Random(seed * 41 + 9);
        int[] trench = distanceFrom(g -> planet.subduction[g] > Planet.ARC_ACTIVITY), belt = distanceFrom(g -> planet.collision[g] > 1), rifted = distanceFrom(g -> rift[g] > 0);
        List<Integer> sites = new ArrayList<>();
        for (int g = 0; g < w * h; g++)
            if (shore[g] > DOME_CALM && trench[g] > DOME_CALM && belt[g] > DOME_CALM && rifted[g] > DOME_CALM && Planet.metres(elevation[g]) < DOME_LOWLAND) sites.add(g);
        java.util.Collections.shuffle(sites, rnd);
        int want = Math.round(DOMES * w * h / (1024 * 512f));
        for (int g : sites) {
            if (domes.size() >= want) break;
            boolean crowded = false;
            for (Dome d : domes) { double dx = d.u() - g % w; dx -= w * Math.rint(dx / w); crowded |= Math.hypot(dx, d.v() - g / w) < DOME_SPACING; }
            if (crowded) continue;
            float a = DOME_MIN + (DOME_MAX - DOME_MIN) * rnd.nextFloat();
            domes.add(new Dome(g % w + 0.5f, g / w + 0.5f, a, a * (0.5f + 0.35f * rnd.nextFloat()), (float) (Math.PI * rnd.nextFloat()), DOME_METRES * (0.7f + 0.6f * rnd.nextFloat())));
        }
        for (Dome d : domes)
            for (int dy = (int) -Math.ceil(d.a()); dy <= Math.ceil(d.a()); dy++)
                for (int dx = (int) -Math.ceil(d.a()); dx <= Math.ceil(d.a()); dx++) {
                    int y = (int) d.v() + dy, x = Math.floorMod((int) d.u() + dx, w);
                    if (y < 0 || y >= h) continue;
                    float lift = d.lift(x + 0.5, y + 0.5, w);
                    if (lift > 0) elevation[x + y * w] = Planet.fromMetres(Planet.metres(elevation[x + y * w]) + d.metres() * lift);
                }
    }

    /** Implicit stream power erosion, receivers before donors. Inside lakes it averages up: sediment infill. */
    private void erode() {
        for (int i = 0; i < count; i++) {
            int c = order[i], r = receiver[c];
            if (r < 0) continue;
            float base = Math.max(elevation[r], 0); // rivers cut down to sea level, not below
            if (iceFront != null && ice[c] != 0) {
                float m = Planet.metres(base), share = Math.min(1, flow[c] / GLACIER_AREA), floor = (iceFront[c] = ice[r] != 0 ? iceFront[r] : m) - OVERDEEPEN * share;
                base = Planet.fromMetres(Math.max(ICE_KEEL, Math.min(m, Math.max(m - ICE_STEP * share, floor))));
            }
            float dist = c % w == r % w || c / w == r / w ? 1 : 1.4142135f;
            float f = erodibility * (ice[c] != 0 ? GLACIAL_EROSION : 1) * (weakness == null ? 1 : weakness[c]) * (rockRate == null ? 1 : rockRate[c]) * (lavaRate == null ? 1 : lavaRate[c]) * (float) Math.pow(flow[c], AREA_EXPONENT) / dist;
            elevation[c] = (elevation[c] + f * base) / (1 + f);
        }
    }

    /** Cells (8-connected steps) to the nearest cell matching source. */
    private int[] distanceFrom(IntPredicate source) {
        int[] dist = new int[w * h], queue = new int[w * h];
        Arrays.fill(dist, Integer.MAX_VALUE);
        int n = 0;
        for (int g = 0; g < w * h; g++) if (source.test(g)) { dist[g] = 0; queue[n++] = g; }
        for (int i = 0; i < n; i++) {
            int c = queue[i], cx = c % w, cy = c / w;
            for (int k = 0; k < 8; k++) {
                int ny = cy + DY[k];
                if (ny < 0 || ny >= h) continue;
                int nb = Math.floorMod(cx + DX[k], w) + ny * w;
                if (dist[nb] == Integer.MAX_VALUE) { dist[nb] = dist[c] + 1; queue[n++] = nb; }
            }
        }
        return dist;
    }

    /** Polynomial smooth maximum: equals max(a, b) once they differ by more than k, rounds the crease where they meet. */
    static float smoothMax(float a, float b, float k) {
        float t = Math.clamp(0.5f + 0.5f * (b - a) / k, 0, 1);
        return a + (b - a) * t + k * t * (1 - t);
    }

    private void blur(float[] f) {
        float[] src = f.clone();
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                float sum = 0;
                for (int dy = -1; dy <= 1; dy++)
                    for (int dx = -1; dx <= 1; dx++) sum += src[Math.floorMod(x + dx, w) + Math.clamp(y + dy, 0, h - 1) * w];
                f[x + y * w] = sum / 9;
            }
    }

    private boolean touchesLand(int g) {
        int x = g % w, y = g / w;
        for (int k = 0; k < 8; k++) {
            int ny = y + DY[k];
            if (ny >= 0 && ny < h && elevation[Math.floorMod(x + DX[k], w) + ny * w] >= 0) return true;
        }
        return false;
    }

    /** Min-heap of primitive longs: PriorityQueue<Long> boxed every cell of every routing pass. */
    private static final class LongHeap {
        private long[] a;
        private int size;

        LongHeap(int capacity) {
            a = new long[capacity];
        }

        boolean isEmpty() {
            return size == 0;
        }

        void add(long v) {
            if (size == a.length) a = Arrays.copyOf(a, size * 2);
            int i = size++;
            while (i > 0 && a[(i - 1) / 2] > v) {
                a[i] = a[(i - 1) / 2];
                i = (i - 1) / 2;
            }
            a[i] = v;
        }

        long poll() {
            long top = a[0], last = a[--size];
            int i = 0;
            while (2 * i + 1 < size) {
                int c = 2 * i + 1;
                if (c + 1 < size && a[c + 1] < a[c]) c++;
                if (a[c] >= last) break;
                a[i] = a[c];
                i = c;
            }
            a[i] = last;
            return top;
        }
    }

    /** A fixed factor in [1 - ROUTE_WANDER, 1 + ROUTE_WANDER] per cell and direction. */
    private float wander(int cell, int direction) {
        long hsh = (cell * 8L + direction) * 0x9E3779B97F4A7C15L ^ routeSeed;
        hsh = (hsh ^ (hsh >>> 31)) * 0xBF58476D1CE4E5B9L;
        return 1 - ROUTE_WANDER + 2 * ROUTE_WANDER * ((hsh >>> 40) & 0xFFFF) / 65536f;
    }

    /** Orders by surface height (float bits made sortable for negatives), cell index in the low bits. */
    private long key(int g) {
        int b = Float.floatToIntBits(surface[g]);
        return (long) (b ^ ((b >> 31) & 0x7fffffff)) << 32 | g;
    }
}
