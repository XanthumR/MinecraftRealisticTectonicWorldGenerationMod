package com.realtectonics.sim;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * Block-level terrain from the per-cell planet: smooth heights, detail noise, river channels, lakes, sea.
 * A pure function of (x, z), so it is thread-safe. X wraps around the planet; Z runs pole to pole.
 */
public final class Terrain {
    public static final int SEA_Y = 63, MIN_Y = -64, MAX_Y = 767;
    public static final int BLOCKS_PER_CELL = 32;
    static final float LAND_METRES_PER_BLOCK = 15;   // at mountain scale 1: a 9 km peak reaches y~680
    static final float SEA_METRES_PER_BLOCK = 40;    // oceans squeezed: 4 km deep is 100 blocks
    static final float SHALLOW_METRES = 200, SHALLOW_METRES_PER_BLOCK = 20; // shelf seas get room: their 200 m take 10 blocks
    static final float ABYSS_METRES = 3000, ABYSS_METRES_PER_BLOCK = 100; // format 35: below 3 km squeezed harder, so 7 km trenches fit above bedrock
    static final int[] DETAIL_SPACING = {256, 128, 64, 32, 16};
    static final double WARP = 1.2; // cells: bends coastlines, rivers and biome borders off the cell grid
    static final double SUMMIT = 0.4; // of a cone's radius: the part too fine for the cell grid, shaped per block
    static final float CONE_GULLY = 6, CONE_GULLY_RING = 48; // format 97: blocks a gully cuts into a cone 100 blocks tall at most; ring its noise is read on (~35 gullies round)
    static final float HILLS = 4;     // blocks of extra hill relief per zoom step beyond 1
    static final float WIGGLE = 12, PINCH = 0.25f, RAGGED = 1.2f; // wild rivers: blocks of twist, share of width change, blocks of ragged edge
    static final float WILD_CREEK_AREA = 60;  // smaller and every cell of a plain slope grows its own creek: a comb, not a network
    static final float HEAD_MIN = 0.15f, HEAD_TAPER = 0.7f; // format 104: a river's width at its spring, and the share of its first reach it takes to widen
    static final float CRATER_MAX_CUT = 3;  // format 105: depths of its own a crater may cut below the land at its middle (a summit standing over the rim is cut away)
    static final float CRATER_BURIED = 0.5f, CRATER_FILLED = 2; // format 132: crater depths the land round a crater may stand over its own cone before the crater fades, and is gone (lone cones 0-1)
    static final float HEAD_RAGGED = 0.6f;    // format 104: share of their width a river's banks run in and out by at its spring, fading down its first reach
    static final float CREEK_AREA = 50;  // flow where a creek begins: rivers grow out of them instead of appearing full width
    static final int SPLINE_STEPS = 8;
    static final float FALL_MIN = 8;     // blocks a reach drops before it falls at one ledge
    static final float FALL_EASE = 0.15f; // share of the drop left as gentle slope above and below the falls
    static final float FALL_RIM = 0.15f;  // of a reach: how far past the lip the banks stay at the upper level
    static final float RIM_REACH = 8;     // format 140: blocks off the water over which that rim tapers away, a wedge beside the lip
    static final float FALL_ROCK = 0.5f;  // format 141: added to FALL_CHANCE per unit of hardness lost from a reach's rock to its receiver's
    static final float ROCK_LIP = 0.3f;   // format 141: hardness lost past which the lip sits at the rock change, halfway down the reach
    static final float POOL_SHARE = 0.8f, POOL_MAX = 12; // format 141: a plunge pool's depth below the bed, share of the drop and most blocks (x1.25 - hardness/2 below: real pools often as deep as the fall is tall)
    static final float POOL_WIDEN = 3;    // format 141: blocks a plunge pool reaches past the river's banks
    static final float TIER_MIN = 20, TIER_THREE = 36; // format 143: blocks a reach drops to fall in up to 2 tiers, in up to 3
    static final float TIER_GAP = 0.15f;  // format 143: share of a reach between one tier's lip and the next
    static final float TIER_SEA = 8;      // format 143: blocks over the sea a fall's foot stands to come down in tiers
    static final float ALCOVE_DEPTH = 4;  // format 144: blocks a cave behind a waterfall reaches into the cliff, in the middle of the river
    public static final int ALCOVE_HEIGHT = 5, ALCOVE_ROOF = 2; // format 144: its blocks of air over the pool below, and of rock it leaves under the pool above
    static final float ALCOVE_SIDE = 1;   // format 144: blocks past the river's banks the cave reaches
    static final float ALCOVE_CHANCE = 0.5f, ALCOVE_MIN = 8; // format 144: share of falls with one (more over soft rock), and blocks a tier must drop
    static final float FALL_CHANCE = 0.4f, FALL_ALWAYS = 20; // share of steep reaches with falls; every reach dropping this far
    static final float GORGE_MIN = 12;   // blocks of drop per reach that make a narrow gorge
    static final float WET_GORGE_STEEP = 2; // format 74: blocks of drop per cell where a wet upland river starts cutting a gorge into limestone or marble; full at twice that
    static final float WET_GORGE_BANK = 6;  // format 74: blocks of wall beyond the river's half width and the gorge's depth: walls ~45°, steepest in the middle
    static final float WET_GORGE_TAPER = 3; // format 74: blocks a wet gorge shallows per cell upstream of its steep reach, instead of ending at one tall fall
    static final float CANYON_HEIGHT = 15, CANYON_RAIN = 400; // dry uplands (blocks above sea, mm) where rivers cut canyons
    static final float BANK_PAD = 0.3f; // format 129: blocks of river level a bank is held over: the water beside it, a little upstream, stands up to that much higher (0.2 let 2 more spill, 0 a rim on 82% of edges at 118's ceil)
    static final int CANYON_BENCHES = 4;
    static final float TABLE_CANYON_RAIN = 1500; // format 128: mm of rain under which tableland rivers still cut canyons (fading over the last 500)
    static final float SHORE_BAND = 0.12f;          // land-mask units inland that count as the shore
    static final float DEEP_SEA = -1000;            // metres: deeper seas get the deep ocean biomes
    static final float MOUNTAIN_METRES = 1000, MEADOW_METRES = 1500, JAGGED_METRES = 3000;
    static final float MASSIF_RELIEF = 120, MASSIF_SHARE = 0.45f; // blocks of peak-and-valley relief at most, and as a share of height
    static final float ICE_SPIKE_PATCH = 0.55f;       // ice spikes only where this noise peaks: rare patches on the ice
    static final float GULLY_DEPTH = 12;             // blocks: deepest gully cut, on the steepest high slopes
    static final float SCREE_RIVER = 16; // blocks from a river edge: its bars and floodplain are the river's, not a wall's rubble
    static final float SCREE_REACH = 12, SCREE_RISE = 12, SCREE_ABOVE = 40; // real blocks to look for a wall above; blocks it must rise in that reach; scree only this high above the sea
    static final float TALUS_SLOPE = 1.5f, TALUS_ABOVE = 20; // blocks up per block across a cell: steeper sheds (56°); land this far above the sea only
    static final int TALUS_PASSES = 60;
    static final float BROAD_TALUS_SLOPE = 1;        // format 138: blocks up per block across a cell before it sheds (45°): at 1.5 a one-cell crest stood as a lone cone, 20-80x as steep as real (the user: "slim and spiky")
    static final float BROAD_VALLEYS = 0.7f;         // format 138: times Valleys' relief kept: cliff-steep (4+ blocks a step) high ground 12% -> 6% on a Large x2 range
    static final float GENTLE_VALLEYS = 0.45f, GENTLE_JAG = 8; // format 153: the same, and CREST_JAG, for mountainsides as steep as real ones (25-35°): median slope 42° -> 29° on a Large x2 planet (37° with the ridges below)
    static final float ARETE = 0.7f, ARETE_FULL = 25, ARETE_MAX = 60; // format 153: times a crest's height over the land 16 blocks round added to it; blocks of that from which it is added whole; the most it can near
    static final float TALUS_MASSIF_RELIEF = 80, MASSIF_MEAN = 1.1f, RIDGE_CAP = 30; // format 19: smaller massif relief, centred; ridged detail capped in blocks
    static final int FOOTHILL_REACH = 3;          // cells: how far away a range still raises foothills
    static final float FOOTHILL_MAX = 24, FOOTHILL_SHARE = 0.2f; // blocks of foothill relief at most, and as a share of the range above
    static final float FOLD_HEIGHT = 30, FOLD_RISE = 24, FOLD_BELT_METRES = 1500; // blocks: fold ridge height, rise of the smoothed range between two ridges; metres: ranges this high get fold belts
    static final float STRATA_FOLD = 40, STRATA_RISE = 24, STRATA_CRUMPLE = 20; // format 34, blocks: rock layers' fold amplitude, smoothed-range rise per fold, smaller crumpling
    static final int GULLY_WIDE = 64, GULLY_NARROW = 16; // real blocks between gullies, two sizes; powers of two so they wrap
    static final int GULLY_REACH = 24;                // format 33: blocks upslope whose water a gully gathers
    static final float GULLY_POWER = 0.8f;            // format 33: blocks cut per sqrt(blocks gathered) per block of slope
    static final float GULLY_THRESHOLD = 1.5f;        // format 37: blocks of that stream power spent before water cuts at all (the soil holds)
    static final float GULLY_SPREAD = 1.1f;           // format 41: exponent on each lower neighbour's drop when water divides between them
    static final int GULLY_SMOOTH = 2;                // format 41: blocks either side the heights are averaged over (twice) before water is routed
    static final int GULLY_LOCAL = 4;                 // format 41: blocks around over which the surroundings' cut is averaged
    static final float GULLY_RELIEF = 4;              // format 41: blocks cut per block of stream power above the surroundings'
    static final int VALLEY_STEP = 4;                 // format 100: unzoomed blocks between the points valleys are eroded on (8 read as one smooth dome, 2 as spiky scree, and 71 s)
    static final int VALLEY_WIDEST = 1024;            // format 100: cells round the widest planet whose valleys erode in one piece on VALLEY_STEP (Medium). A 4-block grid over Large and Huge
                                                      // costs 4-16 times Medium's ~6 s and 330 MB, and a coarser one alone reads as smooth swells, so they kept the massifs; from format 131 coarse + regions (Valleys)
    static final float VALLEY_ROUGH = 4;              // format 100: blocks of unevenness the water's routing sees (not the land's): drainage wanders
    static final float RIM_BLOCKS = 2;    // format 146: blocks past a waterfall's lip its banks keep the upper level (FALL_RIM of a reach, 5-7 blocks, before)
    static final float VALLEY_HIGH = 20;              // format 100: blocks of that height before the land counts as high (the massifs' own start)
    static final float VALLEY_DEPTH = 1.5f;          // format 111: times the relief valleys get within a cell: real belts have 400-1,500 m within 10 km, the game had 117-196 m (2x stood out too much, 3x read as needles)
    static final float CREST_JAG = 20, CREST_SHARP = 10, CREST_REACH = 16, CREST_ABOVE = 60; // format 123: blocks summits rise and cols sink on a crest at most (x the noise, up to 1.5); blocks over the mean 16 (unzoomed) blocks round that make a crest fully; blocks over the sea it fades in from, fully at twice
    static final float VALLEY_STEEP = 120;           // format 122: blocks of relief whose ridge steepness hard rock keeps at least (up to 4x its own relief): the Smokies' and Rainier's
    static final float VALLEY_CAP = 60;              // format 112: blocks of valley relief within a cell at most: format 112's belts rose to 3-7.7 km and hit 180, spires at the 80x height stretch
    static final float BEACH_SLOPE = 60;              // blocks the beach rises per unit of land mask; from format 37 divided by the beach's width factor
    static final float RIPARIAN_MM = 700, RIPARIAN_FLOW = 2000, RIPARIAN_REACH = 48; // format 38: rain-equivalent a big river's groundwater gives its banks; flow that counts as big; blocks its green strip reaches
    static final float FROZEN_MOST = 0.5f; // format 45: cos(60°), the shift that makes a 0 °C test mean frozen two-thirds of the year
    static final float BASE_GRADE = 0.1f;  // format 46: blocks the lowest allowed ground rises per block away from a river's bank
    static final float SPUR_ROUND = 140;   // format 150: blocks between two rivers' banks at which the rounded ridge between them stands as tall as it is wide
    static final float SPUR_FULL = 64, SPUR_REACH = 96; // blocks between the banks up to which a ridge is worn so, fading out by SPUR_REACH
    static final float CANYON_SPUR = 128;  // format 168: SPUR_REACH between two canyons, worn in full up to SPUR_REACH: their walls are taller
    static final float SPUR_OPPOSITE = 0.2f; // minus the cosine between the ways to the two rivers above which they lie either side; worn in full 0.4 past it
    static final float BASE_FULL = 16, BASE_FADE = 32; // format 61: blocks from the bank the base level holds fully, then fades out over
    static final float CRATER_HEAT = 2.5f;            // format 38: craters' radii from an active vent within which its heat keeps ice off
    static final float CHERRY_PATCH = 0.45f, BADLANDS_METRES = 500; // cherry groves are rare; deserts this high are badlands
    static final float SOFT_BADLANDS_METRES = 800; // format 44: sedimentary deserts this high are badlands
    static final float MESA_WOODS = 1500;          // format 117: metres above which badlands are wooded: plateau and mesa tops are cooler and catch more rain (pinyon-juniper from ~1.5 km)
    static final float TABLE_CALM = 0.85f; // format 117: share of the valleys' relief flat-lying beds lose: a plateau's top stays flat, not ridged like a range
    static final float CONCAVE_POWER = 1.5f; // format 118: the profile from valley floor to summit goes as this power of the height: gentle foothills, steep tops
    static final float CONCAVE_MIN = 40, CONCAVE_FULL = 120; // format 118: blocks from the valley floors to the tops round, from which the profile starts to bend, and fully
    static final int CONCAVE_REACH = 3; // format 118: cells round in which the lowest river and the highest ground are looked for
    static final float BASIN_RAGGED = 0.25f;       // format 101: share of the blurred basin rock the badlands' edge wanders by (noise over 64 blocks)
    static final float CALDERA_SHARE = 0.45f, CALDERA_SHIELDS = 0.35f, CALDERA_ISLANDS = 0.5f; // extinct arc volcanoes, shields, calderas with an island
    static final float CALDERA_RADIUS = 0.16f, CALDERA_DEPTH = 70, CALDERA_MIN = 40, CALDERA_LAKE = 0.35f; // of the footprint; blocks at most; smallest volcano; lake this far below the rim, of the depth
    static final int CALDERA_AGE = 120, CINDER_AGE = 60;  // shields older than this have worn their caldera away; younger than this still sprout cinder cones
    static final float CINDER_RADIUS = 22, CINDER_STEEP = 0.5f; // blocks across a cinder cone's base, half; height per block of radius
    static final float DOME_SHARE = 0.4f;   // of arc volcanoes with a lava dome in their crater: format 81
    static final float HUMMOCKS = 8;        // format 85: blocks the tallest mound of a debris avalanche stands over its sheet
    static final float ASH_VENT = 0.5f;     // format 86: of a cone's radius: ash lies all round the vent out to here
    static final float ASH_REACH = 1.6f;    // of a cone's radius: how far downwind the ash blanket reaches
    static final float ASH_FAN = 0.25f;     // half-width the plume's fallout gains per radius downwind, over ASH_VENT at the vent
    static final float ASH_EDGE = 0.35f;    // thickness (0..1) below which the ground shows through: the blanket's ragged edge
    static final float DOME_RADIUS = 0.5f, DOME_RISE = 1, DOME_LUMPS = 3; // of the crater's radius and depth (both varied); blocks of blocky rubble on top
    static final float LAKE_SHORE_RISE = 24; // blocks the ground may rise across a lake's shore band, from the water up
    static final float LAKE_CUT_MAX = 48;    // blocks above its surface beyond which a lake leaves the land standing (format 30)
    static final float ICE_FRONT = 4;        // blocks: height of a glacier's calving front above a lake (format 31)
    static final float FAULT_SCARP = 10, FAULT_SCARP_WIDTH = 2; // blocks a fast fault's scarp stands (150 m, a pressure ridge); unzoomed blocks its face spans
    static final float HORST = 16;          // format 75: blocks a fault block of fully stretched crust stands over the basins beside it (240 m)
    static final float TILT_CREST = 6.5f;   // format 108: cells from the trench where a tilted block's crest stands over its scarp: where the stretching sets in (Planet.BACKARC_FROM)
    static final float TILT_BACK = 3;       // cells its back slope runs down toward the trench (the Sierra Nevada's ~100 km is ~2.5 at Medium)
    static final float TILT_HEIGHT = 80;    // blocks its crest stands over the land where the crust behind is fully stretched (1,200 m)
    static final float TILT_SCARP = 14;     // unzoomed blocks its scarp drops over: the one great fault's face
    static final float TILT_AHEAD = 2.5f;   // cells on from the crest where the stretching that tilts it is read: the basins it faces
    static final float TILT_TRUE = 1.4f, TILT_FALSE = 2; // format 152: cells the trench distance changes per cell up to which a block stands whole; from which there is none
    static final float TILT_WANDER = 0.6f;  // cells the fault's trace bends either way of a smooth line
    static final float HORST_SPACING = 192; // format 75: unzoomed blocks from one fault block to the next across the trench's strike
    static final float TALL_HORST = 40;     // format 76: blocks a fault block stands where the crust is stretched the most (600 m); HORST where it is barely
    static final float HORST_HALF = 0.2f, SCARP_BLOCKS = 15; // format 76: share of the fault spacing the flat top spans either side of its middle; unzoomed blocks the stepped scarp beyond it spans
    static final int SCARP_STEPS = 3;       // format 76: faults a block's edge breaks into, each a cliff and a bench
    static final float TABLE_STEP = 24;     // format 77: default blocks between the hard beds of a tableland, each a bench above a cliff (360 m; 12 read as many small steps); the Cliffs slider sets it
    static final float TABLE_RISER = 0.06f; // format 77: share of a bed's height the cliff below its bench takes; the bench the rest
    static final int BASE_REACH = 4; // format 80: cells round a spot on calm rock whose lowest ground is the base level its valleys cut down to
    static final float CALM_HILLS = 0.6f; // format 80: share of its height a calm plain still rolls with however shallow its valleys, low swells and old worn hills
    static final int PLATEAU_REACH = 4; // format 127: cells either way whose highest smooth land sets a plateau's caprock (2 saw only the next step on a gentle slope)
    static final float CLIFF_LEDGES = 0.2f, CLIFF_SHARE = 0.4f; // format 127: share of its step a soft bed keeps (faint ledges in a talus slope); chance a bed is hard and stands as a cliff (0.3 and 0.5 looked the same on the test escarpment)
    static final float BUTTE_HARD = 8; // format 126: times as steep as plain rock a butte's walls may stand under rockfall
    static final float BUTTE_REACH = 2, BUTTE_RARE = 0.2f, BUTTE_EDGE = 0.05f; // format 126: cells round looked at for the plateau a butte is left from; noise (-1.5..1.5) past which ground stands as a butte; its width over which the side rises (small: cliffs)
    static final float TABLE_LOW = 40, TABLE_HIGH = 70; // format 77: blocks above the sea where sedimentary land starts to stand as tableland, and fully
    static final float DOME_BEDS = 0.5f;    // format 107: dome lift where its beds are worn through to the granite core (Geology.DOME_CORE); hogbacks ring it outside
    static final float HOGBACK_STEP = 64;   // blocks between the hard beds that stand as hogbacks round a dome: two or three rings show, not a dozen
    static final float HOGBACK_HEIGHT = 0.35f; // share of HOGBACK_STEP a hogback's crest stands over the valley inside it (~22 blocks, ~330 m)
    static final float HOGBACK_FACE = 0.25f;   // share of a bed its steep inner face takes; the rest is the long dip slope outward
    static final float FJORD_HALF = 0.7f;   // format 78: a fjord's trough this share of a glacial trough's width (narrow water under tall walls)
    static final float FJORD_POWER = 3;     // format 78: its U shape: higher is a flatter floor under steeper walls
    static final float FJORD_DEPTH = 24, FJORD_DEPTH_MAX = 44; // format 78: blocks of water over a fjord's floor, more for bigger glaciers (Sognefjord 1,300 m)
    static final float FJORD_SILL = 5;      // format 78: blocks of water over the rock sill at a fjord's mouth
    static final float FJORD_WALL = 2;      // format 78: the band a fjord's walls ease back down to the land over, in trough widths from its axis
    static final float FJORD_RIM_MAX = 80;  // format 78: blocks a fjord's rim stands at most above the sea (1,200 m)
    static final int FJORD_ICE = 24;        // format 78: a glacier surface lower than this above the sea over a fjord's trough has melted away
    static final float FJORD_AREA = 5;      // format 78: flow from which a fjord cell gets its trough, so fjords reach up their narrow heads and branches (Hydrology.GLACIER_AREA before)
    static final float GRABEN_FILL = 2, GRABEN_FILL_MAX = 8; // format 76: blocks under the smoothed land the basin's sediment floor lies; deepest hollow it fills
    static final int SPRING_TILT = 3;     // blocks the ground round a hot spring may rise above its pool
    static final float CRATER_OWN = 4;    // blocks above its volcano's own cone the ground may stand and still be cut by its crater
    static final float ICE_EDGE = 12;     // blocks below the land the ice surface sinks at cells without ice, so glaciers thin to their edges
    static final float ICE_DRAPE = 12;    // blocks of ice at most over the rock, ~180 m at Mountains 1.0 (format 55; from 56 over the rock blurred ICE_BLUR wide)
    static final double MAGMA_REACH = 0.6; // share of an active cone's reach out to which magma breaks through its ground in patches (format 58)
    static final float MAGMA_CRATER = 2;    // format 87: of the crater's radius: the hot ground round the vent, rim and all
    static final float MAGMA_FLANK = 0.15f; // format 87: heat left on the flanks out to MAGMA_REACH: a few steaming vents, not a rash
    static final float MAAR_RAIN = 400;     // format 88: mm a year round a young volcano over which rising magma meets groundwater: maars
    static final float MAAR_LAKE_RAIN = 700; // mm: wetter still, the water table stands inside the craters: maar lakes
    static final float MAAR_RADIUS = 24;    // blocks: a maar crater's mean radius
    static final float MAAR_DEPTH = 0.45f;  // of the radius: how far the crater's floor lies under its rim
    static final float MAAR_RING = 0.15f;   // of the radius: the tuff ring's height over the land at the crater's edge
    static final float MAAR_APRON = 1;      // of the radius: how far out from the edge the tuff ring thins to nothing
    static final float MAAR_CREST = 0.4f;   // of the radius: how far out from the edge the ring climbs to its crest (a cliff there left posts by the water)
    static final float MAAR_WALL = 0.6f;    // blocks per block: higher land round the crater is cut back this steep, which rock stands
    static final float MAAR_LEVEL = 0.8f;   // of the radius: the most the land round a maar may rise over its lowest point; steeper sites get none
    static final float MAAR_RAGGED = 0.25f; // format 113: of the radius: how far the edge strays in and out round the crater (overlapping blasts)
    static final float MAAR_FRAY = 0.1f;    // format 113: of the radius: how far 16-block noise frays the crater's and the tuff ring's edges
    static final float CRATER_RAGGED = 0.2f, CRATER_FRAY = 0.1f; // format 114: the same for a volcano's summit crater (not a caldera), of its radius
    static final float RIM_CALM = 1.3f, RIM_FADE = 0.5f; // format 115: of a caldera's radius: valleys raise no ridges out to RIM_CALM, full relief RIM_FADE further
    static final float RIM_CELLS = 1.5f, RIM_FADE_CELLS = 1; // format 164: cells added to both: the hole is cut in whole cells and blurred, wider than a small caldera's radius
    static final int CHIMNEY_GRID = 8;      // format 90: real blocks between fairy chimney sites (each may hold one)
    static final float CHIMNEY_SHARE = 0.35f; // of the sites on a tuff slope that hold a chimney
    static final float CHIMNEY_SLOPE = 0.3f; // blocks per block the ground must fall at a site: chimneys stand on valley sides, not the plain
    static final float CHIMNEY_BELOW = 30, CHIMNEY_DEEP = 600; // metres under the ignimbrite plain's level a site must lie: in a valley cut into it, not through it
    static final float CHIMNEY_RADIUS = 1.3f, CHIMNEY_HEIGHT = 6; // real blocks: the thinnest's radius and the shortest's height; up to twice that
    static final int GEYSER_FIELDS = 3, GEYSER_STEP = 32; // format 170: basins at most in a supervolcano's caldera; blocks (times zoom) between the spots tried
    static final float GEYSER_FIELD = 56;  // format 170: real blocks: a basin's half length
    static final int GEYSER_WATER = 4;     // blocks of water over a geyser's vent: the most Vanilla Backport's potent sulfur erupts or steams through
    static final int GEYSER_TRIES = 90;    // spots tried for the smaller springs of a basin
    static final float GEYSER_CONES = 0.25f; // share of the small springs that are geysers, on cones of their own sinter
    static final int TRAV_GRID = 256;       // format 91: real blocks between travertine sites (each may hold one)
    static final float TRAV_CHANCE = 1, TRAV_STRETCH = 0.05f; // share of sites with a spring; least crustal stretching (backArc) with faults deep enough to bring hot water up
    static final float TRAV_LENGTH = 48, TRAV_HALF = 4, TRAV_SPREAD = 0.35f; // real blocks: the terraces' mean length down the slope, half width at the spring, widening per block down
    static final int TRAV_STEP = 16;        // format 91: real blocks between the points searched for a fault scarp in a site's square
    static final float PORPHYRY_SHARE = 0.6f; // format 92: share of extinct arc volcanoes with a porphyry copper stock under them
    static final float STOCK_RADIUS = 16, STOCK_BURIAL = 60; // real blocks: the smallest stock's radius (up to twice it); deepest its top lies under the volcano's base
    static final float VEIN_REACH = 0.6f, VEIN_HALF = 0.025f; // of the cone's radius: where an erupting volcano's veins reach; their half width in noise units (~2 blocks)
    static final int KIMBERLITE_GRID = 1024; // real blocks between kimberlite sites (each may hold one pipe)
    static final float KIMBERLITE_SHARE = 0.3f, PIPE_RADIUS = 5; // share of craton sites with a pipe; real blocks: the narrowest pipe's radius at the surface (up to 9)
    static final float IRON_FIELD = 0.4f, COAL_FIELD = 0.35f, LAPIS_FIELD = 0.45f, COPPER_FIELD = 0.15f; // noise over which craton, basin, orogen and (format 169) arc rock holds its ore beds
    static final int PLACER_CELLS = 24;     // cells downstream of a gold deposit its river carries gold
    static final float PLACER_GOLD = 0.04f; // share of the bed's blocks that are gold just below the deposit, thinning out downstream
    static final float TRAV_POOL = 4, TRAV_TOL = 4; // real blocks: each pool's length down the slope; most the land may stand off its pool's level, or the site gets none
    static final int ICE_FLOOR_REACH = 16; // format 124: blocks either way the lowest rock under glacier ice is looked for: the valley floor it fills
    static final float ICE_FILL = 48;     // format 124: blocks a glacier stands over its valley floor at most (~720 m, a great valley glacier); 24 left 2% of a high range under ice, 72 the old 60%
    static final int ICE_BLUR = 8;        // blocks: half-width of each of the two box means the rock is blurred by under glacier ice (format 56)
    static final float ICE_SUMMER_MAX = 15; // °C: summers this warm melt any glacier tongue that reaches them
    static final float LAKE_SILL = 0.25f;   // cells: width of the rock sill between two lakes at different levels
    /**
     * Where a tile's columns are worked out in parallel: every core, at the lowest priority. On Java's shared pool, at
     * normal priority, each tile took every core for half a second, and the game's render and server threads, also at
     * normal priority, waited their turn: frames of 30-60 ms (tools/stutter.jsh: 56-60 frames over 10 ms a run; here
     * 1-2, worst ~11 ms). Tiles now yield to the game. The terrain doesn't depend on the threads.
     */
    static final java.util.concurrent.ForkJoinPool TILE_POOL = new java.util.concurrent.ForkJoinPool(
            Runtime.getRuntime().availableProcessors(), pool -> {
                java.util.concurrent.ForkJoinWorkerThread t = java.util.concurrent.ForkJoinPool.defaultForkJoinWorkerThreadFactory.newThread(pool);
                t.setName("Tectonic terrain " + t.getPoolIndex());
                t.setPriority(Thread.MIN_PRIORITY);
                t.setDaemon(true);
                return t;
            }, null, false);
    static final int BASE_BLOCK = 64, BASE_CACHE = 192; // real blocks per side of a shared square of plain columns (a power of two); squares kept (at most ~38 MB; 512 was no faster)
    static final int RELAX_TILE = 256, RELAX_STEPS = 23, RELAX_CACHE = 24; // blocks per rockfall tile (512 halves the margin overhead but 6 cached tiles thrash under parallel wide generation, and 16 cost ~250 MB; no whole-pipeline gain); rounds of rockfall (the tile margin is one more); tiles kept
    static final float RELAX_TALUS = 2, RELAX_RATE = 0.2f, SCREE_FALLEN = 4; // blocks up per block across that rock stands; share of the excess falling per round; blocks of rubble that make scree
    static final float RELAX_HARDNESS = 0.45f; // how much rock strength varies: the steepest stand about twice the weakest
    static final float RELAX_RATE_STABLE = 0.05f; // format 30: share of the excess per neighbour per round, stable with 8 neighbours (<= 1/16)
    static final float ICE_DDF = 2.2f;     // metres of ice melted per degree-year above freezing (6 mm a day per °C)
    static final float SCREE_PATCH = 0.1f, SCREE_FROST = 0.6f; // raggedness noise above which scree lies; how far frost lowers that bar
    static final float BRAID_FLOW = 400, BRAID_DROP = 3, MONSOON_BRAID = 0.75f; // flood-season rivers this big and gentle braid; summer rain share of a monsoon
    static final float ICE_LINE = -4;      // °C annual mean at a cell: colder, snow outlasts the summer and feeds glaciers
    static final float ICE_MELT = 0.7f;    // metres of ice melted a year per °C above that
    static final float ICE_THICK = 8, ICE_MAX = 40; // blocks of ice per (metres a year of ice flow)^0.4; thickest glacier
    static final float ICE_SHED = 5;      // format 40: blocks of that thickness ice needs before it stays: thin snowfields on open slopes melt or blow away
    static final float ICE_STEEP = 0.6f;  // format 40: blocks per block (~31 degrees) above which a cell's snow avalanches down instead of building ice
    static final float ICE_BARE = 1;      // format 40: °C summer mean at the ice surface above which the winter's snow melts off it: the ablation zone
    static final float MORAINE_HALF = 2, MORAINE_WANDER = 4; // format 40: real blocks: half-width of a medial moraine; how far it wanders off the centreline
    static final float TROUGH_SLOPE = 1, TROUGH_MAX = 1.5f; // trough half-width per block of depth (rim walls ~2 up per 1 across); most widening, inside the 3-cell lookup
    static final float MOUTH_SHORE = 0.2f; // land mask above the coastline (0.5 = deep inland) where rivers have come down to the sea
    static final float PERCHED_HOLD = 4; // blocks of level bank beside a river that runs above the land around it
    static final int BANK_RISE = 3, BANK_WIDTH = 4; // blocks above the water and out from it that a river keeps bare of soil
    static final double FLOW_RING = 40;                   // blocks: radius of the circle the lava-flow noise is read around
    static final int SPRING_AGE = 80, SPRING_GRID = 32;   // hotspot volcanoes younger than this still have hot springs; one per square at most
    static final float SPRING_CHANCE = 0.3f, GEYSER_SHARE = 0.2f, SPRING_FIELD = 0.35f;
    static final double SPRING_MARGIN = 8; // blocks: a spring and its rim stay this far inside its volcano's footprint
    static final double CALDERA_WALL = 128; // blocks inside a collapsed caldera's edge over which neighbouring cones' shaping fades out: format 63
    static final float FAN_RAIN = 700, FAN_STEEP = 6, FAN_GENTLE = 4;   // dry mountain fronts: steep reach above, gentle below
    static final float FAN_RADIUS = 90, FAN_SLOPE = 0.12f;           // blocks out from the apex, and fall per block
    static final double FAN_SPREAD = Math.toRadians(75);             // half-angle of the cone
    static final float SHORE_FULL = 0.15f, LAKE_TAPER = 40; // lake mask above which the shore stands at the surface; blocks it falls by the outer edge
    static final float OUTLET_RIM = 2, OUTLET_FALL = 1.5f; // format 163: blocks a lake's rim stands level beside its outlet river, then how many it falls per block
    static final float SILL_DEPTH = 2, SILL_SLOPE = 1.5f; // format 165: blocks of water over the rock at a lake's edge, and the most its floor falls per block from there
    static final float LAKE_METRES = 4;      // format 134: metres of a lake's depth per block, against 15 for the land's height at Mountains 1: lakes 3.75x as deep
    static final int POND_GRID = 128;                        // blocks: at most one pond per square this size
    static final float POND_RAIN = 450, POND_CHANCE = 0.3f, POND_LEVEL = 2, POND_BERM = 2; // mm a year; share of squares with a pond at most; blocks a rim may tilt
    static final float OASIS_RAIN = 250, OASIS_FLOW = 2, OASIS_WARM = 5; // format 95: mm a year below which springs make oases; flow (Hydrology.flow) a seep must gather, twice that for a sure one; °C below which the desert is polar (tundra), no oases
    static final float OASIS_CHANCE = 0.4f; static final int OASIS_SPREAD = 1; // format 95: share of pond squares over a sure aquifer with a pool (0.8 felt too common); cells out from the wadi a pool may sit
    static final float OASIS_MM = 900, OASIS_REACH = 24;     // format 95: rain-equivalent the spring gives round its pool; blocks past the berm its green ring reaches
    static final float OASIS_LOBES = 0.45f, OASIS_BAYS = 0.2f; // format 95: how far an oasis pool's shore swings in and out, as a share of its radius: broad lobes, small bays
    static final float OASIS_SMALL = 3, OASIS_BIG = 14, OASIS_STRETCH = 3; // format 95: blocks of an oasis pool's radius, most near the small end; up to 1 + this times as long as wide (a lake between dunes)
    static final float OASIS_BELT = 0.25f, OASIS_FAR = 80;  // format 95: the narrowest green belt as a share of OASIS_REACH (a small pool's few trees); blocks from a pool's middle past which nothing of it reaches
    static final int OASIS_NEAR = 4;                        // format 95: cells round the spring field where an oasis may reach: OASIS_FAR and the warp's drift, rounded up
    static final int KARST_GRID = 64;                       // blocks: at most one sinkhole per square this size
    static final float KARST_RAIN = 500, KARST_CHANCE = 0.35f; // mm: limestone dissolves above this; share of squares with a sinkhole at most
    static final float CENOTE_RAIN = 1200, CENOTE_SHARE = 0.4f; // wet karst: share of sinkholes that are water-filled cenotes
    static final float[] CENOTE_SIZE = {2.5f, 7, 10, 7};     // format 96: blocks, a typical radius of a jug's mouth, a cylinder, an aguada, a half-fallen cave
    static final float CENOTE_TABLE = 0.15f, CENOTE_DEEPEST = 16, CENOTE_MOUND = 0.4f; // format 96: blocks deeper the water lies per block the rim stands above the sea, the most; share of cylinders and caves with a rubble mound
    static final float BRAID_WIDTH = 2, BRAID_BARS = 0.25f;   // braided meltwater rivers: how much wider, and how much of them is gravel bar
    static final float OXBOW_FLOW = 300;                      // rivers this big leave oxbow lakes on their floodplains
    static final int OXBOW_RISE = 2;                          // blocks a bank may stand above the river and still be floodplain an oxbow lies on (format 51)
    static final float CIRQUE_WIDTH = 1.4f;              // cirque bowl radius, in trough half widths
    static final float MORAINE_HEIGHT = 10;              // blocks of rubble across a valley where its glacier ended
    static final float MORAINE_EDGE = 2.5f, MORAINE_SWING = 3, MORAINE_CLUMP = 1.5f; // format 93: blocks of ice depth under which its edge is rubbly: mean, swing over ~32 blocks, clumps over ~8
    static final float HORN_METRES = 2500, HORN_HEIGHT = 60, HORN_RADIUS = 72; // glaciated summits above this get pyramid peaks
    static final float SALT_RAIN = 350, SALT_RISE = 3;      // mm a year below which lake shores crust with salt; blocks above the lake
    static final float DUNE_RAIN = 250, DUNE_HEIGHT = 9;    // mm a year below which sand piles into dunes this many blocks high
    static final float ATOLL_SUMMIT = 100, ATOLL_DEEPEST = -2500, ATOLL_LATITUDE = 35; // sunken hotspot volcanoes in warm seas
    static final float ATOLL_SHARE = 0.4f;             // reef ring radius, as a share of the old volcano's footprint
    static final float REEF_HALF = 5, REEF_FRONT = 12; // blocks: half width of the reef crest, and of its steep outer face
    static final float CLIFF_METRES = 250, CLIFF_HEIGHT = 30;   // hard coasts above this get cliffs up to this many blocks
    static final float CANYON_RISE = 2f, CANYON_RISE_MAX = 50; // format 168: how far the plateau rose round a canyon, times the canyon's depth; at most, blocks
    static final int CANYON_RISE_REACH = 6;  // cells from a canyon's river over which that rise fades out
    static final float CANYON_HANG = 10;     // blocks a cell a side creek, lifted with the plateau, saws down to its canyon at most
    static final float GORGE_WALL = 0.5f;    // the same for a steep reach's gorge (none before 168: straight up)
    static final float CANYON_WALL = 0.8f;   // blocks of wall per block of depth (1.5 before 168)
    static final float WANDER_SOFT = 0.15f, WANDER_HARD = 0.32f; // format 167: land-mask units (about 100 blocks each) points and coves reach out and in, on soft and hard rock
    static final float DUNE_RISE = 5, DUNE_END = 0.21f; // format 167: blocks a coastal dune ridge stands; land-mask units inland the dunes end
    static final float DUNE_FOOT = 30, DUNE_SLOPE = 70; // format 167: blocks per land-mask unit the land under dunes rises at most, and the dunes' own tops
    static final int DUNE_TOP = 12;                    // format 167: blocks over the sea coastal dunes reach at most
    static final float STACK_REACH = 0.12f, STACK_NOISE = 0.72f; // how far out sea stacks stand, and how rare they are
    static final float STACK_FOOT = 0.6f, STACK_STEEP = 1.9f; // format 171: the noise a stack's foot begins at; how fast it climbs from there
    static final float BARRIER_METRES = 120;                  // soft coasts lower than this get barrier islands
    static final float BAR_CREST = 1.2f, BAR_SEA = 22, BAR_LAGOON = 32, BAR_DIVE = 8; // format 148: blocks its crest stands over SEA_Y; blocks it falls per land-mask unit to each side (about a beach's slope); blocks the crest sinks where an inlet cuts it
    static final float BARRIER_AT = 0.22f, BARRIER_HALF = 0.05f;  // offshore, in land-mask units: the island's middle and half width
    static final float CANYON_CUT = 0.8f, CANYON_MAX = 50; // canyon depth: share of the height above CANYON_HEIGHT; deepest cut // straight pieces per river reach when measuring distance to its curve
    static final double BULGE = 0.5;   // cells a reach's curve can stray from the straight line between its cells
    /** What lies on top of the ground where it is not soil, sand or bare rock. */
    public enum Cover { NONE, SALT, GRAVEL, SINTER, SPRING, CLIFF, BANK, SCREE, POND, BARE_ICE, MORAINE, ASH, IGNIMBRITE, CHIMNEY, CHIMNEY_CAP, TRAVERTINE, CENOTE, ROCK, DUNE, TURF, GEYSERITE, VENT, GEYSER, SULFUR, MAT_YELLOW, MAT_ORANGE, MAT_BROWN } // ROCK, DUNE, TURF (bare rock, dune sand, grass down to the water) on shores from 167; BARE_ICE, MORAINE on glacier ice, from format 40; ASH from 86; IGNIMBRITE (soil over tuff) from 89; CHIMNEY, CHIMNEY_CAP (bare tuff, its hard cap) from 90; TRAVERTINE from 91; CENOTE (a cenote's water, vines on its walls) from 96

    public static final int WATER_COLOR = 0x1e46b4, LAVA_COLOR = 0xff5a14, GLACIER_COLOR = 0xc8e6f5;
    public static final int NO_DEPOSIT_COLOR = 0x4a5048, ACTIVE_VOLCANO_COLOR = 0xE03C1E, EXTINCT_VOLCANO_COLOR = 0x50403A; // the map's land without ore; its volcano marks
    static final float GLACIER_MELT = -1;      // °C annual mean at a valley floor: colder, and today's glaciers still fill it
    static final float GLACIER_MIN_RAIN = 300; // mm: glaciers need snow to feed them
    static final float LOWLAND_BLOCKS = 20;    // below this height above the sea, rivers slow down, widen and meander
    static final float MEANDER = 2;            // cells of query wander: lowland rivers swing ~20 blocks to either side
    static final float DELTA_FLOW = 500;       // a river this big (the top ~15% of mouths) builds a delta where it meets a shallow sea
    static final float DELTA_SHELF = -150;     // metres: in deeper water the sediment slides away instead
    static final double DELTA_SPREAD = Math.toRadians(55); // half-angle of the fan
    static final int DISTRIBUTARIES = 4;
    static final float DELTA_APRON = 4;        // blocks of run per block of drop down the delta's underwater front

    /**
     * ground: top solid block. water, lava: top fluid block, or NO_WATER. ice: top of glacier ice standing on the
     * ground, or NO_WATER. fold: vertical shift of the rock layers, in blocks. volcanic: on a volcano's flanks, where
     * its own rock shows. rock: the bedrock's province.
     */
    public record Column(int ground, int water, int lava, int ice, Biome biome, int fold, boolean volcanic, Rock rock, Cover cover) {
        public static final int NO_WATER = Integer.MIN_VALUE;
    }

    public final PlanetData data;
    public final int circumference; // blocks once around the planet
    public final int zoom;          // world scale: each cell is BLOCKS_PER_CELL * zoom blocks wide
    public final int blocksPerCell;
    private final int span;         // circumference before zooming: the frame cells, warp and volcanoes live in
    private final int w, h;
    private final float[] groundY;  // per cell, in blocks
    private final float[] land;     // land/sea mask blurred over ~1.5 cells: its 0.5 contour is a smooth coastline
    private final float[] lakes;    // lake mask blurred the same way: smooth lake shores
    private final float[] lakeY;    // lake surface per cell, in blocks; NaN where there is no lake
    private final int originX, originY; // cell under block (0, 0): a spot worth spawning on
    private final long seed;
    private final float landMetresPerBlock;
    private final float shallowBlocks;   // blocks the shallow sea takes; 0 on planets saved before shelves
    private final float offshoreSlope;   // how fast the sea floor drops off the smooth coastline
    private final CellMap<Cone> conesByCell = new CellMap<>(); // every cell a cone reaches
    private final CellMap<Atoll> atollsByCell = new CellMap<>();
    private final float iceCapBelow;   // °C: older planets keep their old ice line
    private final boolean lowlandRivers;  // meanders and deltas: format 7; off on older planets, so their rivers stay put
    private final float riverWidth;
    private final float tableStep;        // format 77: blocks between tableland benches (PlanetSettings.cliffHeight)
    private final boolean organic;        // curved rivers, creeks, ragged deltas, patchy biomes: format 10
    private final boolean landforms;      // waterfalls, gorges, canyons and the other landforms: format 11
    private final boolean richBiomes;     // rivers, shores, ocean temperatures and mountain zones: format 12
    private final boolean forestVariety;  // forest patches and badlands: format 13
    private final boolean gullies;        // downhill gullies on mountainsides: format 14
    private final boolean massifs;        // mountain relief, varied gullies, rare ice spikes: format 15
    private final boolean wildRivers;     // twisting, pinching, ragged rivers with more creeks: format 16
    private final boolean folds;          // foothills, fold mountains, scree and ponds: format 17
    public final boolean snowLine;        // snow and ice follow the planet's climate, not each biome's fixed snow line: format 18
    private final boolean talus;          // talus on the cells, tamer relief on high ground: format 19
    private final boolean perchedBanks;   // banks above lower land ease down past a levee instead of ending in a wall: format 20
    private final boolean calderas;       // calderas and cinder cones: format 21
    private final boolean simCalderas;    // calderas simulated into the planet's cells, not stamped per block: format 22
    private final boolean glacierFlow;    // glaciers by mass balance flowing down their valleys, troughs widening with depth: format 23
    private final boolean seasons;        // summers and winters: biomes, glacier balance, frost scree, flood-season rivers: format 24
    public final boolean gentleShores;    // lakes flood hollows instead of cutting cliffs, springs on level ground, desert edges mixed: format 25
    private final boolean ownCraters;     // craters only where their volcano is the top of the land: format 26
    private final boolean iceSheets;      // glacier ice as one smooth surface over the land, merging and sloping to its edges: format 27
    private final boolean allTroughs, nearestLakes; // every trough cuts, so overlaps blend; lakes keep their own level, sills between: format 28
    public final boolean rockfall;        // block-scale rockfall over each tile of the world (relaxedColumn): format 29
    private final boolean solidShores;    // lakes never cut land standing far above them: format 30
    private final boolean rampShores;     // ...and cut less the higher it stands, so no wall where the limit is crossed: format 31
    private final boolean faults;         // a scarp along the trace of each strike-slip fault: format 32
    private final boolean simGullies;     // gullies cut by water running down the block terrain, not a laid pattern: format 33
    public final boolean foldedStrata;    // rock layers folded in collision belts, of varied thickness: format 34
    private final boolean deepTrenches;   // the abyss squeezed so ridges and trenches fit between sea level and bedrock: format 35
    private final boolean variedVolcanoes; // each volcano its own width, steepness, lobes and collapse scar, profile in blocks: format 36
    private final boolean variedShores;   // beaches wide in bays and at river mouths, narrow and shingly on headlands; no gully pits: format 37
    private final boolean wetBanks;       // rivers green their banks; active craters melt the ice around them: format 38
    private final boolean flowingIce;     // ice gathers in valleys fed from above, steep ground sheds it, the surface slopes smoothly: format 40
    private final boolean spreadFlow;     // block-scale runoff divides between lower neighbours: no comb of grooves on even slopes: format 41
    private final byte[] iceNear;         // per cell: the most ice (Hydrology.GLACIATED, FJORD) of any glacial trough segment within 3 cells
    private final int widthMask;          // w - 1 when w is a power of two (every planet the settings make), else -1
    private final boolean softBadlands;   // badlands only on high sedimentary rock, other high deserts stay desert: format 44
    private final boolean longWinters;    // snow, lake ice and snowy taiga only where frozen two-thirds of the year, not half: format 45
    private final boolean activeSummits;  // an erupting volcano's summit buries the massif's ridges round its crater: format 45
    private final boolean baseLevel;      // block-scale relief never digs below the nearest river's surface: format 46
    public final boolean noGravel;        // no gravel on top (the user: realistic, but it looks bad in play): sand under water, coarse dirt or stone on land: format 47
    public final boolean stoneBasins;     // basin rock layered stone and calcite, no sandstone bands (the user: they look odd): format 137
    private final boolean openMouths;     // a river's channel reaches land that rounds to sea level, so no dry sand line parts it from the sea: format 48
    private final boolean noDeltas;       // no deltas (the user: they look weird, thin marsh fingers between wide channels): format 49
    private final boolean openChannels;   // a river's channel runs on past the coastline at its depth, not into the beach's ramp: format 50
    private final boolean flatOxbows;     // oxbow lakes only on low floodplain, not dug as walled pits into high banks: format 51
    private final boolean deepBraids;     // a braided river keeps the plain river's channel down its middle, on land and past the coast: format 52
    public final boolean plainGround;     // where gravel was on land, the biome's own ground, not coarse dirt (the user: remove the patches): format 53
    public final boolean stillSteps;      // a river's one-block steps are not set flowing at load, only falls of two or more: format 54
    private final boolean drapedIce;      // glacier ice at most ICE_DRAPE thick, so it lies on the mountain instead of doming over it: format 55
    private final boolean blurredIce;     // that limit over the blurred rock (relaxTile), so the ice smooths over rock steps instead of copying them as walls: format 56
    public final boolean firn;            // above the snow line glacier ice lies under snow and firn (TectonicChunkGenerator.FIRN_DEPTH): format 57
    private final boolean magmaVents;     // patches of magma on active volcanoes, thickest round the crater (magmaPatch): format 58
    public final boolean noiseCaves;      // vanilla's noise caves under the terrain (mod.Caves): format 59
    public final boolean undergroundBiomes; // dripstone under limestone, lush caves under wet climates, the deep dark under old high crust (TectonicBiomeSource): format 60
    public final boolean openCaves;       // no cave pillars where the cave is open straight up to the sky (mod.Caves): format 72
    private final boolean lakeOutlets;    // a lake's shore ring leaves the channel of a lower river leaving it open: format 73
    private final boolean wetGorges;      // steep rivers on wet limestone and marble uplands cut gorges with wooded, craggy walls: format 74
    private final boolean faultBlocks;    // flat-topped fault blocks behind trenches that roll back (data.backArc): format 75
    private final boolean grabens;        // fault blocks taller where stretched more, stepped scarps, flat basin floors, rock layers lifted with the block: format 76
    private final boolean tablelands;     // uplifted flat-lying sedimentary rock as benches and cliffs, mesas and buttes: format 77
    private final float fjordArea;        // format 78: FJORD_AREA, before Hydrology.GLACIER_AREA (fjords themselves come from the planet file)
    private final boolean sunkAtolls;     // atolls only where the land at their volcano is under the sea: format 79
    private final boolean volcanoKinds;   // supervolcano calderas (from the planet file) and lava domes: format 81
    private final boolean lakeRivers;     // no river drawn along a reach from one lake cell to another: the lake is the water there: format 82
    private final boolean realCraters;    // a crater's rim is the land round it, its pit a bowl meeting that land: format 83
    private final boolean summitFloor;    // an erupting summit buries relief only down to the planet's own surface: format 84
    private final float[] hillRoom;       // format 80: blocks of height the land's hills and massifs grow from; on calm rock only its height over the lowest ground within BASE_REACH, blurred; null before
    private final float[] fjordRim;       // format 78: per fjord cell, the highest land within a cell of it (the valley's rim), at most FJORD_RIM_MAX over the sea; null before
    private final float[] sediment;       // format 77: the sedimentary platform (Rock.BASIN) blurred, 0-1 per cell
    private final float[] arcDist;        // format 76: data.backArcDist smoothed more, so faults bend round where the nearest trench changes instead of meeting in a crease
    static final int ARC_DIST_SMOOTHING = 6; // format 76: blur passes over it (cells)
    private final boolean baseFade;       // the base level fades out away from the river instead of ending where the river search does: format 61
    private final boolean wrappedRims;    // a crater floor finds its rim across the planet's seam too (format 42 used the unwrapped offset): format 62
    private final boolean calderaWalls;   // neighbouring cones' shaping fades across a caldera's edge instead of stopping at it: format 63
    public final boolean fastMath;        // distances by a plain square root instead of Math.hypot (same to the last bit or two); caves sealed from water only near it: format 43
    private final boolean smoothCones;    // collapse scars of even width, crater floors meet their own rim, peaks fade over lakes, lakes one biome: format 42
    private final int coneStyle;          // Volcano.ROUND, VARIED, SMOOTH_SCARS or BLOWN by format
    private final boolean blownFlanks;    // blown volcanoes: horseshoe craters, debris avalanches with hummocks, a dome in the young ones: format 85
    private final boolean ashFall;        // erupting arc volcanoes' ash blown downwind: format 86
    private final boolean hotCraters;     // magma patches round the crater, only a few vents on the flanks: format 87
    private final boolean maars;          // explosion craters with tuff rings and lakes round young volcanoes in wet country: format 88
    private final boolean raggedMaars;    // maars scalloped and drawn out, not round: format 113
    private final boolean raggedCraters;  // summit craters scalloped and drawn out, not round: format 114
    private final boolean wideCalm;       // that calm reaches the rim of a caldera only a few cells wide: format 164
    private final boolean calmRims;       // no valley ridges on caldera rims, which stood as thin walls: format 115
    private final boolean mesaWoods;      // badlands this high are wooded on top, cooler and wetter than the lowland: format 117
    private final boolean concave;        // mountains concave from valley floor to summit, not swelling domes: format 118
    private final boolean zoomedValleys;  // valley relief capped per block of cell width, not per cell, and smoothed once at World scale 2+: format 121
    private final boolean sharpRidges;    // Valleys' creep leaves crests sharp, rounds only lone spikes: format 137
    private final boolean broadMassifs;   // cells shed past 45°, valleys 0.7x: broad massifs instead of one-cell cones, for the look in game: format 138
    public final boolean fitStructures;   // structures fitted to our ground: beards in 3D, monuments on the sea floor, strongholds and trial chambers under it: format 139
    private final boolean trueBanks;      // banks held at the river's real water: sea level at a coastal fall, the lower level below a waterfall; a fall's rim and cut only near its river: format 140
    private final boolean rockFalls;      // waterfalls where hard rock gives way to soft, the lip at the change, plunge pools at their foot: format 141
    private final boolean mouthBanks;     // a river falling to the sea across the coastal strip holds its banks up only near the fall: format 142
    private final boolean tieredFalls;    // big drops fall in 2-3 tiers with pools between: format 143
    private final boolean alcoves;        // caves behind waterfall curtains, carved by the generator (`alcove`): format 144
    private final boolean poolRims;       // a bank inside the last plunge pool past the river's own lip joins the pool, not the rim: format 145
    private final boolean riverValleys;   // the land beside a river held at its real water after troughs and falls, a 2-block rim, no lift above a lip: no levee walls: format 146
    private final boolean softBars;       // barrier islands slope up out of the sea and dive under at their ends: format 148
    private final boolean rareDeepDark;   // the deep dark in patches widening with depth, as common as vanilla's: format 149
    private final boolean wornSpurs;      // a thin ridge between two rivers worn down to a rounded spur: format 150
    private final boolean trueTilts;      // no tilted blocks at the edge of the mapped trench distance, where they stood as thin walls: format 152
    private final boolean gentleSlopes;   // side valleys 0.45x instead of 0.7x, crests less jagged, the strongest drawn up into sharp ridges: format 153
    private final boolean fadingBelts;    // every border between two climates fades through stands of one in the other (stands): format 154
    public final boolean largeStands;     // those stands twice as wide with smooth edges, and ordered steps between climates (Biome.step) instead of mixed biomes: format 155
    public final boolean tallJungles;     // the wet tropics tall jungle, opening out as the rain thins or the dry season lengthens (Biome.wetTropics): format 156
    public final boolean dryUplands;      // dry high ground grows its own climate's vegetation (Biome.upland), not windswept hills everywhere: format 158
    private final boolean outletRims;     // a lake keeps a rim, falling steeply, on the banks of a river running out below it: format 163
    public final boolean createRocks;     // the Create mod's limestone, scoria and ore rocks in the strata, where it is installed: format 169
    private final boolean deepCanyons;    // the plateau round a canyon raised while its river saws down, steeper walls: format 168
    private final boolean shoreKinds;     // shores by their rock and sand: ragged rocky points with coves, dunes, grass to the water: format 167
    private final float[] rocky;          // format 167: per cell, blurred: how hard the rock at the coast is, 0-1
    private final boolean lakeSills;      // a lake's floor rises to a rock sill at its edge, where its river may fall away below it: format 165
    private final boolean lakeArms;       // rivers run on through a lake's narrow arms, which hold no lake water, to the lake: format 157
    private final boolean outletBanks;    // a lake's shore ring leaves the banks of a river running out below it: format 147
    private final boolean ruggedRock;     // hard rock (collision belts, arcs) keeps steep ridges however low it stands: format 122
    private final boolean jaggedCrests;   // high crests broken into many summits and cols: format 123
    private final boolean bareCrests;     // glacier ice fills the valleys up to a depth over their floor, ridges above it stand bare: format 124
    public final boolean wetMudOnly;      // tropical river banks mud only where level with the water; the dry bank above keeps the biome's ground: format 125
    private final boolean buttes;         // outliers in front of a tableland's cliffs: buttes and mesas capped by the plateau's own bed: format 126
    private final boolean oneCliff;       // tableland beds hard or soft: cliffs only where a hard bed crops out, talus slopes with faint ledges between; the caprock always a cliff: format 127
    private final boolean tableCanyons;   // rivers on tableland cut canyons in wetter country too, not only under CANYON_RAIN: format 128
    private final boolean largeValleys;   // valleys on Large and Huge planets too: the whole planet on a coarser grid, regions the game asks for on VALLEY_STEP (Valleys): format 131
    private final boolean buriedCraters;  // a volcano a younger neighbour's flank buried keeps less of its crater, none under CRATER_FILLED depths: format 132
    private final boolean coneFeet;       // a cone stands at most its own rise over the smooth land under it, so one on a plateau's edge lays no skirt at its base's height over the lowland: format 133
    private final boolean deepLakes;      // a lake's depth under its water a block per LAKE_METRES, not per landMetresPerBlock: format 134
    private final boolean drownedBanks;   // a river's banks and base level inside a lake's flooded shallows go under with them, judged by the land before the river raised it: format 136
    private final boolean levelBanks;     // format 118's bank guard holds a bank level with its river, not a block over it (a rim along every river): format 129
    private final boolean ignimbrites;    // tuff under the soil of supervolcanoes' ignimbrite plains (sim): format 89
    private final float[] tuff;           // format 89: 0..1 per cell, how much of it a supervolcano's ignimbrite covers
    private final boolean chimneys;       // fairy chimneys on the ignimbrite's slopes; ash and tuff ground gullied and screed like bare ground: format 90
    private final boolean wornStacks;     // sea stacks taper from a broad foot to a broken top, narrow ones lower: format 171
    public final boolean geyserBasins;    // geyser basins on supervolcanoes' caldera floors: format 170
    private final boolean travertines;    // travertine terraces where hot springs rise on graben faults: format 91
    public final boolean deposits;        // ore deposits where the geology put them (Deposits), vanilla's ores thinned: format 92
    public final boolean raggedMoraine;   // a glacier's edge rubble lies in clumps of mixed rock, not an even dark ring: format 93
    private final boolean tongueRivers;   // lava tongues never fill a river's channel: format 93
    private final boolean lakeBanks;      // a lake's shore slope never cuts a river's bank below its water: format 93
    private final boolean flatErgs;       // no dune seas: the user found the ridges' block steps striping the sand (format 94)
    private final boolean oases;          // spring-fed pools in a green ring where groundwater rises in desert (oasisField): format 95
    private final boolean variedCenotes;  // cenotes as jugs, cylinders, aguadas and half-fallen caves, deeper inland, one level each (karst()): format 96
    private final boolean naturalCones;   // volcanoes with small bulges, stretched along their vents, gullied upper flanks, a ragged summit edge; tuyas: format 97
    public final boolean deepCaves;       // caves stay deep under water and beside it, and open to the sky only on steep ground (mod): format 98
    public final boolean newBiomes;       // newer Minecraft's biomes where the game has them: pale garden, dappled forest, sulfur caves in volcanic arcs (mod): format 99
    public final boolean ecotones;        // belts where two climates' vegetation mixes, and the Mediterranean climate (Biome.ecotone): format 120
    private final boolean valleys;        // high land eroded again on points a quarter cell apart: valleys branching like a tree (Valleys): format 100
    private final boolean raggedBadlands; // badlands where the blurred basin rock and noise say, not by the nearest cell (squares of desert): format 101
    private final boolean lakeMouths;     // a river entering a lake runs on past its first lake cell's centre until it meets the water: format 103
    private final boolean riverHeads;     // rivers rise narrow, widening down their first reach, with ragged edges and banks there: format 104
    private final boolean slopeCraters;   // a crater cuts at most CRATER_MAX_CUT depths below the land: on a slope a tilted bowl, not a shaft: format 105
    private final boolean domes;          // dome mountains: the rock beds bowed over each, worn into hogback rings round its core: format 107
    private final boolean tiltBlocks;     // a tilted fault block (the Sierra Nevada) where the crust behind a trench starts to stretch: format 108
    private final float valleyDepth;      // times the massifs' relief the valleys may cut and the ridges stand: 1, and VALLEY_DEPTH from format 111
    private final float valleyCap;        // blocks of that relief at most: none, and VALLEY_CAP from format 112
    private final Valleys valleyGrid;     // format 100: the massifs as the water cut them; null before
    private final float[] placer;         // format 92: per cell, share of a river bed's blocks that are gold washed from a deposit upstream
    private volatile byte[] depositCells; // format 92: per cell, the Deposits.Kind ordinal it holds or -1, for the map and /tectonic (lazy)
    private final java.util.concurrent.ConcurrentHashMap<Integer, Travertine> springSites = new java.util.concurrent.ConcurrentHashMap<>(); // format 91: each site square's terraces, or NO_TRAVERTINE
    private final List<float[]> sheets = new ArrayList<>(); // format 90: each supervolcano's ignimbrite {u, v (cells), radius (blocks), mean land round it (metres)}
    private final float[] bay, silt;      // format 37: land mask blurred wide (above 0.5 in a bay); river sand reaching the coast
    private final java.util.concurrent.ConcurrentHashMap<Long, java.util.concurrent.CompletableFuture<Column[]>> relaxedTiles = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.concurrent.ConcurrentLinkedQueue<Long> tileOrder = new java.util.concurrent.ConcurrentLinkedQueue<>();
    private final java.util.concurrent.ConcurrentHashMap<Long, java.util.concurrent.CompletableFuture<Column[]>> baseBlocks = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.concurrent.ConcurrentLinkedQueue<Long> baseOrder = new java.util.concurrent.ConcurrentLinkedQueue<>();
    private final float[] iceTop;         // per cell: the glacier ice surface in blocks, below the ground where there is none (format 27)
    private final float[] glacier;        // per cell: today's glacier ice, blocks thick (format 23)
    private final boolean[] merged;       // per cell: ice here comes from two glaciers that joined upstream, so a medial moraine runs on it (format 40)
    private final float[] rangeY, foothill, orogen; // per cell, for folds: heavily smoothed height, how far a range nearby towers over it, collision belts blurred
    private final boolean[] glacialHead, glacialEnd; // per cell: where an Ice Age glacier began, and where it ended
    private final CellMap<Horn> hornsByCell = new CellMap<>();
    private final float[] cliffy, barriers; // per cell, blurred: hard high coasts that end in cliffs, soft low ones with barrier islands
    private final float[] raised;        // per cell: blocks the land rose round a canyon; null before format 168
    private final float[] riverLevel;    // per cell: river water level in blocks; below the ground where a dry upland's river cut a canyon
    private float[] plateauTop;          // format 127: per cell, the highest smooth land within PLATEAU_REACH cells: its caprock's level; null before
    private float[] footY, topY;         // format 118: per cell, the lowest river level and the highest land within CONCAVE_REACH cells; null before
    private final int[] mainDonor;       // per cell: the upstream neighbour bringing the most water, or -1
    private final float[] oasisField;    // per cell, 0-1: how readily a desert pool is spring-fed here (format 95), spread a cell out
    private final boolean[] oasisNear;   // per cell: an oasis's pool, berm or green may reach here (OASIS_NEAR cells round the field), so pond() must run
    private final CellMap<Delta> deltasByCell = new CellMap<>(); // by warped cell
    private final CellMap<Fan> deltasByCellFans = new CellMap<>(); // alluvial fans, by warped cell

    /** An alluvial fan at a mountain front: apex where the valley opens, spreading toward the stream's next cell. */
    private record Fan(double u, double v, double dirU, double dirV, float radius, float apex) {}

    /** A river mouth's fan of sediment, in warped cell coordinates: apex on the last land cell, pointing out to sea. */
    private record Delta(double u, double v, double dirU, double dirV, float radius, float half) {}

    /** Where a column sits on a delta: on its plain (marsh or a channel), or on the underwater front beyond it. */
    private record DeltaSpot(boolean plain, boolean channel, float channelHalf, float beyondFront, float fromAxis) {}

    /**
     * A volcano in blocks. Its flanks are already in the planet's cells (rivers run off them); per block we only
     * sharpen the summit and cut the crater. Planets saved before that (legacy) get the whole cone per block.
     */
    private record Cone(Volcano v, double x, double z, float radius, float craterRadius, float craterDepth, float height, boolean legacy,
                        boolean caldera, float[][] cinders, boolean collapsed, float rim, float lobes, float baseY, float kept, float dome, float domeTop,
                        float[] edge, Maar[] maars, int style) { // edge: from format 83 the rim as the land stands round the crater, NaN until first asked; style: Volcano's
        double reach() { // lobes: from format 36 a cone reaches further down some sides; a tuya's cliffs are too sharp for the cells all the way down
            return legacy ? radius : (style == Volcano.TUYA ? 1 : SUMMIT) * radius * lobes;
        }
    }
    public final int spawnCell;

    public Terrain(PlanetData data, long seed) {
        this(data, seed, 1, 1);
    }

    /**
     * mountainScale 1 is the default; 2 makes mountains twice as tall in blocks (and twice as steep). zoom (a power of
     * two) stretches the planet sideways: continents, coasts and valleys get wider, while rivers, small bumps and rock
     * layers keep their size in blocks.
     */
    public Terrain(PlanetData data, long seed, float mountainScale, int zoom) {
        this(data, seed, mountainScale, zoom, 1);
    }

    /** riverWidth: rivers, creeks and delta channels this many times wider in blocks. */
    public Terrain(PlanetData data, long seed, float mountainScale, int zoom, float riverWidth) {
        this(data, seed, mountainScale, zoom, riverWidth, TABLE_STEP);
    }

    /** cliffHeight: blocks from one tableland bench to the next, the height of each of its cliffs (format 77). */
    public Terrain(PlanetData data, long seed, float mountainScale, int zoom, float riverWidth, float cliffHeight) {
        this(data, seed, mountainScale, zoom, riverWidth, cliffHeight, null);
    }

    /** start: latitude and longitude spawn goes nearest to (PlanetSettings.startPlace), or null for anywhere by seed. */
    public Terrain(PlanetData data, long seed, float mountainScale, int zoom, float riverWidth, float cliffHeight, double[] start) {
        this.riverWidth = riverWidth;
        tableStep = cliffHeight;
        this.data = data;
        this.seed = seed;
        this.zoom = zoom;
        landMetresPerBlock = LAND_METRES_PER_BLOCK / mountainScale;
        boolean shelves = data.format >= 6;
        shallowBlocks = shelves ? SHALLOW_METRES / SHALLOW_METRES_PER_BLOCK : 0;
        offshoreSlope = shelves ? 16 : 60;
        lowlandRivers = data.format >= 7;
        organic = data.format >= 10;
        landforms = data.format >= 11;
        richBiomes = data.format >= 12;
        forestVariety = data.format >= 13;
        gullies = data.format >= 14;
        massifs = data.format >= 15;
        wildRivers = data.format >= 16;
        folds = data.format >= 17;
        talus = data.format >= 19;
        perchedBanks = data.format >= 20;
        calderas = data.format >= 21;
        simCalderas = data.format >= 22;
        glacierFlow = data.format >= 23;
        seasons = data.format >= 24;
        gentleShores = data.format >= 25;
        ownCraters = data.format >= 26;
        iceSheets = data.format >= 27;
        allTroughs = nearestLakes = data.format >= 28;
        rockfall = data.format >= 29;
        solidShores = data.format >= 30;
        rampShores = data.format >= 31;
        faults = data.format >= 32;
        simGullies = data.format >= 33;
        foldedStrata = data.format >= 34;
        deepTrenches = data.format >= 35;
        variedVolcanoes = data.format >= 36;
        variedShores = data.format >= 37;
        wetBanks = data.format >= 38;
        flowingIce = data.format >= 40;
        spreadFlow = data.format >= 41;
        smoothCones = data.format >= 42;
        fastMath = data.format >= 43;
        softBadlands = data.format >= 44;
        longWinters = data.format >= 45;
        activeSummits = data.format >= 45;
        baseLevel = data.format >= 46;
        noGravel = data.format >= 47;
        stoneBasins = data.format >= 137;
        openMouths = data.format >= 48;
        noDeltas = data.format >= 49;
        openChannels = data.format >= 50;
        flatOxbows = data.format >= 51;
        deepBraids = data.format >= 52;
        plainGround = data.format >= 53;
        stillSteps = data.format >= 54;
        drapedIce = data.format >= 55;
        blurredIce = data.format >= 56;
        firn = data.format >= 57;
        magmaVents = data.format >= 58;
        noiseCaves = data.format >= 59;
        openCaves = data.format >= 72;
        lakeOutlets = data.format >= 73;
        wetGorges = data.format >= 74;
        faultBlocks = data.format >= 75;
        grabens = data.format >= 76;
        arcDist = grabens ? data.backArcDist.clone() : null;
        tablelands = data.format >= 77;
        fjordArea = data.format >= 78 ? FJORD_AREA : Hydrology.GLACIER_AREA;
        sunkAtolls = data.format >= 79;
        volcanoKinds = data.format >= 81;
        lakeRivers = data.format >= 82;
        realCraters = data.format >= 83;
        summitFloor = data.format >= 84;
        for (int pass = 0; grabens && pass < ARC_DIST_SMOOTHING; pass++) blur3x3(arcDist);
        undergroundBiomes = data.format >= 60;
        baseFade = data.format >= 61;
        wrappedRims = data.format >= 62;
        calderaWalls = data.format >= 63;
        widthMask = (data.w & (data.w - 1)) == 0 ? data.w - 1 : -1;
        blownFlanks = data.format >= 85;
        ashFall = data.format >= 86;
        hotCraters = data.format >= 87;
        maars = data.format >= 88;
        raggedMaars = data.format >= 113;
        raggedCraters = data.format >= 114;
        calmRims = data.format >= 115;
        wideCalm = data.format >= 164;
        mesaWoods = data.format >= 117;
        concave = data.format >= 118;
        zoomedValleys = data.format >= 121;
        sharpRidges = data.format >= 137;
        broadMassifs = data.format >= 138;
        fitStructures = data.format >= 139;
        trueBanks = data.format >= 140;
        rockFalls = data.format >= 141;
        mouthBanks = data.format >= 142;
        tieredFalls = data.format >= 143;
        alcoves = data.format >= 144;
        poolRims = data.format >= 145;
        riverValleys = data.format >= 146;
        outletBanks = data.format >= 147;
        softBars = data.format >= 148;
        rareDeepDark = data.format >= 149;
        wornSpurs = data.format >= 150;
        trueTilts = data.format >= 152;
        gentleSlopes = data.format >= 153;
        fadingBelts = data.format >= 154;
        largeStands = data.format >= 155;
        tallJungles = data.format >= 156;
        lakeArms = data.format >= 157;
        dryUplands = data.format >= 158;
        outletRims = data.format >= 163;
        lakeSills = data.format >= 165;
        shoreKinds = data.format >= 167;
        deepCanyons = data.format >= 168;
        createRocks = data.format >= 169;
        ruggedRock = data.format >= 122;
        jaggedCrests = data.format >= 123;
        bareCrests = data.format >= 124;
        wetMudOnly = data.format >= 125;
        buttes = data.format >= 126;
        oneCliff = data.format >= 127;
        tableCanyons = data.format >= 128;
        levelBanks = data.format >= 129;
        ignimbrites = data.format >= 89;
        chimneys = data.format >= 90;
        geyserBasins = data.format >= 170;
        wornStacks = data.format >= 171;
        travertines = data.format >= 91;
        deposits = data.format >= 92;
        raggedMoraine = data.format >= 93;
        tongueRivers = data.format >= 93;
        lakeBanks = data.format >= 93;
        flatErgs = data.format >= 94;
        oases = data.format >= 95;
        variedCenotes = data.format >= 96;
        naturalCones = data.format >= 97;
        deepCaves = data.format >= 98;
        newBiomes = data.format >= 99;
        ecotones = data.format >= 120;
        largeValleys = data.format >= 131;
        buriedCraters = data.format >= 132;
        coneFeet = data.format >= 133;
        deepLakes = data.format >= 134;
        drownedBanks = data.format >= 136;
        valleys = data.format >= 100 && (data.w <= VALLEY_WIDEST || largeValleys);
        raggedBadlands = data.format >= 101;
        lakeMouths = data.format >= 103;
        riverHeads = data.format >= 104;
        slopeCraters = data.format >= 105;
        domes = data.format >= 107;
        tiltBlocks = data.format >= 108 && grabens;
        valleyDepth = data.format >= 111 ? VALLEY_DEPTH : 1;
        valleyCap = data.format >= 112 ? VALLEY_CAP * (data.format >= 121 ? zoom : 1) : Float.MAX_VALUE; // format 121: a wider cell holds deeper valleys at the same steepness
        coneStyle = blownFlanks ? Volcano.BLOWN : smoothCones ? Volcano.SMOOTH_SCARS : variedVolcanoes ? Volcano.VARIED : Volcano.ROUND;
        snowLine = data.format >= 18;
        iceCapBelow = data.format >= 8 ? Biome.ICE_CAP_BELOW : Biome.OLD_ICE_CAP_BELOW;
        w = data.w;
        h = data.h;
        span = w * BLOCKS_PER_CELL;
        blocksPerCell = BLOCKS_PER_CELL * zoom;
        circumference = span * zoom;
        groundY = new float[w * h];
        land = new float[w * h];
        lakes = new float[w * h];
        lakeY = new float[w * h];
        for (int g = 0; g < groundY.length; g++) {
            groundY[g] = toY(data.metres[g]);
            land[g] = data.metres[g] >= 0 ? 1 : 0;
            lakes[g] = Float.isNaN(data.lakeMetres[g]) ? 0 : 1;
            lakeY[g] = (float) Math.floor(toY(data.lakeMetres[g])); // NaN stays NaN
        }
        if (talus) talus();
        for (int pass = 0; pass < 3; pass++) blur3x3(land);
        bay = variedShores ? land.clone() : null;
        rocky = shoreKinds ? rockyCoasts() : null;
        silt = variedShores ? new float[w * h] : null;
        for (int g = 0; variedShores && g < w * h; g++) // rivers reaching the sea bring the sand that beaches are made of
            silt[g] = data.metres[g] >= 0 && data.receiver[g] >= 0 && data.metres[data.receiver[g]] < 0 ? Math.min(1, data.flow[g] / (8 * Hydrology.RIVER_AREA)) : 0;
        for (int pass = 0; variedShores && pass < 6; pass++) { blur3x3(bay); blur3x3(silt); }
        for (int pass = 0; pass < 2; pass++) blur3x3(lakes);
        sediment = tablelands ? new float[w * h] : null;
        for (int g = 0; tablelands && g < w * h; g++) sediment[g] = data.rock[g] == Rock.BASIN.ordinal() ? 1 : 0;
        for (int pass = 0; tablelands && pass < 3; pass++) blur3x3(sediment);
        tuff = ignimbrites ? new float[w * h] : null;
        for (Volcano v : ignimbrites ? data.volcanoes : List.<Volcano>of()) {
            if (!v.supervolcano()) continue;
            float r = Hydrology.SUPER_APRON * v.superBlocks() / BLOCKS_PER_CELL;
            for (int dy = -(int) r; dy <= r; dy++)
                for (int dx = -(int) r; dx <= r; dx++)
                    if (Math.hypot(dx, dy) < r && v.v() + dy >= 0 && v.v() + dy < h) tuff[cell((int) v.u() + dx, (int) v.v() + dy)] = 1;
        }
        for (int pass = 0; ignimbrites && pass < 2; pass++) blur3x3(tuff);
        for (Volcano v : chimneys ? data.volcanoes : List.<Volcano>of()) { // the plain's level, as Hydrology.ignimbrite laid it (near enough)
            if (!v.supervolcano()) continue;
            float r = v.superBlocks() / BLOCKS_PER_CELL, sum = 0;
            int k = 0;
            for (int dy = -(int) (Hydrology.SUPER_APRON * r); dy <= Hydrology.SUPER_APRON * r; dy++)
                for (int dx = -(int) (Hydrology.SUPER_APRON * r); dx <= Hydrology.SUPER_APRON * r; dx++) {
                    double e = Math.hypot(dx, dy) / r;
                    if (e < 1 || e >= Hydrology.SUPER_APRON || v.v() + dy < 0 || v.v() + dy >= h) continue;
                    sum += data.metres[cell((int) v.u() + dx, (int) v.v() + dy)];
                    k++;
                }
            sheets.add(new float[]{v.u(), v.v(), v.superBlocks(), k > 0 ? sum / k : v.baseMetres()});
        }
        // A high plain on an old craton or a sedimentary platform is not rugged for being high: no plates squeeze it, and
        // rivers can cut it only as deep as the low ground they drain to (the High Plains, the Highveld). Mountain belts,
        // arcs and volcanic land keep relief that grows with height.
        hillRoom = data.format >= 80 ? new float[w * h] : null;
        for (int g = 0; hillRoom != null && g < w * h; g++) { // ponytail: plain 9x9 min, a separable one if world load ever drags
            float low = groundY[g];
            for (int dy = -BASE_REACH; dy <= BASE_REACH; dy++)
                for (int dx = -BASE_REACH; dx <= BASE_REACH; dx++) low = Math.min(low, groundY[cell(g % w + dx, g / w + dy)]);
            boolean calm = data.rock[g] == Rock.CRATON.ordinal() || data.rock[g] == Rock.BASIN.ordinal();
            hillRoom[g] = Math.max(groundY[g] - Math.max(SEA_Y, low), CALM_HILLS * (groundY[g] - SEA_Y)) + (calm ? 0 : MAX_Y);
        }
        for (int pass = 0; hillRoom != null && pass < 3; pass++) blur3x3(hillRoom); // eases from plain to range over a few cells
        fjordRim = data.format >= 78 ? new float[w * h] : null;
        for (int c = 0; fjordRim != null && c < w * h; c++) {
            if (data.ice[c] != Hydrology.FJORD) continue;
            float top = groundY[c];
            for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) top = Math.max(top, groundY[cell(c % w + dx, c / w + dy)]);
            fjordRim[c] = Math.min(top, SEA_Y + FJORD_RIM_MAX);
        }
        rangeY = folds ? new float[w * h] : null;
        foothill = folds ? new float[w * h] : null;
        orogen = folds ? new float[w * h] : null;
        for (int g = 0; folds && g < w * h; g++) {
            rangeY[g] = Math.max(groundY[g], SEA_Y);
            orogen[g] = data.rock[g] == Rock.OROGEN.ordinal() || data.metres[g] > FOLD_BELT_METRES ? 1 : 0; // collision belts and every high range
            float top = groundY[g];
            for (int dy = -FOOTHILL_REACH; dy <= FOOTHILL_REACH; dy++)
                for (int dx = -FOOTHILL_REACH; dx <= FOOTHILL_REACH; dx++) top = Math.max(top, groundY[cell(g % w + dx, g / w + dy)]);
            foothill[g] = top - groundY[g];
        }
        for (int pass = 0; folds && pass < 6; pass++) blur3x3(rangeY);
        for (int pass = 0; folds && pass < 2; pass++) blur3x3(foothill);
        for (Volcano v : folds ? data.volcanoes : List.<Volcano>of()) { // a cone is high but not a fold belt: no rings around it
            int r = (int) Math.ceil(v.radiusBlocks() / BLOCKS_PER_CELL) + 1;
            for (int dy = -r; dy <= r; dy++)
                for (int dx = -r; dx <= r; dx++) orogen[cell(Math.round(v.u()) + dx, Math.round(v.v()) + dy)] = 0;
        }
        for (int pass = 0; folds && pass < 8; pass++) blur3x3(orogen); // out over the flanks
        mainDonor = new int[w * h];
        java.util.Arrays.fill(mainDonor, -1);
        for (int c = 0; c < w * h; c++) {
            int r = data.receiver[c];
            if (r >= 0 && (mainDonor[r] < 0 || data.flow[c] > data.flow[mainDonor[r]])) mainDonor[r] = c;
        }
        spawnCell = spawnCell(start);
        originX = spawnCell % w;
        originY = spawnCell / w;
        riverLevel = groundY.clone();
        if (landforms) canyons();
        raised = deepCanyons ? raiseCanyons() : null;
        if (concave) feet();
        if (oneCliff) plateauTops();
        cliffy = new float[w * h];
        barriers = new float[w * h];
        if (landforms) coastTypes();
        glacialHead = new boolean[w * h];
        glacialEnd = new boolean[w * h];
        if (landforms) glacialForms();
        iceNear = new byte[w * h]; // nearestRiver's trough search turns up nothing on most land: skip it there
        for (int c = 0; c < w * h; c++) {
            if (data.receiver[c] < 0 || data.metres[c] < 0 || data.ice[c] == 0 || data.flow[c] <= (data.ice[c] == Hydrology.FJORD ? Math.min(fjordArea, Hydrology.GLACIER_AREA) : Hydrology.GLACIER_AREA)) continue;
            for (int dy = -3; dy <= 3; dy++)
                for (int dx = -3; dx <= 3; dx++) {
                    int y = c / w + dy;
                    if (y >= 0 && y < h) { int k = cell(c % w + dx, y); iceNear[k] = (byte) Math.max(iceNear[k], data.ice[c]); }
                }
        }
        glacier = glacierFlow ? glaciers() : null;
        merged = flowingIce ? new boolean[w * h] : null;
        if (flowingIce) { // the rock between two joining glaciers rides on down the middle of the one they make
            int[] donors = new int[w * h];
            Integer[] high = new Integer[w * h];
            for (int g = 0; g < w * h; g++) {
                high[g] = g;
                int r = data.receiver[g];
                if (glacier[g] > 1 && r >= 0 && glacier[r] > 1) donors[r]++;
            }
            java.util.Arrays.sort(high, (a, b) -> Float.compare(data.metres[b], data.metres[a]));
            for (int g : high) {
                merged[g] |= donors[g] >= 2;
                int r = data.receiver[g];
                if (merged[g] && r >= 0 && glacier[r] > 1) merged[r] = true;
            }
        }
        iceTop = iceSheets ? new float[w * h] : null;
        for (int g = 0; iceSheets && g < w * h; g++) // the ice surface per cell: land plus ice, sinking away from the ice, down to a lake's water
            iceTop[g] = glacier[g] > 1 ? Math.min(groundY[g] + glacier[g], Float.isNaN(lakeY[g]) ? Float.MAX_VALUE : lakeY[g]) : groundY[g] - ICE_EDGE;
        // From format 40 the ice surface is smoothed over the ice itself: ice flows, so its surface slopes evenly down
        // the valley instead of doming over each cell's centre.
        for (int pass = 0; flowingIce && iceSheets && pass < 3; pass++) {
            float[] next = iceTop.clone();
            for (int g = 0; g < w * h; g++) {
                if (glacier[g] <= 1) continue;
                float sum = 0, n = 0;
                for (int dy = -1; dy <= 1; dy++)
                    for (int dx = -1; dx <= 1; dx++) {
                        int c = cell(g % w + dx, g / w + dy);
                        if (glacier[c] > 1) { sum += iceTop[c]; n++; }
                    }
                next[g] = Math.min(sum / n, Float.isNaN(lakeY[g]) ? Float.MAX_VALUE : lakeY[g]);
            }
            System.arraycopy(next, 0, iceTop, 0, next.length);
        }
        cones();
        // From format 92 rivers wash gold out of the deposits they cut and drop it downstream in their gravel (placers).
        placer = deposits ? new float[w * h] : null;
        for (Volcano v : deposits ? data.volcanoes : List.<Volcano>of()) {
            if (v.gone() || !porphyry(v) && !veins(v)) continue;
            int g = cell(Math.round(v.u()), Math.round(v.v()));
            for (int k = 0; k < PLACER_CELLS && g >= 0; k++, g = data.receiver[g]) placer[g] = Math.max(placer[g], PLACER_GOLD * (1 - k / (float) PLACER_CELLS));
        }
        for (Volcano v : landforms ? data.volcanoes : List.<Volcano>of()) {
            float summit = v.surfaceMetres(0);
            if (!v.hotspot() || v.gone() || summit > ATOLL_SUMMIT || summit < ATOLL_DEEPEST || Math.abs(Climate.latitude((int) v.v(), h)) > ATOLL_LATITUDE) continue;
            // From format 79 only where the land there really lies under the sea: a volcano that grew from the sea floor
            // has a cone summit below the sea by itself, but where it stands on land its lagoon, laid 4 blocks under the
            // sea, cut a pit through the mountain (2,800 m up, x 15742 z 2194, seed -4666279112198633610).
            if (sunkAtolls && data.metres[cell(Math.round(v.u()), Math.round(v.v()))] > ATOLL_SUMMIT) continue;
            Atoll a = new Atoll(wrapBlocks((v.u() - originX) * BLOCKS_PER_CELL), (v.v() - originY) * BLOCKS_PER_CELL, ATOLL_SHARE * v.radiusBlocks());
            int reach = (int) Math.ceil((a.radius * 1.3 + REEF_HALF + REEF_FRONT) / BLOCKS_PER_CELL) + 1, cu = Math.round(v.u()), cv = Math.round(v.v());
            for (int dy = -reach; dy <= reach; dy++)
                for (int dx = -reach; dx <= reach; dx++) atollsByCell.add(cell(cu + dx, cv + dy), a);
        }
        for (int c = 0; landforms && c < w * h; c++) {
            int r = data.receiver[c], up = mainDonor[c];
            if (r < 0 || up < 0 || data.flow[c] < CREEK_AREA || data.ice[c] != 0 || data.precipitation[c] > FAN_RAIN || data.metres[r] < 0) continue;
            if (groundY[up] - groundY[c] < FAN_STEEP || groundY[c] - groundY[r] > FAN_GENTLE) continue;
            double du = wrap(r % w - c % w), dv = r / w - c / w, len = hyp(du, dv);
            Fan fan = new Fan(c % w, c / w, du / len, dv / len, FAN_RADIUS * zoom, groundY[c] + 2);
            for (int dy = -3; dy <= 3; dy++)
                for (int dx = -3; dx <= 3; dx++) deltasByCellFans.add(cell(c % w + dx, c / w + dy), fan);
        }
        // Oases (format 95): in warm desert the rain of a whole catchment soaks into the floor of its wadi and runs on under
        // it; where enough has gathered the water table stands close enough to the surface for a hollow to hold it (the
        // Draa and Ziz valleys, the Tafilalt). Hydrology's flow is that gathered rain. Where a river runs, its banks are
        // green already (format 38); polar desert has no oases.
        oasisField = oases ? new float[w * h] : null;
        oasisNear = oases ? new boolean[w * h] : null;
        if (oases) {
            float[] seep = new float[w * h];
            for (int c = 0; c < w * h; c++) {
                if (data.metres[c] < 0 || data.ice[c] != 0 || !Float.isNaN(data.lakeMetres[c]) || data.flow[c] >= Hydrology.RIVER_AREA || data.temperature[c] < OASIS_WARM) continue;
                seep[c] = smoothstep((OASIS_RAIN - data.precipitation[c]) / 100) * smoothstep(data.flow[c] / OASIS_FLOW - 1);
            }
            for (int c = 0; c < w * h; c++) // a cell out, so a pool can sit anywhere on the valley floor
                for (int dy = -OASIS_SPREAD; dy <= OASIS_SPREAD; dy++)
                    for (int dx = -OASIS_SPREAD; dx <= OASIS_SPREAD; dx++) oasisField[c] = Math.max(oasisField[c], seep[cell(c % w + dx, c / w + dy)]);
            for (int c = 0; c < w * h; c++)
                for (int dy = -OASIS_NEAR; oasisField[c] > 0 && dy <= OASIS_NEAR; dy++)
                    for (int dx = -OASIS_NEAR; dx <= OASIS_NEAR; dx++) oasisNear[cell(c % w + dx, c / w + dy)] = true;
        }
        for (int c = 0; lowlandRivers && !noDeltas && c < w * h; c++) { // from format 49 none: rivers meet the sea at a plain mouth
            int r = data.receiver[c];
            if (r < 0 || data.metres[c] < 0 || data.metres[r] >= 0 || data.metres[r] < DELTA_SHELF || data.flow[c] <= DELTA_FLOW
                    || data.ice[c] == Hydrology.FJORD || !Float.isNaN(data.lakeMetres[c])) continue;
            double du = wrap(r % w - c % w), dv = r / w - c / w, len = hyp(du, dv);
            float radius = Math.min(224, 64 + 2 * (float) Math.sqrt(data.flow[c])) * zoom; // reaches as many cells out to sea
            Delta delta = new Delta(c % w, c / w, du / len, dv / len, radius, riverWidth * Math.min(40, 2 + 0.12f * (float) Math.sqrt(data.flow[c])));
            int reach = (int) Math.ceil(radius / blocksPerCell) + 2;
            for (int dy = -reach; dy <= reach; dy++)
                for (int dx = -reach; dx <= reach; dx++)
                    deltasByCell.add(cell(c % w + dx, c / w + dy), delta);
        }
        // Last: the valleys sample the finished rivers and lakes.
        int across = Math.max(1, w / VALLEY_WIDEST); // format 131: on Large and Huge the whole planet on a coarser grid, Medium's point count, and regions on VALLEY_STEP
        valleyGrid = valleys ? new Valleys(this::valleyLand, w, h, BLOCKS_PER_CELL, originX, originY, VALLEY_STEP * across, across > 1 ? VALLEY_STEP : 0, zoom, zoomedValleys && zoom > 1 ? 1 : Valleys.SMOOTH, sharpRidges,
                c -> Math.min(hillRoom[c], groundY[c] - SEA_Y) > VALLEY_HIGH) : null;
    }

    /**
     * Every volcano's cone at block scale, listed by the cells it reaches. Its own method, out of the constructor: a method
     * over 8,000 bytes of bytecode is never compiled (HotSpot's DontCompileHugeMethods), and every loop in it runs interpreted.
     */
    private void cones() {
        for (Volcano v : data.volcanoes) {
            if (v.gone()) continue;
            boolean legacy = Float.isNaN(v.baseMetres());
            int style = naturalCones ? v.tuya(h) ? Volcano.TUYA : Volcano.NATURAL : coneStyle;
            Volcano placed = legacy ? v.withBase(toMetres(cubic(groundY, v.u(), v.v()))) : v;
            float radius = placed.radiusBlocks(), height = toY(placed.surfaceMetres(0)) - toY(placed.baseMetres());
            if (height < 8) continue;
            double cx = wrapBlocks((v.u() - originX) * BLOCKS_PER_CELL), cz = (v.v() - originY) * BLOCKS_PER_CELL;
            int key = Math.round(v.u() * 7919) ^ Math.round(v.v() * 104729);
            // Calderas: an old volcano's summit, emptied by its last great eruption, falls in: a wide flat-floored basin
            // under steep walls, filled by a lake (Crater Lake). Extinct arc volcanoes and middle-aged shields.
            boolean collapsed = simCalderas && (v.caldera() || volcanoKinds && v.supervolcano()); // from format 22 the simulation built it, lake and all
            boolean caldera = calderas && !simCalderas && height >= CALDERA_MIN && !v.active()
                    && hash01(key) < (v.hotspot() ? (v.age() < CALDERA_AGE ? CALDERA_SHIELDS : 0) : CALDERA_SHARE);
            float craterRadius = collapsed || style == Volcano.TUYA ? 0 : caldera ? CALDERA_RADIUS * radius : radius * (v.hotspot() ? 0.08f : 0.06f) + 5; // a tuya's lava cap: no crater
            float craterDepth = caldera ? Math.min(CALDERA_DEPTH, 0.3f * height) : Math.min(25, 0.1f * height);
            // Cinder cones: young volcanoes scatter small steep cones of their own over their flanks.
            boolean young = v.hotspot() ? v.age() < CINDER_AGE : v.active();
            float[][] cinders = new float[calderas && young ? 2 + (int) (4 * hash01(key + 1)) : 0][];
            for (int i = 0; i < cinders.length; i++) {
                double a = 2 * Math.PI * hash01(key + 10 + i), d = radius * (0.3 + 0.5 * hash01(key + 20 + i));
                float r = CINDER_RADIUS * (0.6f + 0.8f * hash01(key + 30 + i));
                cinders[i] = new float[]{(float) (cx + d * Math.cos(a)), (float) (cz + d * Math.sin(a)), r, CINDER_STEEP * r};
            }
            // From format 88 maars: where the ground is wet, magma rising beside the volcano meets groundwater and blows
            // out craters below the land, ringed by low tuff (the Eifel, Ubehebe); a lake fills them in wet country.
            float wet = bilinear(data.precipitation, v.u(), v.v());
            Maar[] maarField = new Maar[maars && young && wet > MAAR_RAIN ? 1 + (int) (3 * hash01(key + 50)) : 0];
            for (int i = 0; i < maarField.length; i++) {
                float r = MAAR_RADIUS * (0.7f + 0.6f * hash01(key + 60 + i));
                // Spread round the volcano: two overlapping, one's pit dug beside the other's lake (x -15551 z 6184).
                double a = 2 * Math.PI * (hash01(key + 70) + (i + 0.3 * hash01(key + 71 + i)) / maarField.length), d = Math.max(0, radius - (2 + MAAR_APRON) * r) * (0.8 + 0.2 * hash01(key + 80 + i)); // low on the flank, where it levels out
                maarField[i] = new Maar(cx + d * Math.cos(a), cz + d * Math.sin(a), r, wet > MAAR_LAKE_RAIN, new float[]{Float.NaN});
            }
            float rim = toY(placed.surfaceMetres(craterRadius)); // the lowest point of the rim holds the crater's pool
            for (int i = 0; variedVolcanoes && i < 16; i++)
                rim = Math.min(rim, toY(placed.surfaceMetres(craterRadius * Math.cos(i * Math.PI / 8), craterRadius * Math.sin(i * Math.PI / 8), style)));
            // From format 42 the cone at block scale stands only as high as erosion left it in the simulation: the ideal
            // peak laid over a summit the rivers wore down stood as a tower, its crater on top, beside the valleys.
            float baseY = toY(placed.baseMetres()), topY = toY(placed.surfaceMetres(0));
            float kept = smoothCones && !legacy ? Math.clamp((groundY[cell(Math.round(v.u()), Math.round(v.v()))] - baseY) / Math.max(1, topY - baseY), 0, 1) : 1;
            rim = baseY + kept * (rim - baseY);
            // Lava domes: an arc volcano's sticky lava piles up over the vent instead of flowing away (Mount St Helens).
            // From format 85 every erupting blown volcano grows one in its horseshoe (Mount St Helens since 1980).
            float dome = volcanoKinds && !v.hotspot() && !collapsed && style != Volcano.TUYA && (hash01(key + 40) < DOME_SHARE || blownFlanks && v.blown() && v.active())
                    ? craterRadius * DOME_RADIUS * (0.8f + 0.4f * hash01(key + 41)) : 0;
            Cone cone = new Cone(placed, cx, cz, radius, craterRadius, craterDepth, height, legacy, caldera, cinders, collapsed, softCeiling(rim),
                    naturalCones ? Volcano.NATURAL_LOBE_MAX : variedVolcanoes ? Volcano.LOBE_MAX : 1, baseY, kept, dome, softCeiling(rim) - craterDepth * (1 - DOME_RISE * (0.8f + 0.6f * hash01(key + 42))), new float[]{Float.NaN}, maarField, style);
            // Listed over the whole footprint once lava flows and hot springs reach past the summit.
            int reach = (int) Math.ceil((landforms ? cone.radius * cone.lobes : cone.reach()) / BLOCKS_PER_CELL) + 1, cu = Math.round(v.u()), cv = Math.round(v.v());
            for (int dy = -reach; dy <= reach; dy++)
                for (int dx = -reach; dx <= reach; dx++)
                    conesByCell.add(cell(cu + dx, cv + dy), cone);
        }
    }

    /** The delta this warped position lies on, if any; the one it is deepest inside wins. */
    private DeltaSpot deltaAt(double x, double z, double u, double v) {
        DeltaSpot best = null;
        float bestBeyond = Float.MAX_VALUE;
        for (Delta d : deltasByCell.get(cell((int) Math.round(u), (int) Math.round(v)))) {
            double pu = wrapCells(u - d.u) * blocksPerCell, pv = (v - d.v) * blocksPerCell;
            double along = pu * d.dirU + pv * d.dirV, across = pu * d.dirV - pv * d.dirU, r = hyp(pu, pv);
            double wander = organic ? 0.35 * (noise(x, z, 64, 14) + 0.5 * noise(x, z, 32, 20)) : 0.12 * noise(x, z, 64, 14);
            double angle = Math.atan2(across, along) + wander; // distributaries wander
            if (Math.abs(angle) > DELTA_SPREAD + 0.3) continue;
            float spread = (float) (Math.abs(angle) / DELTA_SPREAD); // a rounded lobe: the front closes in at the sides
            float ragged = organic ? 0.3f * (noise(x, z, 64, 13) + 0.5f * noise(x, z, 32, 21)) : 0.2f * noise(x, z, 64, 13);
            float front = d.radius * (1 + ragged) * (float) Math.sqrt(Math.max(0, 1 - spread * spread));
            float beyond = (float) r - front;
            if (beyond >= bestBeyond) continue;
            // Lateral distance to the nearest distributary: they fan out evenly from the apex.
            double gap = 2 * DELTA_SPREAD * 0.8 / DISTRIBUTARIES, offset = angle + DELTA_SPREAD * 0.8;
            double nearest = Math.abs(offset - gap * (Math.floor(offset / gap) + 0.5));
            float half = Math.max(2, d.half * 0.6f);
            bestBeyond = beyond;
            best = new DeltaSpot(beyond < 0 && spread <= 1, nearest * r < half, half, beyond, (float) (nearest * r));
        }
        return best;
    }

    /** Shortest east-west offset in cells, across the seam if that is shorter. */
    private double wrapCells(double du) {
        return du - w * Math.floor(du / w + 0.5);
    }

    /** A sunken volcano's reef ring, in unzoomed blocks like the cones. */
    private record Atoll(double x, double z, float radius) {}

    private List<Atoll> atollsNear(double x, double z) {
        return atollsByCell.get(cell((int) Math.floor(originX + 0.5 + x / (double) BLOCKS_PER_CELL),
                (int) Math.floor(originY + 0.5 + z / (double) BLOCKS_PER_CELL)));
    }

    private List<Cone> conesNear(double x, double z) {
        return conesByCell.get(cell((int) Math.floor(originX + 0.5 + x / (double) BLOCKS_PER_CELL),
                (int) Math.floor(originY + 0.5 + z / (double) BLOCKS_PER_CELL)));
    }

    /** Height in blocks above sea level at the default mountain scale; fixes the size of things in the planet's cells. */
    static float defaultBlocks(float metres) {
        return metres / (metres >= 0 ? LAND_METRES_PER_BLOCK : SEA_METRES_PER_BLOCK);
    }

    /** The inverse of defaultBlocks. */
    static float defaultMetres(float blocks) {
        return blocks * (blocks >= 0 ? LAND_METRES_PER_BLOCK : SEA_METRES_PER_BLOCK);
    }

    /**
     * Format 97: how deep the gullies (barrancos) running down a cone's upper flanks cut here. Rain and meltwater on loose
     * ash and lava rubble cut them close side by side straight down the slope (Mayon, Taranaki): none on the summit,
     * deepest a quarter of the way down, fading out where the flanks spread. Each follows a ray from the summit,
     * wandering a little; deeper on taller cones. Cut into the flank as it stands and into the ideal cone alike, then
     * the higher of the two wins, so the gullies show wherever the summit is shaped per block.
     */
    private float coneGully(Cone c, double x, double z, double d) {
        for (Cone o : conesNear(x, z)) // nor across a maar's tuff ring, whose lake its notch would drain (seed 777, x -9133 z 3914)
            for (Maar m : o.maars) if (hyp(wrapBlocks(x - m.x), z - m.z) < (1 + MAAR_APRON) * m.r * (raggedMaars ? 1 + MAAR_RAGGED : 1) + 6) return 0;
        double t = d / c.radius, a = Math.atan2(z - c.z, wrapBlocks(x - c.x)) + 0.25 * fine(x, z, 64, 109);
        float n = noise(CONE_GULLY_RING * Math.cos(a), CONE_GULLY_RING * Math.sin(a), 8, 110), axis = Math.max(0, 1 - 4 * Math.abs(n)); // 1 on a gully's line
        float own = noise(CONE_GULLY_RING * Math.cos(a), CONE_GULLY_RING * Math.sin(a), 16, 112); // each gully its own depth and length; some barely start
        float deep = smoothstep((own + 0.5f) / 1.2f), end = 0.3f + 0.45f * deep;
        // Not within two crater radii: a gully notching the rim would drain the crater's pool through it.
        return CONE_GULLY * Math.min(1, c.height / 100) * deep * axis * axis * smoothstep((float) ((d - 2 * c.craterRadius) / (c.craterRadius + 8)))
                * (1 - smoothstep((float) (t - end * 0.5f) / end));
    }

    private float coneY(Cone c, double d) {
        return softCeiling(toY(c.v.surfaceMetres(d)));
    }

    /** The cone's surface at this column; from format 36 each volcano has its own shape, so the direction matters. */
    private float coneY(Cone c, double x, double z) {
        return softCeiling(c.baseY + c.kept * (toY(c.v.surfaceMetres(wrapBlocks(x - c.x), z - c.z, c.style)) - c.baseY));
    }

    /** Shortest east-west offset in blocks, across the seam if that is shorter. */
    private double wrapBlocks(double dx) {
        double m = (dx % span + span + span / 2.0) % span;
        return m - span / 2.0;
    }

    public float toY(float metres) {
        if (metres >= 0) return SEA_Y + metres / landMetresPerBlock;
        float shallow = shallowBlocks * SHALLOW_METRES_PER_BLOCK; // 0 on old planets: one scale all the way down
        if (deepTrenches && metres < -ABYSS_METRES) return SEA_Y - shallowBlocks - (ABYSS_METRES - shallow) / SEA_METRES_PER_BLOCK + (metres + ABYSS_METRES) / ABYSS_METRES_PER_BLOCK;
        return metres > -shallow ? SEA_Y + metres / SHALLOW_METRES_PER_BLOCK : SEA_Y - shallowBlocks + (metres + shallow) / SEA_METRES_PER_BLOCK;
    }

    public float toMetres(float y) {
        float b = y - SEA_Y;
        if (b >= 0) return b * landMetresPerBlock;
        float abyss = shallowBlocks + (ABYSS_METRES - shallowBlocks * SHALLOW_METRES_PER_BLOCK) / SEA_METRES_PER_BLOCK; // blocks down to 3 km
        if (deepTrenches && b < -abyss) return -ABYSS_METRES + (b + abyss) * ABYSS_METRES_PER_BLOCK;
        return b > -shallowBlocks ? b * SHALLOW_METRES_PER_BLOCK : -shallowBlocks * SHALLOW_METRES_PER_BLOCK + (b + shallowBlocks) * SEA_METRES_PER_BLOCK;
    }

    /**
     * The column at real block (x, z) after rockfall (format 29): the terrain's shapes are idealised curves and walls,
     * so every tile of the world is also simulated at block scale. Rock steeper than it can stand falls to the
     * ground below, round after round, until cliffs crumble into steep faces with scree aprons at their feet. Water,
     * lava, ice and the ground next to them stay put, so no lake or river leaks; rock falling into them is carried
     * away. Each round updates every block at once, so a block depends only on the land within RELAX_STEPS of it:
     * tiles computed with a margin that wide agree exactly where they meet. Older planets get column() unchanged.
     */
    public Column relaxedColumn(int x, int z) {
        if (!rockfall) return column(x, z);
        int tx = Math.floorDiv(x, RELAX_TILE), tz = Math.floorDiv(z, RELAX_TILE);
        return tile(tx, tz)[(x - tx * RELAX_TILE) + (z - tz * RELAX_TILE) * RELAX_TILE];
    }

    /** The w x h block of relaxed columns from real block (x0, z0), row by row: one tile lookup per tile, not per column. */
    public Column[] relaxedColumns(int x0, int z0, int w, int h) {
        Column[] out = new Column[w * h];
        for (int z = 0; z < h; z++)
            for (int x = 0; x < w; ) {
                int bx = x0 + x, bz = z0 + z, tx = Math.floorDiv(bx, RELAX_TILE), tz = Math.floorDiv(bz, RELAX_TILE);
                if (!rockfall) { out[x + z * w] = column(bx, bz); x++; continue; }
                Column[] tile = tile(tx, tz);
                int lx = bx - tx * RELAX_TILE, lz = bz - tz * RELAX_TILE, run = Math.min(w - x, RELAX_TILE - lx);
                System.arraycopy(tile, lx + lz * RELAX_TILE, out, x + z * w, run);
                x += run;
            }
        return out;
    }

    /**
     * Lists of things by cell (cones, atolls, horns, deltas, fans), with a bit per cell saying whether there are any:
     * most cells have none, and every column asked, boxing its cell number into a hash map lookup each time.
     */
    private static final class CellMap<T> {
        private final Map<Integer, List<T>> lists = new HashMap<>();
        private final java.util.BitSet any = new java.util.BitSet();

        void add(int cell, T thing) {
            lists.computeIfAbsent(cell, k -> new ArrayList<>()).add(thing);
            any.set(cell);
        }

        List<T> get(int cell) {
            return any.get(cell) ? lists.get(cell) : List.of();
        }
    }

    /** A relaxed tile, computed once: threads asking for one being computed wait for it instead of repeating it. */
    private Column[] tile(int tx, int tz) {
        return cached(relaxedTiles, tileOrder, RELAX_CACHE, tx, tz, () -> relaxTile(tx * RELAX_TILE, tz * RELAX_TILE));
    }

    private final java.util.concurrent.ConcurrentHashMap<Long, java.util.concurrent.CompletableFuture<Void>> comingTiles = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.ExecutorService TILE_STARTERS = java.util.concurrent.Executors.newFixedThreadPool(4, r -> { // they mostly wait on TILE_POOL
        Thread t = new Thread(r, "Tectonic terrain tile");
        t.setPriority(Thread.MIN_PRIORITY + 1);
        t.setDaemon(true);
        return t;
    });

    /**
     * Done once relaxedColumns(x0, z0, w, h) has its tiles, which it starts working out. A chunk's fill waits for this without
     * holding a thread: before, one missing tile soon had every fill thread waiting for it, and chunks whose tiles were
     * ready waited behind them (57 s of waiting in 27 s of generating).
     */
    public java.util.concurrent.CompletableFuture<Void> tilesReady(int x0, int z0, int w, int h) {
        var ready = java.util.concurrent.CompletableFuture.<Void>completedFuture(null);
        if (!rockfall) return ready;
        for (int tz = Math.floorDiv(z0, RELAX_TILE); tz <= Math.floorDiv(z0 + h - 1, RELAX_TILE); tz++)
            for (int tx = Math.floorDiv(x0, RELAX_TILE); tx <= Math.floorDiv(x0 + w - 1, RELAX_TILE); tx++) {
                int x = tx, z = tz;
                long key = (long) x << 32 | (z & 0xffffffffL);
                java.util.concurrent.CompletableFuture<?> tile = relaxedTiles.get(key);
                if (tile == null) tile = comingTiles.computeIfAbsent(key, k -> java.util.concurrent.CompletableFuture.runAsync(() -> {
                    try {
                        tile(x, z);
                    } finally {
                        comingTiles.remove(k);
                    }
                }, TILE_STARTERS));
                ready = ready.thenCombine(tile, (a, b) -> null);
            }
        return ready;
    }

    /**
     * The plain columns (before rockfall) of a BASE_BLOCK square, computed once. A rockfall tile works on itself and a
     * wide margin, which the tiles beside it also cover: before, each computed those columns again, 2.2 times the
     * tile's own. Columns depend only on their position, so sharing them changes nothing.
     */
    private Column[] baseBlock(int bx, int bz) {
        return cached(baseBlocks, baseOrder, BASE_CACHE, bx, bz, () -> {
            Column[] b = new Column[BASE_BLOCK * BASE_BLOCK];
            int r = (int) SCREE_REACH, size = BASE_BLOCK + 2 * r;
            SurfaceGrid previous = SURFACES.get();
            SURFACES.set(new SurfaceGrid(this, bx * BASE_BLOCK - r, bz * BASE_BLOCK - r, size, new float[4 * size * size], new boolean[size * size]));
            try {
                for (int z = 0; z < BASE_BLOCK; z++)
                    for (int x = 0; x < BASE_BLOCK; x++) b[x + z * BASE_BLOCK] = column(bx * BASE_BLOCK + x, bz * BASE_BLOCK + z);
            } finally {
                SURFACES.set(previous);
            }
            return b;
        });
    }

    /** Computed once per key: threads asking for one being computed wait for it instead of repeating it. */
    static <T> T cached(java.util.concurrent.ConcurrentHashMap<Long, java.util.concurrent.CompletableFuture<T>> map,
                                java.util.concurrent.ConcurrentLinkedQueue<Long> order, int limit, int kx, int kz,
                                java.util.function.Supplier<T> compute) {
        long key = (long) kx << 32 | (kz & 0xffffffffL);
        java.util.concurrent.CompletableFuture<T> f = map.get(key);
        if (f == null) {
            java.util.concurrent.CompletableFuture<T> mine = new java.util.concurrent.CompletableFuture<>();
            f = map.putIfAbsent(key, mine);
            if (f == null) {
                f = mine;
                order.add(key);
                while (order.size() > limit) { // ponytail: oldest-first eviction, not least-recently-used; fine while chunks arrive in rough order
                    Long old = order.poll();
                    if (old != null) map.remove(old);
                }
                try {
                    mine.complete(compute.get());
                } catch (RuntimeException e) {
                    map.remove(key);
                    mine.completeExceptionally(e);
                }
            }
        }
        return f.join();
    }

    /** Rockfall over the tile of real blocks starting at (x0, z0); returns its columns, row by row. */
    Column[] relaxTile(int x0, int z0) {
        int m = RELAX_STEPS + 1 + (simGullies ? GULLY_REACH + 4 : 0) + (spreadFlow ? 2 * GULLY_SMOOTH + GULLY_LOCAL : 0), n = RELAX_TILE + 2 * m; // gullies look GULLY_REACH upslope, plus smoothing, routing, widening and the cut
        Column[] cs = new Column[n * n];
        float[] hgt = new float[n * n], fallen = new float[n * n], strength = new float[n * n];
        // Blocks in parallel: the threads that need this tile are waiting on it, so it should finish fast.
        int bx0 = Math.floorDiv(x0 - m, BASE_BLOCK), bz0 = Math.floorDiv(z0 - m, BASE_BLOCK), nb = Math.floorDiv(x0 - m + n - 1, BASE_BLOCK) - bx0 + 1;
        Runnable blocks = () -> java.util.stream.IntStream.range(0, nb * nb).parallel().forEach(k -> {
            int bx = bx0 + k % nb, bz = bz0 + k / nb;
            Column[] b = baseBlock(bx, bz);
            int ox = bx * BASE_BLOCK - (x0 - m), oz = bz * BASE_BLOCK - (z0 - m); // block corner in tile coordinates
            int from = Math.max(0, -ox), to = Math.min(BASE_BLOCK, n - ox);
            for (int z = Math.max(0, -oz); z < Math.min(BASE_BLOCK, n - oz); z++)
                System.arraycopy(b, from + z * BASE_BLOCK, cs, ox + from + (oz + z) * n, to - from);
        });
        TILE_POOL.submit(blocks).join();
        boolean butteTile = buttes && plateauRockNear(x0 - m, z0 - m, n); // most tiles have none: the check per column cost a quarter of rockfall's time
        for (int i = 0; i < n * n; i++) {
            hgt[i] = cs[i].ground();
            // Some rock stands steeper than other: hard beds and jointed rock vary over a few dozen blocks.
            double ux = (x0 - m + i % n) / (double) zoom, uz = (z0 - m + i / n) / (double) zoom;
            strength[i] = 1 + RELAX_HARDNESS * (0.7f * fine(ux, uz, 32, 73) + 0.3f * fine(ux, uz, 8, 74));
        }
        for (int i = n + 1; butteTile && i < n * n - n - 1; i++) { // format 126: a butte's caprock holds its walls up; only where rock could fall at all
            float drop = 0;
            for (int k : new int[]{1, -1, n, -n}) drop = Math.max(drop, hgt[i] - hgt[i + k]);
            if (drop <= RELAX_TALUS * (1 - RELAX_HARDNESS)) continue;
            double ux = (x0 - m + i % n) / (double) zoom, uz = (z0 - m + i / n) / (double) zoom, u = warpU(ux, uz), v = warpV(ux, uz);
            strength[i] *= 1 + BUTTE_HARD * butteShare(ux, uz, u, v, cubic(groundY, u, v), new float[1]);
        }
        boolean[] fixed = new boolean[n * n]; // wet, icy or beside water: holds lakes and rivers in
        for (int i = 0; i < n * n; i++) {
            int x = i % n, z = i / n;
            if (x == 0 || z == 0 || x == n - 1 || z == n - 1) { fixed[i] = true; continue; }
            for (int dz = -1; dz <= 1 && !fixed[i]; dz++)
                for (int dx = -1; dx <= 1 && !fixed[i]; dx++) {
                    Column c = cs[i + dx + dz * n];
                    fixed[i] = c.water() != Column.NO_WATER || c.lava() != Column.NO_WATER || dx == 0 && dz == 0 && c.ice() != Column.NO_WATER;
                }
        }
        int[] off = {1, -1, n, -n, n + 1, n - 1, -n + 1, -n - 1};
        if (simGullies) hgt = gullies(hgt, fixed, cs, n, off);
        float[] limit = new float[8];
        for (int k = 0; k < 8; k++) limit[k] = RELAX_TALUS * (k < 4 ? 1 : 1.4142f);
        float[] spare = new float[n * n]; // two height buffers in turn, not a new one each round (~13 MB of garbage a tile)
        for (int step = 0; step < RELAX_STEPS; step++) {
            float[] next = spare;
            System.arraycopy(hgt, 0, next, 0, n * n);
            boolean moved = false;
            for (int i = n + 1; i < n * n - n - 1; i++) {
                if (fixed[i]) continue;
                for (int k = 0; k < 8; k++) {
                    int j = i + off[k];
                    float excess = hgt[i] - hgt[j] - limit[k] * strength[i];
                    if (excess <= 0) continue;
                    // Format 29 moved a fifth per neighbour: a pit took 160% of what it needed from 8 sides at once,
                    // overshot, and the swing grew into spires. From 30 eight sides together cannot fill past level.
                    float move = excess * (solidShores ? RELAX_RATE_STABLE : RELAX_RATE);
                    moved = true;
                    next[i] -= move;
                    if (!fixed[j]) { // into water the rubble is carried away
                        next[j] += move;
                        fallen[j] += move;
                    }
                }
            }
            spare = hgt;
            hgt = next;
            if (!moved) break; // settled: further rounds would change nothing, so tiles still agree exactly
        }
        // From format 56 glacier ice stands at most ICE_DRAPE over the rock blurred ~2 ICE_BLUR wide: over the rock itself
        // (format 55) a step in the rock under the ice, which rockfall never wears down there, came through as a wall of ice.
        float[] bed = null, floor = null;
        for (int i = 0; blurredIce && bed == null && i < n * n; i++)
            if (cs[i].ice() != Column.NO_WATER) {
                bed = new float[n * n];
                for (int k = 0; k < n * n; k++) bed[k] = cs[k].ground();
                floor = bareCrests ? boxMean(boxMean(boxMin(bed, n, ICE_FLOOR_REACH), n, ICE_BLUR), n, ICE_BLUR) : null; // format 124: the valley floor round, smoothed; reach 16 + 2 x 8 stays inside the tile margin
                bed = boxMean(boxMean(bed, n, ICE_BLUR), n, ICE_BLUR);
            }
        Column[] tile = new Column[RELAX_TILE * RELAX_TILE];
        for (int z = 0; z < RELAX_TILE; z++)
            for (int x = 0; x < RELAX_TILE; x++) {
                int i = x + m + (z + m) * n;
                Column c = cs[i];
                int ground = Math.round(hgt[i]), ice = bed == null || c.ice() == Column.NO_WATER ? c.ice() : Math.min(c.ice(), Math.round(bed[i] + ICE_DRAPE));
                if (floor != null && ice != Column.NO_WATER) { // format 124: glaciers fill their valleys ICE_FILL deep at most; the ridges above stand bare
                    ice = Math.min(ice, Math.round(floor[i] + ICE_FILL));
                    if (c.water() != Column.NO_WATER && ice < c.water() + 2) ice = Column.NO_WATER; // never ice sunk under a river or lake: it stays open water
                }
                Cover cover = bare(c.cover()) && fallen[i] > SCREE_FALLEN ? Cover.SCREE : c.cover();
                int spire = chimneys && c.water() == Column.NO_WATER && c.lava() == Column.NO_WATER && c.ice() == Column.NO_WATER ? chimney(cs, n, x0 - m, z0 - m, x0 + x, z0 + z) : 0;
                if (spire > 0) {
                    ground += spire >> 1;
                    cover = (spire & 1) != 0 ? Cover.CHIMNEY_CAP : Cover.CHIMNEY;
                }
                int water = c.water();
                int[] terrace = travertines && water == Column.NO_WATER && c.lava() == Column.NO_WATER ? travertine(x0 + x, z0 + z) : null;
                if (terrace != null) {
                    ground = terrace[0];
                    water = terrace[1];
                    ice = Column.NO_WATER;
                    cover = Cover.TRAVERTINE;
                }
                int[] spring = geyserBasins && terrace == null && water == Column.NO_WATER && c.lava() == Column.NO_WATER && ice == Column.NO_WATER ? geyserBasin(x0 + x, z0 + z, ground) : null;
                if (spring != null) {
                    ground = spring[0];
                    water = spring[1];
                    if (spring[2] >= 0) cover = COVERS[spring[2]];
                }
                tile[x + z * RELAX_TILE] = ground == c.ground() && cover == c.cover() && ice == c.ice() && water == c.water() ? c
                        : new Column(ground, water, c.lava(), ice > ground ? ice : Column.NO_WATER, c.biome(), c.fold(), c.volcanic(), c.rock(), cover);
            }
        return tile;
    }

    /** Ground gullies cut and rubble marks as scree: uncovered, and from format 90 ash and tuff too (they had neither). */
    private boolean bare(Cover c) {
        return c == Cover.NONE || chimneys && (c == Cover.ASH || c == Cover.IGNIMBRITE);
    }

    /** Format 90: metres the ignimbrite plain stands at here (the land round its caldera plus the sheet), or NaN off it. */
    private float plainLevel(double x, double z) {
        float level = Float.NaN;
        for (float[] s : sheets) {
            double e = hyp(wrapBlocks(x - (s[0] - originX) * BLOCKS_PER_CELL), z - (s[1] - originY) * BLOCKS_PER_CELL) / s[2];
            if (e < Hydrology.SUPER_APRON) level = Math.max(Float.isNaN(level) ? -Float.MAX_VALUE : level, s[3] + Hydrology.SUPER_RIM * (float) Math.min(1, 1 - (e - 1) / (Hydrology.SUPER_APRON - 1)));
        }
        return level;
    }

    /** Format 92: whether volcano v has a porphyry copper stock under it: extinct arc volcanoes, its magma chamber cooled in place. */
    private boolean porphyry(Volcano v) {
        return !v.hotspot() && !v.active() && !v.supervolcano() && hash01((Math.round(v.u() * 7919) ^ Math.round(v.v() * 104729)) + 90) < PORPHYRY_SHARE;
    }

    /** Format 92: whether volcano v has gold veins round it: its hot water is still rising (erupting arcs, young hotspots). */
    private boolean veins(Volcano v) {
        return v.hotspot() ? v.age() < SPRING_AGE : v.active();
    }

    /**
     * From format 92: the deposits at real block (x, z) of column c, or null (most columns). Porphyry stocks and veins
     * come from the volcanoes, kimberlite pipes from sites on old cratons, ore beds from fields of the column's rock
     * province, placer gold from the rivers below a deposit. Every site repeats around the planet like the others.
     */
    public Deposits.Lode lode(int x, int z, Column c) {
        if (!deposits) return null;
        double sx = x / (double) zoom, sz = z / (double) zoom;
        float stock = 1;
        int stockTop = 0;
        boolean vein = false;
        for (Cone k : conesNear(sx, sz)) {
            double d = hyp(wrapBlocks(sx - k.x), sz - k.z) * zoom; // real blocks
            int key = Math.round(k.v.u() * 7919) ^ Math.round(k.v.v() * 104729);
            float r = STOCK_RADIUS * (1 + hash01(key + 91));
            if (porphyry(k.v) && d < r * stock) { // its top under the volcano's base, the more so the more the cone still stands
                stock = (float) (d / r);
                stockTop = Math.round(k.baseY - STOCK_BURIAL * k.kept * hash01(key + 92));
            }
            vein |= veins(k.v) && d > k.craterRadius * zoom && d < VEIN_REACH * k.radius * zoom
                    && Math.abs(fine(sx, sz, 64, 96)) < VEIN_HALF && fine(sx, sz, 256, 97) > 0.1f; // steep sheets along cracks
        }
        int gx = Math.floorDiv(x, KIMBERLITE_GRID), gz = Math.floorDiv(z, KIMBERLITE_GRID), key = Math.floorMod(gx, span * zoom / KIMBERLITE_GRID) * 3301 + gz * 61991 + 37;
        float pipe = Float.MAX_VALUE, pipeRadius = PIPE_RADIUS * (1 + 0.8f * hash01(key + 3));
        if (hash01(key) < KIMBERLITE_SHARE) {
            double px = (gx + 0.1 + 0.8 * hash01(key + 1)) * KIMBERLITE_GRID, pz = (gz + 0.1 + 0.8 * hash01(key + 2)) * KIMBERLITE_GRID, d = hyp(wrapBlocks((x - px) / zoom) * zoom, z - pz);
            if (d < pipeRadius && Rock.of(data.rock[cell((int) Math.round(warpU(px / zoom, pz / zoom)), (int) Math.round(warpV(px / zoom, pz / zoom)))]) == Rock.CRATON) pipe = (float) d;
        }
        Deposits.Ore bed = switch (c.rock()) {
            case CRATON -> fine(sx, sz, 2048, 98) > IRON_FIELD ? Deposits.Ore.IRON : Deposits.Ore.NONE;
            case BASIN -> fine(sx, sz, 2048, 99) > COAL_FIELD ? Deposits.Ore.COAL
                    : createRocks && fine(sx, sz, 2048, 99) < -COAL_FIELD ? Deposits.Ore.ZINC : Deposits.Ore.NONE; // hot brines left zinc in limestone (the Mississippi valley)
            case ARC -> createRocks && fine(sx, sz, 2048, 170) > COPPER_FIELD ? Deposits.Ore.COPPER : Deposits.Ore.NONE; // sulphide beds from sea-floor vents (Kuroko, Cyprus)
            case OROGEN -> fine(sx, sz, 1024, 100) > LAPIS_FIELD ? Deposits.Ore.LAPIS : Deposits.Ore.NONE;
            default -> Deposits.Ore.NONE;
        };
        float gold = c.water() != Column.NO_WATER && c.water() >= SEA_Y && c.water() > c.ground() ? placer[cell((int) Math.round(warpU(sx, sz)), (int) Math.round(warpV(sx, sz)))] : 0;
        if (stock >= 1 && !vein && pipe == Float.MAX_VALUE && bed == Deposits.Ore.NONE && gold == 0) return null;
        return new Deposits.Lode(bed, stock, stockTop, pipe, pipeRadius, vein, gold);
    }

    /** Format 92: the kind of deposit at real block (x, z), or null. The body wins over the bed it cuts. */
    public Deposits.Kind depositAt(int x, int z) {
        Deposits.Lode l = lode(x, z, relaxedColumn(x, z));
        if (l == null) return null;
        if (l.stock() < 1) return Deposits.Kind.PORPHYRY;
        if (l.pipe() < l.pipeRadius()) return Deposits.Kind.KIMBERLITE;
        if (l.vein()) return Deposits.Kind.VEINS;
        if (l.placer() > 0) return Deposits.Kind.PLACER;
        return switch (l.bed()) { case IRON -> Deposits.Kind.IRON; case COAL -> Deposits.Kind.COAL; case LAPIS -> Deposits.Kind.LAPIS; default -> null; };
    }

    /**
     * Format 92: per cell, the Deposits.Kind ordinal it holds or -1, read from the same sites and fields as lode() at the
     * cell's middle (volcanoes, pipes and placers by their cell, as each is smaller than one). For the map and /tectonic.
     */
    public byte[] depositCells() {
        byte[] k = depositCells;
        if (k != null || !deposits) return k;
        byte[] cells = new byte[w * h];
        IntStream.range(0, h).parallel().forEach(cy -> {
            for (int cx = 0; cx < w; cx++) {
                int g = cx + cy * w;
                double sx = wrap(cx - originX) * BLOCKS_PER_CELL, sz = (cy - originY) * BLOCKS_PER_CELL;
                Rock r = Rock.of(data.rock[g]);
                Deposits.Kind kind = data.metres[g] < 0 ? null : placer[g] > 0 && data.flow[g] >= Hydrology.RIVER_AREA ? Deposits.Kind.PLACER
                        : r == Rock.CRATON && fine(sx, sz, 2048, 98) > IRON_FIELD ? Deposits.Kind.IRON
                        : r == Rock.BASIN && fine(sx, sz, 2048, 99) > COAL_FIELD ? Deposits.Kind.COAL
                        : r == Rock.OROGEN && fine(sx, sz, 1024, 100) > LAPIS_FIELD ? Deposits.Kind.LAPIS : null;
                cells[g] = (byte) (kind == null ? -1 : kind.ordinal());
            }
        });
        for (Volcano v : data.volcanoes)
            if (!v.gone() && (porphyry(v) || veins(v)) && data.metres[cell(Math.round(v.u()), Math.round(v.v()))] >= 0)
                cells[cell(Math.round(v.u()), Math.round(v.v()))] = (byte) (porphyry(v) ? Deposits.Kind.PORPHYRY : Deposits.Kind.VEINS).ordinal();
        int grid = KIMBERLITE_GRID / zoom; // unzoomed blocks
        for (int gz = Math.floorDiv(-originY * BLOCKS_PER_CELL, grid); gz * grid < (h - originY) * BLOCKS_PER_CELL; gz++)
            for (int gx = 0; gx < span / grid; gx++) {
                int key = gx * 3301 + gz * 61991 + 37;
                if (hash01(key) >= KIMBERLITE_SHARE) continue;
                double px = (gx + 0.1 + 0.8 * hash01(key + 1)) * grid, pz = (gz + 0.1 + 0.8 * hash01(key + 2)) * grid;
                int g = cell((int) Math.round(warpU(px, pz)), (int) Math.round(warpV(px, pz)));
                if (Rock.of(data.rock[g]) == Rock.CRATON) cells[g] = (byte) Deposits.Kind.KIMBERLITE.ordinal();
            }
        return depositCells = cells;
    }

    /** Format 92: the deposits map: each kind its colour over dim land, the sea dark. */
    public int[] depositColors() {
        byte[] k = depositCells();
        int[] rgb = new int[w * h];
        for (int g = 0; g < rgb.length; g++)
            rgb[g] = k != null && k[g] >= 0 ? Deposits.Kind.values()[k[g]].color : data.metres[g] < 0 ? MapLayers.SEA : NO_DEPOSIT_COLOR;
        return rgb;
    }

    private static final Cover[] COVERS = Cover.values();

    /** Format 170: a geyser basin (real blocks): middle, half length, the unit vector along it, its ground, its springs. */
    private record GeyserBasin(int x, int z, float r, float dx, float dz, int level, List<HotSpring> springs) {}
    /** A spring of it: middle, radius, water level, whether it is a geyser on a cone, its heat 0..1 (too hot for bacteria from 0.7), the way its runoff goes (radians) and its hash. */
    private record HotSpring(int x, int z, float r, int level, boolean geyser, float heat, float down, int key) {}
    private final java.util.concurrent.ConcurrentHashMap<Volcano, List<GeyserBasin>> geyserSites = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * From format 170: geyser basins (Yellowstone) at real block (x, z) with finished ground there, as {ground, water or
     * NO_WATER, cover or -1}, or null. The magma left under a collapsed supervolcano heats the groundwater that sinks along
     * the caldera's ring faults and round its resurgent dome, and it rises again where the floor is low and level. It drops
     * the silica it dissolved as a white flat of sinter; bacteria colour the cooling runoff yellow, orange and brown,
     * in a ring round a spring they can live by and in streaks down the slope from it. A spring's water stands level with a rim two blocks wide, so it never spills.
     */
    private int[] geyserBasin(int x, int z, int ground) {
        double ux = x / (double) zoom, uz = z / (double) zoom;
        for (Cone c : conesNear(ux, uz)) {
            if (!c.v.supervolcano() || hyp(wrapBlocks(ux - c.x), uz - c.z) > c.v.superBlocks()) continue;
            for (GeyserBasin b : geyserSites.computeIfAbsent(c.v, k -> geyserBasins(c))) {
                float in = inBasin(b, x, z);
                if (in < -0.5f || Math.abs(ground - b.level) > 12) continue;
                int g = ground, cover = -1;
                for (HotSpring s : b.springs) {
                    double ox = wrapBlocks((x - s.x) / (double) zoom) * zoom, oz = z - s.z, d = hyp(ox, oz);
                    if (d > 4 * s.r + 14) continue;
                    double a = Math.atan2(oz, ox), past = d - springEdge(s, a);
                    if (s.geyser) { // a cone of sinter its eruptions splashed up round the vent
                        int top = s.level + 2 + (s.key & 1);
                        if (d < 0.5) return new int[]{top - GEYSER_WATER, top, Cover.GEYSER.ordinal()};
                        if (d < 5) { g = Math.max(g, top - (int) Math.max(0, (d - 0.5) * 0.8)); cover = Cover.GEYSERITE.ordinal(); }
                        if (d < 1.5) return new int[]{top, Column.NO_WATER, Cover.SULFUR.ordinal()};
                        continue;
                    }
                    if (past < 0) {
                        int deep = 1 + (int) Math.min(s.r > 7 ? 9 : GEYSER_WATER - 1, Math.max(0, -past - 1) * 0.9);
                        return new int[]{s.level - deep, s.level, (d < 1 && (s.r > 7 || s.heat >= 0.7f) ? Cover.VENT : deep == 1 && s.heat < 0.7f ? Cover.MAT_YELLOW : Cover.GEYSERITE).ordinal()};
                    }
                    int slack = (int) Math.max(0, (past - 2) / 2); // the flat meets its rim in low steps, not walls
                    if (past < 10) g = Math.clamp(g, s.level - slack, s.level + slack);
                    if (s.heat < 0.7f) {
                        double fall = Math.max(0, 0.35 + 0.65 * Math.cos(a - s.down)), ray = Math.max(0, Math.cos(7 * a + s.key % 7) + Math.cos(11 * a + s.key % 11) + 0.7 * Math.cos(17 * a + s.key % 13)) / 2.7;
                        double run = s.r > 7 ? 0.5 + 3.5 * ray * ray * (0.35 + fall) : 5 * Math.pow(fall, 8) + 0.4 * ray; // a great spring overflows all round, a small one by one channel
                        double t = past / ((1 + 0.25 * s.r) * (0.8 + run)) + 0.25 * (hash01(x * 7331 + z * 9151) - 0.5) + 0.2 * fine(x / (double) zoom, z / (double) zoom, 4, 173);
                        if (t < 1) cover = (t < 0.3 ? Cover.MAT_YELLOW : t < 0.68 ? Cover.MAT_ORANGE : Cover.MAT_BROWN).ordinal();
                    }
                    if (s.heat >= 0.7f && past < 1 + 2 * hash01(x * 7331 + z * 9151)) cover = Cover.SULFUR.ordinal(); // steam leaves a crust of sulfur round the boiling ones
                    if (past < 2) return new int[]{g, Column.NO_WATER, cover < 0 ? Cover.GEYSERITE.ordinal() : cover};
                }
                if (cover < 0 && in > 0 && Math.abs(g - b.level) <= 3 && in + 0.25f * hash01(x * 5167 + z * 8803) > 0.15f) cover = Cover.GEYSERITE.ordinal();
                if (cover >= 0 || g != ground) return new int[]{g, Column.NO_WATER, cover};
            }
        }
        return null;
    }

    /** How far inside a basin's sinter flat (x, z) lies: 1 at its middle, 0 at its ragged edge. */
    private float inBasin(GeyserBasin b, int x, int z) {
        double sx = x / (double) zoom, sz = z / (double) zoom, ox = wrapBlocks((x - b.x) / (double) zoom) * zoom, oz = z - b.z;
        return (float) (1 - hyp(ox * b.dx + oz * b.dz, 1.6 * (oz * b.dx - ox * b.dz)) / b.r + 0.3 * fine(sx, sz, 32, 171) + 0.2 * fine(sx, sz, 8, 172));
    }

    /** A spring's edge in direction a: drawn out and lobed, as the ground gave way round it. */
    private static double springEdge(HotSpring s, double a) {
        return s.r * (1 + 0.14 * Math.cos(2 * a + s.key % 17) + 0.08 * Math.cos(3 * a + s.key % 19) + 0.03 * Math.cos(5 * a + s.key % 23));
    }

    /** Format 170: a supervolcano's basins: the lowest, most level dry spots over its ring faults and its dome's edge, apart from each other. */
    private List<GeyserBasin> geyserBasins(Cone c) {
        float r = c.v.superBlocks() * zoom;
        record Spot(int x, int z, double cost, int level, float dx, float dz) {}
        List<Spot> spots = new ArrayList<>();
        int step = GEYSER_STEP * zoom, cx = (int) Math.round(c.x * zoom), cz = (int) Math.round(c.z * zoom);
        for (int oz = -(int) (r / step); oz <= r / step; oz++)
            for (int ox = -(int) (r / step); ox <= r / step; ox++) {
                double d = hyp(ox, oz) * step / r;
                if (d < 0.3 || d > 0.85) continue;
                int x = cx + ox * step, z = cz + oz * step, lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE, sum = 0, n = 0;
                float gx = 0, gz = 0;
                boolean dry = true;
                for (int k = 0; k < 17 && dry; k++) {
                    double a = k * Math.PI / 4, q = k == 16 ? 0 : k < 8 ? 0.4 * GEYSER_FIELD : 0.8 * GEYSER_FIELD;
                    Column s = column(x + (int) (q * Math.cos(a)), z + (int) (q * Math.sin(a)));
                    dry = s.water() == Column.NO_WATER && s.ice() == Column.NO_WATER && s.lava() == Column.NO_WATER && s.ground() > SEA_Y + 3;
                    lo = Math.min(lo, s.ground()); hi = Math.max(hi, s.ground()); sum += s.ground(); n++;
                    if (q > 0) { gx += s.ground() * (float) Math.cos(a); gz += s.ground() * (float) Math.sin(a); }
                }
                if (!dry) continue;
                float g = Math.max((float) Math.hypot(gx, gz), 1e-3f); // the basin lies along the slope's foot, across the way down
                spots.add(new Spot(x, z, 2 * (hi - lo) + sum / (double) n, sum / n, -gz / g, gx / g));
            }
        spots.sort(java.util.Comparator.comparingDouble(Spot::cost).thenComparingInt(Spot::x).thenComparingInt(Spot::z));
        List<GeyserBasin> basins = new ArrayList<>();
        for (Spot s : spots) {
            if (basins.size() == GEYSER_FIELDS) break;
            if (basins.stream().anyMatch(b -> Math.hypot(b.x - s.x, b.z - s.z) < 3 * GEYSER_FIELD)) continue;
            GeyserBasin b = new GeyserBasin(s.x, s.z, GEYSER_FIELD, s.dx, s.dz, s.level, new ArrayList<>());
            int key = Math.round(c.v.u() * 7919) ^ Math.round(c.v.v() * 104729) + 7 * basins.size();
            for (int i = 0; i < GEYSER_TRIES; i++) {
                boolean big = b.springs.isEmpty(); // one great spring near the middle first
                int h = key * 31 + i * 6007;
                double a = 2 * Math.PI * hash01(h), q = (big ? 0.25 : 1) * GEYSER_FIELD * Math.sqrt(hash01(h + 1));
                float size = big ? 9 + 4 * hash01(key) : 1.5f + 3.5f * hash01(h + 2) * hash01(h + 3);
                boolean geyser = !big && hash01(h + 4) < GEYSER_CONES;
                HotSpring t = hotSpring(b, (int) (s.x + q * Math.cos(a)), (int) (s.z + q * Math.sin(a)), geyser ? 1.5f : size, geyser, big ? 0.3f : hash01(h + 5), (h * 0x9E3779B9 >>> 8));
                if (t != null) b.springs.add(t);
            }
            if (b.springs.size() >= 4) basins.add(b);
        }
        return basins;
    }

    /** One spring of a basin, or null where the ground isn't level and dry or another spring is too near. */
    private HotSpring hotSpring(GeyserBasin b, int x, int z, float size, boolean geyser, float heat, int key) {
        if (inBasin(b, x, z) < 0.12f) return null;
        for (HotSpring o : b.springs) if (Math.hypot(o.x - x, o.z - z) < 1.3 * (o.r + size) + 7) return null;
        int n = size > 7 ? 24 : 8, sum = 0, count = 0, lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        double gx = 0, gz = 0;
        float far = 0;
        for (int ring = 0; ring < 4; ring++) // the last only for a riverbank or a drop beside it
            for (int k = 0; k < n; k++) {
                double a = k * 2 * Math.PI / n, d = ring == 3 ? size + 9 : ring * 0.62 * (size + 3);
                Column s = column(x + (int) Math.round(d * Math.cos(a)), z + (int) Math.round(d * Math.sin(a)));
                if (s.water() != Column.NO_WATER || s.ice() != Column.NO_WATER || s.lava() != Column.NO_WATER) return null;
                if (ring == 3) { far = Math.max(far, Math.abs(s.ground() * count - sum) / (float) count); continue; }
                lo = Math.min(lo, s.ground()); hi = Math.max(hi, s.ground()); sum += s.ground(); count++;
                gx -= s.ground() * Math.cos(a) * ring; gz -= s.ground() * Math.sin(a) * ring;
            }
        float down = Math.abs(gx) + Math.abs(gz) < 1e-3 ? key % 628 / 100f : (float) Math.atan2(gz, gx);
        return far > 6 || hi - lo > (size > 7 ? 5 : 3) ? null : new HotSpring(x, z, size, Math.round(sum / (float) count), geyser, heat, down, key);
    }

    /** Format 91: a spring's terraces: its source (real blocks), the unit vector down the slope, length, each pool's water level. */
    private record Travertine(int x, int z, float dx, float dz, float len, int[] levels) {}
    private static final Travertine NO_TRAVERTINE = new Travertine(0, 0, 0, 0, 0, null);

    /**
     * From format 91: travertine terraces at real block (x, z), as {ground, water (or NO_WATER)}, or null. Where a
     * graben's fault brings hot water up through limestone, the water loses its CO2 as it runs down the scarp and drops
     * calcite in rims that dam it into a stair of shallow pools (Pamukkale, on the Denizli graben's fault). Each pool's
     * level is its land's mean, and the site has none where the land stands off that by more than TRAV_TOL, or holds
     * water, lava or ice. A column beside a lower pool, or past the terraces' edge, is a rim as high as the highest
     * pool beside it, so water only ever meets rims at least its height, or falls into a lower pool. Laid after
     * rockfall from whole sites decided on the plain columns, so tiles agree where they meet.
     */
    private int[] travertine(int x, int z) {
        int gx = Math.floorDiv(x, TRAV_GRID), gz = Math.floorDiv(z, TRAV_GRID), cells = span * zoom / TRAV_GRID;
        for (int dz = -1; dz <= 1; dz++)
            for (int dx = -1; dx <= 1; dx++) {
                int key = Math.floorMod(gx + dx, cells) * 5953 + (gz + dz) * 81799 + 31; // repeats around the planet
                if (hash01(key) > TRAV_CHANCE) continue;
                int sx = (gx + dx) * TRAV_GRID, sz = (gz + dz) * TRAV_GRID; // the square's corner
                if (hyp(wrapBlocks((x - sx - TRAV_GRID / 2) / (double) zoom) * zoom, z - sz - TRAV_GRID / 2) > TRAV_GRID / 2 + 2 * TRAV_LENGTH) continue;
                Travertine t = springSites.computeIfAbsent(key, k -> travertineSite(k, sx, sz));
                int k = t.levels == null ? -1 : terrace(t, x, z);
                if (k < 0) continue;
                int high = t.levels[k];
                boolean rim = false;
                for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int n = terrace(t, x + o[0], z + o[1]);
                    rim |= n < 0 || n > k;
                    if (n >= 0) high = Math.max(high, t.levels[n]);
                }
                return rim ? new int[]{high, Column.NO_WATER} : new int[]{t.levels[k] - 1, t.levels[k]};
            }
        return null;
    }

    /** Format 91: which of t's pools real block (x, z) lies in, or -1 off the terraces. Rims curve with the noise. */
    private int terrace(Travertine t, int x, int z) {
        double ox = wrapBlocks((x - t.x) / (double) zoom) * zoom, oz = z - t.z, a = ox * t.dx + oz * t.dz, c = Math.abs(oz * t.dx - ox * t.dz);
        double sx = x / (double) zoom, sz = z / (double) zoom;
        if (a < 0 || a >= t.len || c >= TRAV_HALF + TRAV_SPREAD * a + 2 * fine(sx, sz, 16, 95)) return -1;
        return Math.clamp((int) Math.floor((a + 1.5 * fine(sx, sz, 8, 94)) / TRAV_POOL), 0, t.levels.length - 1);
    }

    /**
     * Format 91: the terraces of the site square with real corner (cx, cz), or NO_TRAVERTINE: the spring rises at the
     * first point of a TRAV_STEP lattice over the square's middle half (in an order of its own) on a fault scarp.
     */
    private Travertine travertineSite(int key, int cx, int cz) {
        if (!grabens) return NO_TRAVERTINE;
        int px = 0, pz = 0, n = TRAV_GRID / 2 / TRAV_STEP, start = (int) (n * n * hash01(key + 1));
        float sx = 0, sz = 0, g = 0;
        for (int i = 0; i < n * n && g == 0; i++) {
            px = cx + TRAV_GRID / 4 + (start + i) % (n * n) % n * TRAV_STEP;
            pz = cz + TRAV_GRID / 4 + (start + i) % (n * n) / n * TRAV_STEP;
            double x = px / (double) zoom, z = pz / (double) zoom, u = warpU(x, z), v = warpV(x, z);
            float stretch = cubic(data.backArc, u, v);
            if (stretch < TRAV_STRETCH) continue;
            float[] b = faultBlock(x, z, u, v, stretch);
            if (b[0] < HORST / 2 || b[1] < 0.15f || b[1] > 0.85f) continue; // on a fault scarp, where the hot water comes up
            sx = column(px + 6, pz).ground() - column(px - 6, pz).ground();
            sz = column(px, pz + 6).ground() - column(px, pz - 6).ground();
            if (Math.hypot(sx, sz) >= 2) g = (float) Math.hypot(sx, sz);
        }
        if (g == 0) return NO_TRAVERTINE;
        float len = TRAV_LENGTH * (0.7f + 0.6f * hash01(key + 3));
        Travertine t = new Travertine(px, pz, -sx / g, -sz / g, len, new int[(int) (len / TRAV_POOL) + 2]);
        int pools = t.levels.length;
        float[] sum = new float[pools];
        int[] count = new int[pools];
        List<int[]> seen = new ArrayList<>();
        for (float a = -4; a < len + 4; a += 2)
            for (float c = -TRAV_HALF - TRAV_SPREAD * len - 5; c <= TRAV_HALF + TRAV_SPREAD * len + 5; c += 2) {
                if (Math.abs(c) > TRAV_HALF + TRAV_SPREAD * Math.max(a, 0) + 5) continue;
                int qx = Math.round(px + a * t.dx - c * t.dz), qz = Math.round(pz + a * t.dz + c * t.dx);
                Column s = column(qx, qz);
                if (s.water() != Column.NO_WATER || s.lava() != Column.NO_WATER || s.ice() != Column.NO_WATER || s.volcanic()) return NO_TRAVERTINE;
                int k = terrace(t, qx, qz);
                if (k < 0) continue;
                sum[k] += s.ground();
                count[k]++;
                seen.add(new int[]{k, s.ground()});
            }
        if (count[0] == 0) return NO_TRAVERTINE;
        for (int k = 0; k < pools; k++) {
            int level = count[k] > 0 ? Math.round(sum[k] / count[k]) : t.levels[k - 1];
            t.levels[k] = k > 0 ? Math.min(level, t.levels[k - 1]) : level; // never up the slope
        }
        if (t.levels[pools - 1] <= SEA_Y + 2) return NO_TRAVERTINE;
        for (int[] s : seen) if (Math.abs(s[1] - t.levels[s[0]]) > TRAV_TOL) return NO_TRAVERTINE;
        return t;
    }

    /**
     * From format 90: a fairy chimney at real block (x, z), as (blocks it rises << 1) | 1 on its cap, or 0. Rain cut the
     * soft tuff of an ignimbrite down its valley sides and left columns standing where a harder bed capped them
     * (Cappadocia). Laid after rockfall, which would crumble anything this thin, and only on dry ground, so it opens
     * nothing. Each CHIMNEY_GRID site decides at its middle from the plain columns (cs, which every tile computes alike),
     * so a chimney is whole or absent and tiles agree where they meet. (wx, wz): real block of cs[0].
     */
    private int chimney(Column[] cs, int n, int wx, int wz, int x, int z) {
        int gx = Math.floorDiv(x, CHIMNEY_GRID), gz = Math.floorDiv(z, CHIMNEY_GRID), cells = span * zoom / CHIMNEY_GRID, best = 0;
        for (int dz = -1; dz <= 1; dz++)
            for (int dx = -1; dx <= 1; dx++) {
                int key = Math.floorMod(gx + dx, cells) * 4513 + (gz + dz) * 70139 + 29; // repeats around the planet
                if (hash01(key) > CHIMNEY_SHARE) continue;
                int px = (gx + dx) * CHIMNEY_GRID + 2 + (int) (4 * hash01(key + 1)), pz = (gz + dz) * CHIMNEY_GRID + 2 + (int) (4 * hash01(key + 2));
                float r = CHIMNEY_RADIUS * (1 + hash01(key + 3)), d = (float) Math.hypot(x - px, z - pz);
                int i = px - wx + (pz - wz) * n;
                if (d >= r || px - wx < 1 || pz - wz < 1 || px - wx >= n - 1 || pz - wz >= n - 1 || cs[i].cover() != Cover.IGNIMBRITE) continue;
                float slope = 0.5f * Math.max(Math.abs(cs[i + 1].ground() - cs[i - 1].ground()), Math.abs(cs[i + n].ground() - cs[i - n].ground()));
                float below = plainLevel(px / (double) zoom, pz / (double) zoom) - toMetres(cs[i].ground());
                // Only in valleys cut into the plain: the ridges it buried thinly have no thick tuff to carve.
                if (slope < CHIMNEY_SLOPE || !(below > CHIMNEY_BELOW && below < CHIMNEY_DEEP)) continue;
                float q = d / r;
                int up = Math.round(CHIMNEY_HEIGHT * (1 + hash01(key + 4)) * (1 - q * q * q * q)); // a column, rounded off at the top
                best = Math.max(best, up << 1 | (q < 0.5f ? 1 : 0));
            }
        return best;
    }

    /**
     * From format 33: rain runs down the block terrain and cuts gullies where it gathers, instead of a pattern laid
     * over the slopes. Each block drains to its steepest lower neighbour; the water gathered from upslope and the
     * slope decide how deep it cuts (stream power), so gullies start faint below the crests, deepen downhill and join
     * like the branches of a tree. Rockfall afterwards widens each cut into a V. Only the blocks within GULLY_REACH
     * steps upslope count, so a block depends on nearby land alone and tiles still agree where they meet. Blocks
     * beside water, ice or lava, and covered ground (banks, salt, sinter, ponds), are not cut, so nothing can leak.
     */
    private float[] gullies(float[] hgt, boolean[] fixed, Column[] cs, int n, int[] off) {
        float[] smooth = hgt.clone(), dist = {1, 1, 1, 1, 1.4142f, 1.4142f, 1.4142f, 1.4142f};
        // Integer block steps give water no direction; a light blur does. From format 41 two box means 5 blocks wide:
        // the light blur left a gentle slope's staircase (a step every few blocks) in the surface, and the water
        // gathered in time with the steps.
        if (spreadFlow) smooth = boxMean(boxMean(hgt, n, GULLY_SMOOTH), n, GULLY_SMOOTH);
        for (int pass = 0; !spreadFlow && pass < 1; pass++) {
            float[] src = smooth.clone();
            for (int i = n + 1; i < n * n - n - 1; i++) {
                float sum = src[i] * 4;
                for (int k = 0; k < 8; k++) sum += src[i + off[k]] * (k < 4 ? 1 : 0.5f) / 1.5f;
                smooth[i] = sum / (4 + 4 / 1.5f + 2 / 1.5f);
            }
        }
        int[] receiver = new int[n * n];
        float[] slope = new float[n * n];
        java.util.Arrays.fill(receiver, -1);
        for (int i = n + 1; i < n * n - n - 1; i++) {
            if (i % n == 0 || i % n == n - 1) continue;
            for (int k = 0; k < 8; k++) {
                float drop = (smooth[i] - smooth[i + off[k]]) / dist[k];
                if (drop > slope[i]) { slope[i] = drop; receiver[i] = i + off[k]; }
            }
        }
        // From format 41 water spreads to every lower neighbour by how steeply each lies below (Quinn et al. 1991):
        // sent all one way, it splits an even slope into parallel lines a few blocks apart that each cut a groove, a
        // comb of steps across the hillside. Spread, it stays a sheet on even ground and gathers only in hollows.
        float[] share = spreadFlow ? new float[n * n * 8] : null;
        for (int i = n + 1; spreadFlow && i < n * n - n - 1; i++) {
            float sum = 0;
            for (int k = 0; k < 8; k++) {
                float drop = (smooth[i] - smooth[i + off[k]]) / dist[k];
                if (drop > 0) sum += share[i * 8 + k] = (float) Math.pow(drop, GULLY_SPREAD);
            }
            for (int k = 0; k < 8 && sum > 0; k++) share[i * 8 + k] /= sum;
        }
        float[] area = new float[n * n], next = new float[n * n];
        java.util.Arrays.fill(area, 1);
        // Where each block's water goes, listed once (block by block, neighbour by neighbour, the order the sums need):
        // the rounds below then skip the dry directions instead of testing all eight every round.
        int[] first = new int[n * n + 1], to = null;
        float[] part = null;
        if (spreadFlow) {
            int edges = 0;
            for (int i = 0; i < n * n * 8; i++) if (share[i] > 0) edges++;
            to = new int[edges];
            part = new float[edges];
            for (int i = 0, e = 0; i < n * n; i++) {
                first[i] = e;
                for (int k = 0; k < 8; k++) if (share[i * 8 + k] > 0) { to[e] = i + off[k]; part[e++] = share[i * 8 + k]; }
                first[i + 1] = e;
            }
        }
        for (int round = 0; round < GULLY_REACH; round++) { // each round water from one block further upslope arrives
            java.util.Arrays.fill(next, 1);
            for (int i = 0; i < n * n; i++)
                if (spreadFlow) { for (int e = first[i]; e < first[i + 1]; e++) next[to[e]] += area[i] * part[e]; }
                else if (receiver[i] >= 0) next[receiver[i]] += area[i];
            float[] done = area; // two buffers in turn, not a new one each round
            area = next;
            next = done;
        }
        float[] cut = new float[n * n], out = hgt.clone();
        for (int i = 0; i < n * n; i++)
            if (receiver[i] >= 0 && !fixed[i] && bare(cs[i].cover()))
                cut[i] = Math.min(GULLY_DEPTH, variedShores // from 37 weak runoff cuts nothing (no pits a block deep), and waves keep beaches smooth
                        ? Math.max(0, GULLY_POWER * (float) Math.sqrt(area[i]) * slope[i] - GULLY_THRESHOLD) * smoothstep((hgt[i] - SEA_Y - 2) / 4)
                        : GULLY_POWER * (float) Math.sqrt(area[i]) * slope[i]);
        if (spreadFlow) { // a gully is lower than the ground beside it: only water gathering more than its surroundings cuts one
            float[] mean = boxMean(cut, n, GULLY_LOCAL);
            for (int i = 0; i < n * n; i++) cut[i] = Math.min(GULLY_DEPTH, GULLY_RELIEF * Math.max(0, cut[i] - mean[i]));
        }
        float[] wide = cut.clone(); // water cuts a line; its banks slump in, so the groove is a few blocks wide
        for (int i = n + 1; i < n * n - n - 1; i++) {
            if (fixed[i] || !bare(cs[i].cover())) continue;
            float sum = cut[i] * 2;
            for (int k = 0; k < 8; k++) sum += cut[i + off[k]] * (k < 4 ? 0.5f : 0.25f);
            wide[i] = Math.max(sum / 5, 0.6f * cut[i]);
        }
        cut = wide;
        for (int i = 0; i < n * n; i++) // never below the floor it drains to, so a gully runs out instead of ending in a pit
            if (cut[i] > 0) out[i] = Math.max(hgt[i] - cut[i], receiver[i] < 0 ? hgt[i] : hgt[receiver[i]] - cut[receiver[i]]);
        return out;
    }

    /**
     * From format 37: how wide the beach is, as a factor on the plain one. Waves sweep sand along the coast into bays,
     * where it piles into broad beaches, and off the headlands, which keep only a narrow strip of shingle; river
     * mouths add the sand their rivers carry down. 1 on planets before.
     */
    private float beachWidth(double x, double z, double u, double v) {
        if (!variedShores) return 1;
        float sheltered = smoothstep((cubic(bay, u, v) - 0.3f) / 0.4f), sand = Math.min(1, 4 * cubic(silt, u, v));
        return (0.4f + 2.6f * sheltered + 2 * sand) * (0.6f + 0.4f * (1 + fine(x, z, 256, 81)));
    }

    private record Beach(Biome biome, Cover cover) {}

    /** What a dry column near the sea looks like. */
    private Beach beach(double x, double z, double u, double v, int ground, float shore, Biome biome, Cover cover) {
        if (shoreKinds && cover == Cover.NONE) {
            float line = coastline(x, z, u, v, shore), patch = fine(x, z, 16, 167), off = 5 * Math.max(0, Math.abs(line) - 0.05f); // away from the water's edge, and off sandbars, they thin out
            if (ground <= SEA_Y + 7 && rockShare(x, z, u, v) + 0.3f * patch - off > 0.5f) return new Beach(Biome.STONY_SHORE, Cover.ROCK);
            float dune = dunes(x, z, u, v);
            if (dune > 0.3f && line > 0 && line < DUNE_END && ground > SEA_Y && ground <= SEA_Y + 2 + DUNE_SLOPE * line) // bare sand toward the sea, grass taking hold behind the first ridge
                return patch + 0.4f * fine(x, z, 8, 168) > 0.9f - line * 6 ? new Beach(biome, cover) : new Beach(temperature(u, v, ground) < 0 ? Biome.SNOWY_BEACH : Biome.BEACH, Cover.DUNE);
            if (ground <= SEA_Y + 2 && turf(x, z, u, v) + 0.3f * patch - (line < 0 ? off : 0) > 0.5f) return new Beach(ground < SEA_Y ? biome(x, z, u, v, SEA_Y, 0) : biome, Cover.TURF); // level with the water: still the land's plants
        }
        if (shoreKinds && ground == SEA_Y + 2 && fine(x, z, 16, 174) + 0.5f * fine(x, z, 8, 175) > 0) return new Beach(biome, cover); // grass creeps down onto the sand in tongues
        if (ground > SEA_Y + 2 || shore <= -0.05f || shore >= SHORE_BAND) return new Beach(biome, cover);
        biome = landforms && cubic(cliffy, u, v) > 0.4f ? Biome.STONY_SHORE : temperature(u, v, ground) < 0 ? Biome.SNOWY_BEACH : Biome.BEACH;
        if (variedShores && biome == Biome.BEACH && cover == Cover.NONE && beachWidth(x, z, u, v) < 0.7f) cover = Cover.GRAVEL; // shingle on exposed headlands
        return new Beach(biome, cover);
    }

    /** Format 167: how hard the land's rock is at each coast cell, spread a cell out to sea so both sides of a shore agree. */
    private float[] rockyCoasts() {
        float[] f = new float[w * h];
        for (int g = 0; g < w * h; g++) {
            if (data.metres[g] >= 0) f[g] = hardness(g);
            else for (int dy = -1; dy <= 1; dy++)
                for (int dx = -1; dx <= 1; dx++) {
                    int n = cell(g % w + dx, g / w + dy);
                    if (data.metres[n] >= 0) f[g] = Math.max(f[g], hardness(n));
                }
        }
        blur3x3(f);
        return f;
    }

    /** Format 167: how a coast wanders, about -1 (a cove the waves cut into weak rock) to 1 (a point of strong rock left standing). */
    private float points(double x, double z) {
        double bend = 14 * noise(x, z, 32, 173); // or each cove is as round as the noise's own lobes
        x += bend;
        z -= bend;
        return 0.6f * noise(x, z, 128, 160) + 0.55f * noise(x, z, 64, 161) + 0.35f * noise(x, z, 32, 162);
    }

    /** Format 167: the sand a stretch of coast gets from rivers and the drift along it, about -1 to 1.5; it changes every few hundred blocks. */
    private float sandSupply(double x, double z, double u, double v) {
        return noise(x, z, 512, 163) + 0.5f * noise(x, z, 256, 164) + 2 * cubic(silt, u, v);
    }

    /** Format 167: 0-1, how hard the coast's rock is: its province's, and here and there a harder bed breaks out on a soft coast. */
    private float hardShore(double x, double z, double u, double v) {
        return Math.max(smoothstep((cubic(rocky, u, v) - 0.3f) / 0.4f), 0.9f * smoothstep((noise(x, z, 256, 172) + 0.1f) / 0.25f));
    }

    /** Format 167: the smooth coastline cut into points and coves, deep in hard rock, faint in sand and clay. */
    private float coastline(double x, double z, double u, double v, float shore) {
        float near = 1 - smoothstep((Math.abs(shore) - 0.15f) / 0.25f);
        return near <= 0 ? shore : shore + near * points(x, z) * (WANDER_SOFT + (WANDER_HARD - WANDER_SOFT) * hardShore(x, z, u, v));
    }

    /** Format 167: 0-1, how much of the shore here is bare rock: the points of hard coasts, less where sand buries them. */
    private float rockShare(double x, double z, double u, double v) {
        float hard = hardShore(x, z, u, v);
        return hard <= 0 ? 0 : hard * smoothstep((points(x, z) + 0.05f - 0.35f * sandSupply(x, z, u, v)) / 0.3f);
    }

    /** Format 167: 0-1, how far the wind has piled this beach into dunes: where much sand comes ashore. */
    private float dunes(double x, double z, double u, double v) {
        return smoothstep(sandSupply(x, z, u, v) / 0.3f) * (1 - rockShare(x, z, u, v));
    }

    /** Format 167: 0-1, how far grass grows down to the water: soft shores no sand comes to. */
    private float turf(double x, double z, double u, double v) {
        return smoothstep((-sandSupply(x, z, u, v) - 0.1f) / 0.3f) * (1 - rockShare(x, z, u, v));
    }

    /** Format 167: blocks the shore's own forms add: knobs and boulders on rock, dune ridges along sand, broken by blowouts. */
    private float shoreRelief(double x, double z, double u, double v, float shore, float natural) {
        float rock = rockShare(x, z, u, v), add = 0;
        if (rock > 0 && natural < SEA_Y + 12)
            add += rock * (1 - smoothstep((Math.abs(shore) - 0.05f) / 0.12f)) * (1.5f + 4 * fine(x, z, 16, 165) + 2.5f * fine(x, z, 8, 166));
        float hill = smoothstep((natural - SEA_Y - DUNE_FOOT * shore) / 4); // a hillside coming down to the sea holds no dunes
        float dune = shore > 0 && hill < 1 ? dunes(x, z, u, v) * (1 - hill) : 0;
        if (dune > 0) {
            float along = shore + 0.02f * fine(x, z, 32, 169), whole = smoothstep((noise(x, z, 32, 170) + 0.6f) / 0.4f); // blowouts cut the ridge
            add += dune * whole * DUNE_RISE * (ridge(along, 0.085f) + 0.7f * ridge(along, 0.165f)) * (0.8f + 0.4f * fine(x, z, 16, 171));
        }
        return add;
    }

    private static float ridge(float at, float middle) {
        return smoothstep(1 - Math.abs(at - middle) / 0.045f);
    }

    /** From format 38: 1 inside an active volcano's crater, fading to 0 at CRATER_HEAT crater radii, where ice may lie again. */
    private float craterHeat(double x, double z) {
        float heat = 0;
        for (Cone c : conesNear(x, z)) {
            if (!c.v().active() || c.collapsed() || c.craterRadius() <= 0) continue;
            double d = hyp(wrapBlocks(x - c.x()), z - c.z());
            heat = Math.max(heat, 1 - smoothstep((float) ((d - c.craterRadius()) / ((CRATER_HEAT - 1) * c.craterRadius()))));
        }
        return heat;
    }

    /**
     * From format 58: whether real block (x, z) on an active volcano is a patch of magma, where hot rock and gas break
     * through cracks and vents. Patches a few blocks across, most round the crater, fewer down to MAGMA_REACH of the cone.
     * From format 87 the hot ground is round the crater (its dome, its rim) and the flanks keep only a few vents:
     * the flank heat filled a blown volcano's whole horseshoe with patches, walls and all (x 15888 z 11231, seed 777),
     * where Mount St Helens' crater is cold rock and ash round its glowing dome.
     */
    public boolean magmaPatch(int realX, int realZ) {
        if (!magmaVents) return false;
        double x = realX / (double) zoom, z = realZ / (double) zoom;
        float heat = 0;
        for (Cone c : conesNear(x, z)) {
            if (!c.v().active() || c.collapsed()) continue;
            double d = hyp(wrapBlocks(x - c.x()), z - c.z());
            float flank = 1 - smoothstep((float) (d / (MAGMA_REACH * c.reach())));
            if (hotCraters) {
                flank = Math.max(MAGMA_FLANK * flank, 1 - smoothstep((float) (d / (MAGMA_CRATER * c.craterRadius))));
            }
            heat = Math.max(heat, flank);
        }
        return heat > 0 && fine(x, z, 8, 91) + 0.5f * fine(x, z, 4, 92) > 1.1f - 0.6f * heat;
    }

    /** Mean of f over the (2r+1) square around each point of an n x n grid; edges average what they have. */
    /** Format 124: the lowest value within r either way (a square), in two passes. */
    private static float[] boxMin(float[] f, int n, int r) {
        float[] rows = new float[n * n], out = new float[n * n];
        for (int z = 0; z < n; z++)
            for (int x = 0; x < n; x++) {
                float lo = Float.MAX_VALUE;
                for (int k = Math.max(0, x - r); k <= Math.min(n - 1, x + r); k++) lo = Math.min(lo, f[k + z * n]);
                rows[x + z * n] = lo;
            }
        for (int z = 0; z < n; z++)
            for (int x = 0; x < n; x++) {
                float lo = Float.MAX_VALUE;
                for (int k = Math.max(0, z - r); k <= Math.min(n - 1, z + r); k++) lo = Math.min(lo, rows[x + k * n]);
                out[x + z * n] = lo;
            }
        return out;
    }

    private static float[] boxMean(float[] f, int n, int r) {
        float[] rows = new float[n * n], out = new float[n * n];
        for (int z = 0; z < n; z++)
            for (int x = 0; x < n; x++) {
                float s = 0;
                int c = 0;
                for (int k = Math.max(0, x - r); k <= Math.min(n - 1, x + r); k++, c++) s += f[k + z * n];
                rows[x + z * n] = s / c;
            }
        for (int z = 0; z < n; z++)
            for (int x = 0; x < n; x++) {
                float s = 0;
                int c = 0;
                for (int k = Math.max(0, z - r); k <= Math.min(n - 1, z + r); k++, c++) s += rows[x + k * n];
                out[x + z * n] = s / c;
            }
        return out;
    }

    /** The column at real block (x, z). */
    public Column column(int x, int z) {
        return column(x / (double) zoom, z / (double) zoom);
    }

    /** Whether the valleys have fine regions made per spot (format 131, Large and Huge). */
    private boolean fineRegions() {
        return valleyGrid != null && valleyGrid.fine > 0;
    }

    static final int FALL_NEAR = 12;           // blocks from a lip or its water still told as the waterfall
    static final float HIGH_METRES = 800;      // a collision belt or basin above this is mountains or upland, below it worn down or a plain
    static final float SHELF_METRES = -200;    // the shelf's edge
    static final float BLOCK_SHOWS = 8;        // blocks a fault block or trough must stand out before it is told

    /**
     * What real block (x, z) is, for the geologist's hammer: the first that fits, small features before the land they
     * stand on. Asks the same fields and tests the terrain was built from (surface(), column()), so it can't tell of
     * something that isn't there; it only reads, so it needs no format flag.
     */
    public Landform landform(int realX, int realZ) {
        Column c = relaxedColumn(realX, realZ);
        double x = realX / (double) zoom, z = realZ / (double) zoom, u = warpU(x, z), v = warpV(x, z);
        boolean wet = c.water != Column.NO_WATER, sea = wet && c.water < SEA_Y;
        switch (c.cover) {
            case SPRING, SINTER: return Landform.HOT_SPRING;
            case TRAVERTINE: return Landform.TRAVERTINE;
            case GEYSERITE, VENT, GEYSER, SULFUR, MAT_YELLOW, MAT_ORANGE, MAT_BROWN: return Landform.GEYSER_BASIN;
            case CHIMNEY, CHIMNEY_CAP: return Landform.FAIRY_CHIMNEY;
            case CENOTE: return Landform.CENOTE;
            case POND: return c.biome == Biome.OASIS ? Landform.OASIS : Landform.POND;
            case SALT: return Landform.SALT_FLAT;
            case MORAINE: return Landform.MORAINE;
            default:
        }
        if (c.ice != Column.NO_WATER) return Landform.GLACIER;
        if (c.biome == Biome.OASIS) return Landform.OASIS;
        for (Atoll a : atollsNear(x, z)) if (hyp(wrapBlocks(x - a.x), z - a.z) < 1.15 * a.radius + REEF_HALF) return Landform.ATOLL;
        Landform pit = c.lava != Column.NO_WATER ? Landform.LAVA_LAKE : volcanoPit(x, z, c.ground);
        if (pit != null) return pit;
        Landform water = waterForm(x, z, u, v, c, wet, sea);
        if (water != null) return water;
        if (wet) return bilinear(data.metres, u, v) > SHELF_METRES ? Landform.SHELF : Landform.DEEP_SEA;
        if (c.cover == Cover.SCREE) return Landform.SCREE;
        if (c.cover == Cover.ASH) return Landform.ASH_FALL;
        if (c.cover == Cover.IGNIMBRITE) return Landform.IGNIMBRITE;
        for (Horn horn : hornsByCell.get(cell((int) Math.floor(originX + 0.5 + x / (double) BLOCKS_PER_CELL), (int) Math.floor(originY + 0.5 + z / (double) BLOCKS_PER_CELL)))) {
            double dx = wrapBlocks(x - horn.x), dz = z - horn.z, ca = Math.cos(horn.angle), sa = Math.sin(horn.angle);
            if (landforms && Math.max(Math.abs(dx * ca + dz * sa), Math.abs(dz * ca - dx * sa)) < HORN_RADIUS && !(realCraters && hornOnCrater(horn))) return Landform.HORN;
        }
        Landform cone = flank(x, z);
        if (cone != null) return cone;
        return dryForm(x, z, u, v, c);
    }

    /** landform(): inside a volcano's crater, caldera or maar, or on its dome or a cinder cone. */
    private Landform volcanoPit(double x, double z, int ground) {
        Landform in = null;
        for (Cone c : conesNear(x, z)) {
            double d = hyp(wrapBlocks(x - c.x), z - c.z);
            if (ground <= domeY(c, x, z)) return Landform.LAVA_DOME;
            for (float[] k : c.cinders) if (hyp(wrapBlocks(x - k[0]), z - k[1]) < 0.8 * k[2]) return Landform.CINDER_CONE;
            for (Maar m : c.maars) if (maarDistance(m, x, z) < 1.4 && maarRim(m) != BREACHED) return Landform.MAAR;
            if (craterDistance(c, x, z, d) < c.craterRadius && !c.caldera && !drowned(c)) in = Landform.CRATER;
            else if (in == null && c.collapsed && volcanoKinds && c.v.supervolcano()) in = d < c.v.superBlocks() ? Landform.SUPERVOLCANO : null;
            else if (in == null && (c.collapsed || c.caldera) && d < Volcano.CALDERA_SHARE * c.radius) in = Landform.CALDERA;
        }
        return in;
    }

    /** landform(): on a volcano's own flank, the one whose summit is nearest for its size. */
    private Landform flank(double x, double z) {
        Cone on = null;
        double best = 0.7; // of the footprint: further out the flank is just the land
        for (Cone c : conesNear(x, z)) {
            double d = hyp(wrapBlocks(x - c.x), z - c.z) / c.radius;
            if (d < best && c.height > BLOCK_SHOWS && !(volcanoKinds && c.v.supervolcano())) { best = d; on = c; }
        }
        return on == null ? null : on.style == Volcano.TUYA ? Landform.TUYA : on.style >= Volcano.BLOWN && on.v.blown() ? Landform.BLOWN_VOLCANO
                : on.v.hotspot() ? Landform.SHIELD_VOLCANO : Landform.ARC_VOLCANO;
    }

    /** landform(): fjords, deltas, waterfalls, rivers with their gorges and banks, and lakes; null on open sea and away from water. */
    private Landform waterForm(double x, double z, double u, double v, Column c, boolean wet, boolean sea) {
        float width = 1 + 0.3f * noise(x, z, 256, 10);
        if (sea && troughFraction(nearestRiver(u, v, Hydrology.FJORD, fjordArea), width * (fjordRim != null ? FJORD_HALF : 1)) < 1) return Landform.FJORD;
        DeltaSpot delta = lowlandRivers ? deltaAt(x, z, u, v) : null;
        if (delta != null && delta.plain && c.ground <= SEA_Y + 2) return Landform.DELTA;
        if (wet && !sea && cubic(lakes, u, v) > SHORE_FULL)
            return data.ice[cell((int) Math.round(u), (int) Math.round(v))] == Hydrology.GLACIATED ? Landform.GLACIAL_LAKE
                    : cubic(data.backArc, u, v) > 0.1f ? Landform.BASIN_LAKE : Landform.LAKE;
        River river = riverAt(x, z, u, v);
        if (river == NO_RIVER || sea && river.edge > 0) return wet && !sea ? Landform.LAKE : null;
        float drop = river.top - river.bottom;
        if (landforms && river.edge < FALL_NEAR && falls(river, drop)) {
            float ledge = fallLedge(river, x, z, 8 + 2 * river.half);
            int tiers = tieredFalls ? tiers(river.cell, drop) : 1;
            for (int i = 0; i < tiers; i++)
                if (Math.abs(river.t - tierLedge(ledge, i, tiers)) * blocksPerCell < FALL_NEAR) return rockFalls && rockStep(river.cell) >= ROCK_LIP ? Landform.FALL_LINE : Landform.WATERFALL;
        }
        boolean gorge = landforms && drop >= GORGE_MIN, canyon = landforms && !gorge && river.incision > 3, wetGorge = canyon && wetGorges && data.precipitation[river.cell] >= CANYON_RAIN;
        if (wet && !gorge && landforms && river.widened(BRAID_WIDTH).edge <= 0 && c.cover == Cover.GRAVEL) return Landform.BRAIDED_RIVER;
        float bank = gorge ? gorgeBank(river) : wetGorge ? WET_GORGE_BANK + river.half + river.incision : canyon ? canyonBank(river) : BANK_WIDTH;
        if (river.edge < bank && gorge) return Landform.GORGE;
        if (river.edge < bank && canyon) return wetGorge ? Landform.WET_GORGE : Landform.CANYON;
        if (wet) return river.edge > 0 ? Landform.LAKE : lowland(u, v) > 0.5f ? Landform.MEANDER : Landform.RIVER;
        return river.edge < bank && c.cover == Cover.BANK ? Landform.RIVER_BANK : null;
    }

    /** landform(): dry land away from water and volcanoes: what ice, faults and layered rock made of it, else its rock province. */
    private Landform dryForm(double x, double z, double u, double v, Column c) {
        float[] keep = new float[3];
        float natural = surface(x, z, u, v, keep), smooth = keep[0];
        River valley = landforms ? nearestRiver(u, v, Hydrology.GLACIATED, Hydrology.GLACIER_AREA) : NO_RIVER;
        if (valley != NO_RIVER) {
            float width = 1 + 0.3f * noise(x, z, 256, 10), t = troughFraction(valley, width), deep = natural - valley.y;
            if (glacierFlow) t /= Math.min(TROUGH_MAX, Math.max(1, TROUGH_SLOPE * (deep - 1) / (troughWidth(valley) * width)));
            if (t < 0.9f && valley.t > 0.78f && valley.t < 0.98f && glacialEnd[valley.cell] && c.cover == Cover.GRAVEL) return Landform.MORAINE;
            if (valley.t == 0 && glacialHead[valley.cell] && t < CIRQUE_WIDTH && deep > BLOCK_SHOWS) return Landform.CIRQUE;
            if (t < 1 && deep > BLOCK_SHOWS) return Landform.GLACIAL_VALLEY;
        }
        if (landforms) for (Fan fan : deltasByCellFans.get(cell((int) Math.round(u), (int) Math.round(v)))) {
            double pu = wrapCells(u - fan.u) * blocksPerCell, pv = (v - fan.v) * blocksPerCell;
            if (hyp(pu, pv) < fan.radius && c.cover == Cover.GRAVEL && Math.abs(Math.atan2(pu * fan.dirV - pv * fan.dirU, pu * fan.dirU + pv * fan.dirV)) <= FAN_SPREAD) return Landform.ALLUVIAL_FAN;
        }
        if (c.cover == Cover.ROCK) return Landform.ROCKY_SHORE;
        if (c.cover == Cover.DUNE) return Landform.COASTAL_DUNES;
        if (c.cover == Cover.TURF) return Landform.QUIET_SHORE;
        if (c.biome == Biome.STONY_SHORE) return Landform.SEA_CLIFF;
        if (c.biome == Biome.BEACH || c.biome == Biome.SNOWY_BEACH) return Landform.BEACH;
        if (faults && Math.abs(faultScarp(x, z, u, v, natural)) >= 2) return Landform.FAULT_SCARP;
        if (tiltBlocks && tiltBlock(x, z, u, v, natural) > BLOCK_SHOWS) return Landform.TILTED_BLOCK;
        float stretch = cubic(data.backArc, u, v);
        if (grabens && stretch >= 0.02f) {
            float[] b = faultBlock(x, z, u, v, stretch);
            if (b[0] > BLOCK_SHOWS) return b[1] > 0.3f ? Landform.HORST : Landform.GRABEN;
        }
        for (Dome d : domes ? data.domes : List.<Dome>of()) if (d.lift(u + 0.5, v + 0.5, w) > 0.05f) return c.rock == Rock.CRATON ? Landform.DOME_CORE : Landform.HOGBACK;
        if (buttes && butteShare(x, z, u, v, smooth, new float[1]) > 0.5f) return Landform.BUTTE;
        if (tablelands && cubic(sediment, u, v) * smoothstep((smooth - SEA_Y - TABLE_LOW) / (TABLE_HIGH - TABLE_LOW)) > 0.5f) return Landform.TABLELAND;
        boolean high = bilinear(data.metres, u, v) > HIGH_METRES;
        return switch (c.rock) {
            case OROGEN -> high ? Landform.FOLD_MOUNTAINS : Landform.WORN_RANGE;
            case ARC -> Landform.ARC_LAND;
            case CRATON -> Landform.CRATON;
            case OCEANIC -> Landform.OCEAN_LAND;
            case BASIN, MIXED -> high ? Landform.UPLAND : Landform.PLAIN;
        };
    }

    /** The column with the valleys' fine regions left out (format 131), for looks at spots all over the planet. */
    public Column coarseColumn(int x, int z) {
        Valleys.COARSE_ONLY.set(true);
        try { return column(x, z); } finally { Valleys.COARSE_ONLY.set(false); }
    }

    /**
     * Surfaces already worked out in the square of columns this thread is building, its margin included: the scree check
     * reads the surface SCREE_REACH blocks either side, which is another column's own, so each was worked out up to five
     * times. Kept per square and thread; a surface depends only on its position, so the answer is the same.
     */
    private record SurfaceGrid(Terrain owner, int x0, int z0, int size, float[] values, boolean[] known) {}

    private static final ThreadLocal<SurfaceGrid> SURFACES = new ThreadLocal<>();

    /** surface(), from this thread's square when it holds that real block; u and v NaN: work out the warp if needed. */
    private float surfaceAt(double x, double z, double u, double v, float[] keep) {
        SurfaceGrid g = SURFACES.get();
        double rx = x * zoom, rz = z * zoom;
        int gx = (int) Math.floor(rx) - (g == null ? 0 : g.x0), gz = (int) Math.floor(rz) - (g == null ? 0 : g.z0);
        boolean inGrid = g != null && g.owner == this && rx == Math.floor(rx) && rz == Math.floor(rz) && gx >= 0 && gz >= 0 && gx < g.size && gz < g.size;
        if (inGrid && g.known[gx + gz * g.size]) {
            int i = 4 * (gx + gz * g.size);
            keep[0] = g.values[i + 1];
            keep[1] = g.values[i + 2];
            keep[2] = g.values[i + 3];
            return g.values[i];
        }
        float natural = surface(x, z, Double.isNaN(u) ? warpU(x, z) : u, Double.isNaN(v) ? warpV(x, z) : v, keep);
        if (inGrid) {
            int i = 4 * (gx + gz * g.size);
            g.values[i] = natural;
            g.values[i + 1] = keep[0];
            g.values[i + 2] = keep[1];
            g.values[i + 3] = keep[2];
            g.known[gx + gz * g.size] = true;
        }
        return natural;
    }

    /** The land's own surface at unzoomed (x, z), before rivers, glaciers and cones cut or build on it. keep: smooth height, shore, roughness. */
    private float surface(double x, double z, double u, double v, float[] keep) {
        float natural = cubic(groundY, u, v);
        // Cell coastlines are staircases. Near the coast, follow a gentle beach profile off the blurred mask instead.
        float smoothShore = cubic(land, u, v) - 0.5f, shore = shoreKinds ? coastline(x, z, u, v, smoothShore) : smoothShore, beach = SEA_Y - 1.5f + shore * (shore > 0 ? BEACH_SLOPE / beachWidth(x, z, u, v) : offshoreSlope);
        natural = shore > 0 ? Math.max(natural, beach) : Math.min(natural, beach); // no sea pockets inland, no islets offshore
        natural = beach + smoothstep(Math.abs(shore) / 0.25f) * (natural - beach);
        float rough = detail(x, z), smooth = natural; // biomes follow the land's shape, not every bump on it
        float bend = concave ? concave(u, v, smooth) - smooth : 0; // format 118: the broad shape bent concave; the bumps on it stay
        keep[0] = concave ? Math.max(smooth + bend, Math.min(smooth, cubic(riverLevel, u, v))) : smooth; // from format 118 the bent surface, never under the river level: the base level and the stairs follow it
        keep[1] = smoothShore; // rivers come down to the sea along the smooth coast, or they would step up and down along a ragged one
        keep[2] = rough;
        float room = hillRoom != null ? cubic(hillRoom, u, v) : Float.MAX_VALUE; // format 80: calm rock roughens only as deep as its valleys are
        float above = Math.max(0, Math.min(room, natural - SEA_Y));
        natural += rough * (organic ? 5 + 0.06f * above : 3 + 0.05f * above); // mountains are rougher than plains
        if (organic) { // ridged noise: sharp crests and spurs on high ground instead of rounded humps
            float ridge = 1 - Math.abs(fine(x, z, 128, 26)) - 0.5f * Math.abs(fine(x, z, 64, 27));
            natural += ridge * (talus ? Math.min(0.12f * above, RIDGE_CAP) : 0.12f * above) * smoothstep(above / 60);
        }
        if (zoom > 1) { // a zoomed cell spans hills the planet's cells can't hold; none at the shore, so no islets
            above = Math.max(0, Math.min(room, natural - SEA_Y));
            natural += (zoom - 1) * HILLS * (noise(x, z, 128, 18) + 0.5f * noise(x, z, 64, 19)) * (1 + 0.02f * above) * smoothstep(above / 12);
        }
        if (landforms && Math.abs(shore) < (softBars ? 0.5f : 0.3f)) natural = coast(x, z, u, v, shore, natural);
        if (shoreKinds && Math.abs(shore) < 0.25f) natural += shoreRelief(x, z, u, v, shore, natural);
        if (folds && natural > SEA_Y + 2) natural += foothills(x, z, u, v, natural);
        // Massifs: a range is many peaks, spurs and deep valleys, not one dome. Ridged relief at the 128-512 block
        // scale, growing with height, so plains stay calm and the highest ranges are cut the deepest.
        float ridgeline = 0;
        if (valleyGrid != null) natural += (gentleSlopes ? GENTLE_VALLEYS : broadMassifs ? BROAD_VALLEYS : 1) * valleyGrid.at(x, z); // format 100: the massifs as the water cut them
        else if (massifs && Math.min(room, natural - SEA_Y) > 20) {
            ridgeline = ridgeline(x, z);
            float high = Math.min(room, natural - SEA_Y), relief = Math.min(talus ? TALUS_MASSIF_RELIEF : MASSIF_RELIEF, MASSIF_SHARE * high) * smoothstep((high - 20) / 60);
            natural += relief * (2 * ridgeline - (talus ? MASSIF_MEAN : 0.8f)); // from format 19 peaks and valleys around the planet's height, not above it
        }
        if (jaggedCrests && valleyGrid != null) natural += crest(x, z, u, v, natural);
        natural += bend; // format 118: bent with the broad shape; next to rivers the base level (column) holds it above their water
        if (gullies && !simGullies && natural > SEA_Y + 20) natural += gullies(x, z, u, v, natural - SEA_Y) * (1 - ridgeline * ridgeline * ridgeline); // none on the crests; from 33 water cuts them (relaxTile)
        if (faults) natural += faultScarp(x, z, u, v, natural);
        if (faultBlocks) natural += grabens ? grabens(x, z, u, v, natural) : faultBlocks(x, z, u, v, natural);
        if (tiltBlocks) natural += tiltBlock(x, z, u, v, natural);
        if (tablelands) natural = tableland(x, z, u, v, natural, keep[0]);
        if (buttes) natural = Math.max(natural, butte(x, z, u, v, natural, keep[0])); // format 126: also on the plain below, under tableland height
        natural = softCeiling(natural);
        // From format 22 volcano summits are sharpened here, as part of the land, so rivers cut through them later
        // instead of being buried by them.
        // From format 30 not over a lake nor inside a collapsed caldera: there the simulation says the land lies low,
        // and a neighbour's ideal peak laid over it rebuilt what the collapse took away.
        // From format 42 the sharpening fades out across a lake's shore band instead of stopping at its outline, which
        // left the cone standing as a wall round the lake.
        float lakeness = cubic(lakes, u, v), overLake = smoothCones ? 1 - smoothstep((lakeness - 0.02f) / SHORE_FULL) : 1;
        // From format 63 that fades in across the caldera's wall: an active neighbour burying the massif up to the
        // caldera's edge but not inside left the old ridges standing as a wall along a circle (x 4710 z 3133).
        float inside = calderaWalls ? insideCaldera(x, z, CALDERA_WALL) : insideCaldera(x, z, 0) > 0 ? 1 : 0;
        boolean low = solidShores && (smoothCones ? inside >= 1 : lakeness > 0.02f || inside >= 1);
        float open = 1 - (calderaWalls ? inside : 0);
        for (Cone c : simCalderas && !low ? conesNear(x, z) : List.<Cone>of()) {
            double d = hyp(wrapBlocks(x - c.x), z - c.z);
            if (blownFlanks && !c.collapsed && c.style != Volcano.TUYA) natural += hummocks(c, x, z);
            if (c.collapsed || c.legacy || d >= c.reach()) continue;
            float s = coneY(c, x, z) + rough * (1 + 0.02f * c.height), fade = open * overLake * smoothstep((float) ((c.reach() - d) / (0.1 * c.radius)));
            // From format 133 a cone stands on its base, the land at its summit cell, only near the summit: toward its foot
            // that gives way to the smooth land under it (as the square of the distance), and its own rise rides on that.
            // One on a plateau's edge laid the base's level out over the lowland below to its full reach, raising it up
            // to 360 blocks, and the ragged edge's noise broke that into towers (a player, x 13417 z -2100: a tuya on a
            // 6 km plateau). Valleys round a cone on its own land are still buried, and islands keep their summits.
            if (coneFeet) {
                float foot = 1 - (float) Math.min(1, d / c.reach());
                s = Math.min(s, keep[0] + Math.max(0, s - c.baseY) + Math.max(0, c.baseY - keep[0]) * foot * foot);
            }
            if (naturalCones) // from format 97 the summit's edge ragged and soft, not a circle
                fade = open * overLake * smoothstep((float) ((c.reach() * (0.88 + 0.12 * fine(x, z, 64, 111)) - d) / (0.25 * c.radius)));
            float gully = naturalCones && c.style == Volcano.NATURAL ? coneGully(c, x, z, d) : 0; // cut into the flank as it stands and the ideal cone alike
            natural -= fade * gully;
            s -= gully;
            if (s > natural) natural += fade * (s - natural);
            // From format 45 an erupting volcano's summit buries the range it grew on: its lava covers any ridge of
            // the massif round the crater, which stood over the rim and left the crater without a lava lake.
            else if (activeSummits && c.v.active()) {
                float buried = natural - open * (natural - s) * (1 - smoothstep((float) ((d - 2 * c.craterRadius) / (0.3 * c.radius))));
                // From format 84 only the relief standing over the planet's own surface: the cone is scaled by the land
                // left at its summit cell, and where that is a caldera's floor (hotspot volcanoes stacked on a plate that
                // stood still) it lay 30 blocks under the caldera's rim and flanks, which were dug down to it; the lake's
                // shore ring stood over them as a wall 45 blocks high (x -35640 z 6043, seed -7257683127594653914).
                natural = summitFloor ? Math.max(buried, Math.min(natural, smooth)) : buried;
            }
        }
        return natural;
    }

    /**
     * From format 86: whether an erupting arc volcano's ash covers this column. Sticky arc magma erupts explosively; the
     * plume rises into the high winds and the ash falls out downwind, thickest near the vent and thinning with distance
     * (Mount St Helens' ash went east with the westerlies, Pinatubo's west with the trades). Too fresh for soil, so it is
     * bare tuff; noise breaks up its thin edge. Hotspot shields erupt runny basalt, with little ash.
     */
    private boolean ash(double x, double z) {
        for (Cone c : conesNear(x, z)) {
            for (Maar m : c.maars) // from format 88 a maar's tuff ring and dry floor are bare tuff too
                if (maarDistance(m, x, z) < 1 + MAAR_APRON && maarRim(m) != BREACHED) return true;
            if (!c.v.active() || c.v.hotspot() || c.collapsed) continue;
            double lat = Math.abs(Climate.latitude(Math.round(c.v.v()), h)), dx = wrapBlocks(x - c.x) / c.radius, dz = (z - c.z) / c.radius;
            double along = lat > 30 && lat < 60 ? dx : -dx; // westerlies blow east, trades and polar easterlies west
            float near = 1 - (float) (Math.hypot(dx, dz) / ASH_VENT), half = ASH_VENT + ASH_FAN * (float) along;
            float plume = along > 0 && along < ASH_REACH ? (1 - (float) along / ASH_REACH) * (1 - smoothstep((float) Math.abs(dz) / half)) : 0;
            if (Math.max(near, plume) + 0.3f * fine(x, z, 16, 93) > ASH_EDGE) return true;
        }
        return false;
    }

    /** A maar, in unzoomed blocks like the cones; rim: NaN until maarRim first works it out. */
    private record Maar(double x, double z, float r, boolean lake, float[] rim) {}

    /**
     * From format 88: the ground at a maar. A steam blast blew a crater below the land, a bowl with steep walls whose
     * floor lies MAAR_DEPTH radii under the rim, and threw the shattered rock round it as a low tuff ring thinning out
     * over MAAR_APRON radii. Cut from the land as it stands (maarRim), and not at all where water lies at or inside its
     * edge, so no crater opens beside a river or lake.
     */
    private int maar(Maar m, double x, double z, int ground) {
        double e = maarDistance(m, x, z);
        if (e >= 1 + MAAR_APRON) return ground;
        float rim = maarRim(m);
        if (rim == BREACHED) return ground;
        if (e >= 1) { // land over the rim cut back to a slope that stands, the ring climbing from the edge to its crest and thinning out
            float s = (float) (e - 1), t = 1 - s / MAAR_APRON;
            return Math.round(Math.min(ground, rim + MAAR_WALL * s * m.r) + MAAR_RING * m.r * Math.min(1, s / MAAR_CREST) * t * t);
        }
        return Math.min(ground, Math.round(rim - MAAR_DEPTH * m.r * (1 - (float) (e * e * e * e))));
    }

    /** Distance from a maar's middle in radii of its edge on that bearing: 1 on the crater's edge. */
    private double maarDistance(Maar m, double x, double z) {
        double dx = wrapBlocks(x - m.x), dz = z - m.z;
        return raggedMaars ? hyp(dx, dz) / m.r / maarReach(m, Math.atan2(dz, dx)) + MAAR_FRAY * fine(x, z, 16, 140) : hyp(dx, dz) / m.r; // frayed at block scale: slumps, gullies, ash lobes
    }

    /**
     * From format 113: how far out a maar's edge lies on bearing a, in radii. A real maar is blown out by many blasts
     * from a vent that wanders, so its crater is drawn out one way and scalloped where the blasts overlapped (Ukinrek's
     * two craters, the Eifel's oval Pulvermaar, Hverfjall's dented rim), not a circle; 1 before.
     */
    private float maarReach(Maar m, double a) {
        if (!raggedMaars) return 1;
        return 1 + MAAR_RAGGED * lobes(m.x, m.z, a);
    }

    /** -1..1 round a pit's middle (cx, cz) on bearing a: an oval with scallops, the same for each place. */
    private float lobes(double cx, double cz, double a) {
        int key = (int) Math.floor(cx) * 7919 + (int) Math.floor(cz) * 104729;
        return (float) (0.5 * Math.sin(2 * a + 2 * Math.PI * hash01(key + 1)) + 0.3 * Math.sin(3 * a + 2 * Math.PI * hash01(key + 2))
                + 0.2 * Math.sin(5 * a + 2 * Math.PI * hash01(key + 3)));
    }

    /**
     * From format 114: how far out a summit crater's edge lies on bearing a, in radii. Vents wander and the crater's
     * walls slump in, so real summit craters are oval and notched (Etna's, Villarrica's), as maars are (format 113); 1
     * before, and for calderas.
     */
    private float craterReach(Cone c, double a) {
        return raggedCraters && !c.caldera ? 1 + CRATER_RAGGED * lobes(c.x, c.z, a) : 1;
    }

    /** Blocks from a cone's middle the crater reaches at most: its radius, and from format 114 its ragged edge's widest. */
    private float craterOut(Cone c) {
        return raggedCraters && !c.caldera ? (1 + CRATER_RAGGED + CRATER_FRAY) * c.craterRadius : c.craterRadius;
    }

    /** Distance from a cone's middle scaled so the crater's own edge lies at its craterRadius; d unchanged before format 114 and for calderas. */
    private double craterDistance(Cone c, double x, double z, double d) {
        if (!raggedCraters || c.caldera || c.craterRadius <= 0) return d;
        return d / craterReach(c, Math.atan2(z - c.z, wrapBlocks(x - c.x))) + CRATER_FRAY * c.craterRadius * fine(x, z, 16, 141);
    }

    /** From format 88: a wet maar's lake level, a block under its rim, inside the crater; else none. */
    private int maarLake(Maar m, double x, double z) {
        if (!m.lake || maarDistance(m, x, z) >= 1) return Column.NO_WATER;
        float rim = maarRim(m);
        return rim == BREACHED ? Column.NO_WATER : Math.round(rim) - 1;
    }

    /**
     * The lowest ground just outside a maar, as craterRim finds a crater's: 32 samples of the finished land (without
     * maars or crater pits: those count as breached while a rim is being found, so the answer never depends on thread
     * order). Water, lava or ice there or half-way in, or the sea's level, breaches it: BREACHED, no maar; so does land
     * rising more than MAAR_LEVEL radii round it: cut into a mountainside, its uphill wall stood 40 blocks sheer (x -15656
     * z 5740, seed 777). Maars blow out in lowlands and on gentle flanks.
     */
    private float maarRim(Maar m) {
        boolean[] busy = RIMMING.get();
        if (busy[0]) return BREACHED;
        float rim = m.rim[0];
        if (!Float.isNaN(rim)) return rim;
        rim = Float.MAX_VALUE;
        float top = -Float.MAX_VALUE;
        busy[0] = true;
        try {
            for (int i = 0; i < 32; i++) {
                double a = i * Math.PI / 16, ca = Math.cos(a) * maarReach(m, a), sa = Math.sin(a) * maarReach(m, a); // from format 113 round its own ragged edge
                Column at = column(m.x + 1.05 * m.r * ca, m.z + 1.05 * m.r * sa, false), in = i % 2 == 0 ? column(m.x + m.r * ca / 2, m.z + m.r * sa / 2, false) : at;
                if (wet(at) || wet(in) || at.ice() != Column.NO_WATER || in.ice() != Column.NO_WATER || at.ground() <= SEA_Y + 1) rim = BREACHED;
                rim = Math.min(rim, at.ground());
                top = Math.max(top, at.ground());
            }
        } finally {
            busy[0] = false;
        }
        // From format 97 none reaching into a volcano's crater: a neighbour's maar fell on a summit, its rim read on the land
        // without craters, and the crater's bowl then cut the ground out from under its lake (seed 777, x -9822 z 351).
        for (Cone o : naturalCones ? conesNear(m.x, m.z) : List.<Cone>of())
            if (o.craterRadius > 0 && hyp(wrapBlocks(o.x - m.x), o.z - m.z) < craterOut(o) + (1 + MAAR_APRON) * m.r) rim = BREACHED;
        return m.rim[0] = top - rim > MAAR_LEVEL * m.r ? BREACHED : rim;
    }

    /**
     * From format 85: the hummocks of a blown volcano's debris avalanche. The flank that slid away broke into blocks
     * that came to rest as a field of mounds, tallest near the scar (Mount St Helens' North Fork Toutle, Shasta's
     * hummocks); the sheet itself is the simulation's. Only raises the land, so no hollow holds water it can't.
     */
    private float hummocks(Cone c, double x, double z) {
        double f = c.v.debris(wrapBlocks(x - c.x), z - c.z);
        return f <= 0 ? 0 : HUMMOCKS * (float) Math.sqrt(f) * Math.max(0, fine(x, z, 16, 91) + 0.5f * fine(x, z, 8, 92));
    }

    /**
     * From format 32: the trace of a strike-slip fault, where the simulation's plates slide past each other. Each
     * earthquake shifts the land sideways and a little up or down, so the trace is a step running straight across hills
     * and valleys. Where the fault bends one way the two sides squeeze and one rises; the other way they pull and it
     * sags, so the step faces one side, then the other, along the fault. The valley along it is the simulation's:
     * the crushed rock erodes faster (Hydrology.FAULT_GOUGE).
     */
    private float faultScarp(double x, double z, double u, double v, float natural) {
        float slip = cubic(data.faultSlip, u, v);
        if (slip < 0.01f || natural < SEA_Y) return 0;
        float d = cubic(data.faultSide, u, v) * BLOCKS_PER_CELL / FAULT_SCARP_WIDTH; // widths from the trace
        if (Math.abs(d) > 2) return 0;
        float height = FAULT_SCARP * Math.min(1, slip / Hydrology.FAULT_FULL_SLIP) * Math.clamp(2 * noise(x, z, 512, 43), -1, 1);
        return height * (smoothstep(d + 0.5f) - 0.5f) * smoothstep((natural - SEA_Y) / 8); // none on the beach
    }

    /**
     * Format 75: where back-arc extension stretched the crust, normal faults running along the trench break it into
     * blocks; every other one stands raised with steep scarps, its top the old land surface lifted flat (a horst), the
     * low ground between left as the basin (a graben): the Aegean's plateaus and plains. The top is the smoothed land
     * lifted (rangeY), so dells on it fill and only hills poke through, but never less than half the lift over the land
     * there. The faults wander and die out along their length. Only raises the ground, so it opens no pit to hold or
     * spill water; a river keeps its own channel and saws a gorge through the block.
     */
    private float faultBlocks(double x, double z, double u, double v, float natural) {
        float stretch = cubic(data.backArc, u, v);
        if (stretch < 0.02f || natural < SEA_Y + 2) return 0;
        double phase = cubic(data.backArcDist, u, v) * BLOCKS_PER_CELL / HORST_SPACING + 0.25 * fine(x, z, 512, 79);
        float t = (float) Math.cos(2 * Math.PI * phase), along = smoothstep((fine(x, z, 512, 80) + 0.35f) / 0.5f);
        float onLand = smoothstep((natural - SEA_Y - 2) / 8) * (1 - smoothstep(cubic(lakes, u, v) / 0.3f));
        float lift = HORST * Math.min(1, 2 * stretch) * along * onLand;
        float top = Math.max(natural + 0.5f * lift, cubic(rangeY, u, v) + lift);
        return Math.min(top - natural, 2.5f * lift) * smoothstep((t - 0.1f) / 0.25f);
    }

    /**
     * Format 76: the fault blocks as the textbook horst and graben. A block stands TALL_HORST where the crust is
     * stretched the most; its edge breaks down in SCARP_STEPS faults, each a cliff and a bench; the basin between two
     * blocks fills with sediment washed off them into a level floor (hollows up to GRABEN_FILL_MAX deep); and the rock
     * layers rise with the block (faultUplift, in column()), so a scarp shows them offset. Still only raises the ground.
     */
    private float grabens(double x, double z, double u, double v, float natural) {
        float stretch = cubic(data.backArc, u, v);
        if (stretch < 0.02f || natural < SEA_Y + 2) return 0;
        float onLand = smoothstep((natural - SEA_Y - 2) / 8) * (1 - smoothstep(cubic(lakes, u, v) / 0.3f));
        float[] b = faultBlock(x, z, u, v, stretch);
        float lift = b[0] * onLand, up = lift * b[1], floor = cubic(rangeY, u, v) - GRABEN_FILL;
        float target = floor + up + GRABEN_FILL * b[1]; // the basin's floor, stepping up to the smoothed land lifted
        return Math.clamp(target - natural, 0.5f * up, 2 * up + GRABEN_FILL_MAX * lift / TALL_HORST);
    }

    /**
     * Format 77: tablelands. Uplifted flat-lying sedimentary rock is a layer cake of hard and soft beds: each hard bed
     * holds up a flat bench and breaks off at its edge in a cliff, so slopes weather into stairs of benches and cliffs
     * (the Colorado Plateau, the Grand Staircase), a lone hill keeps a flat top inside a cliff (a mesa, a butte), and
     * canyons step down their walls. Not on rugged ground standing well above the land's smooth height (ridges):
     * there a narrow crest just past a bed's top was raised a whole step into a spire. The beds dip gently across the
     * land. Only raises the ground, by at most a step, so it opens no pit, and the rock bands in the cliffs stay level.
     */
    private float tableland(double x, double z, double u, double v, float natural, float smooth) {
        float up = rise(u, v); // format 168: the beds rose with the land round a canyon, or the next one stood along its rim as a thin wall
        float share = cubic(sediment, u, v) * smoothstep((smooth - up - SEA_Y - TABLE_LOW) / (TABLE_HIGH - TABLE_LOW));
        // Format 107: over a dome the beds are bowed up by all it rose, far more than the worn land kept, so the land
        // cuts across them: each hard bed stands as a ridge dipping away from the core (a hogback), the soft beds
        // between as valleys, in rings round the granite core where the beds are worn through.
        float bowed = 0, ring = 0;
        for (Dome d : domes ? data.domes : List.<Dome>of()) {
            float lift = d.lift(u + 0.5, v + 0.5, w);
            if (lift <= 0) continue;
            bowed += d.metres() * lift / landMetresPerBlock;
            ring = Math.max(ring, smoothstep(lift / 0.1f) * (1 - smoothstep((lift - DOME_BEDS + 0.1f) / 0.1f)));
        }
        if (ring > 0) { // the next bed's top above the ground: 0 just outside an outcrop, a whole step just inside the next
            float base = SEA_Y + bowed, bed = (natural - base) / HOGBACK_STEP, k = (float) Math.floor(bed);
            float top = base + (k + smoothstep((bed - k) / HOGBACK_FACE)) * HOGBACK_STEP;
            natural += ring * HOGBACK_HEIGHT * Math.clamp(top - natural, 0, HOGBACK_STEP);
        }
        share *= 1 - ring; // bowed beds, not flat benches
        if (share <= 0.01f) return natural;
        share *= (1 - smoothstep(cubic(lakes, u, v) / 0.3f)) * (1 - smoothstep((natural - smooth - tableStep / 2) / (tableStep / 2)));
        float dip = SEA_Y + up + tableStep * fine(x, z, 2048, 81), bed = (natural - dip) / tableStep, k = (float) Math.floor(bed);
        float stair = dip + (k + smoothstep((bed - k) / TABLE_RISER)) * tableStep;
        float raise = share * Math.clamp(stair - natural, 0, tableStep);
        // Format 127: hard and soft beds. A real layer cake is not one rock repeated: thick hard beds (sandstones: the
        // Vermilion, White and Pink Cliffs) stand as tall cliffs, the soft beds between (shales) weather to talus slopes with
        // faint ledges. Each bed k (the same bed all along the plateau) is hard with CLIFF_SHARE's chance; a soft one keeps
        // CLIFF_LEDGES of its step. Uneven stairs, not even ones.
        // The topmost bed under a plateau's land is its caprock, always hard: the plateau stands because of it.
        boolean caprock = oneCliff && k + 1 == (float) Math.floor((cubic(plateauTop, u, v) + up - dip) / tableStep);
        return oneCliff ? natural + raise * (caprock || hash01((int) k * 0x2C1B3C6D + 913) < CLIFF_SHARE ? 1 : CLIFF_LEDGES) : natural + raise;
    }

    /**
     * Format 126: outliers. A tableland's cliff does not wear back evenly: where its caprock is cut through it retreats in
     * bays, and the pieces left standing on the plain in front keep the same caprock: buttes and small mesas (Monument
     * Valley, the Grand Staircase's outliers), the nearer ones still joined to the cliff as points. In front of an edge
     * where the land BUTTE_REACH cells round stands a bed or more higher, patches of 64- and 32-block noise rise to the
     * highest bed top below that land, flat-capped with near-vertical sides; fewer the farther from the cliff. Only
     * raises the ground, and not into lakes. Their caprock is hard: rockfall leaves their walls standing (relaxTile).
     */
    private float butte(double x, double z, double u, double v, float natural, float smooth) {
        if (natural < SEA_Y + 2) return natural;
        float[] cap = new float[1];
        float stand = butteShare(x, z, u, v, smooth, cap);
        return stand <= 0 || cap[0] - natural < tableStep / 2 ? natural : natural + stand * (cap[0] - natural);
    }

    /** Format 126: whether any cell round an n-block tile from real block (bx, bz) holds flat-lying beds (the warp moves cells under 2 cells). */
    private boolean plateauRockNear(int bx, int bz, int n) {
        int u0 = (int) Math.floor(originX + bx / (double) zoom / BLOCKS_PER_CELL) - 3, v0 = (int) Math.floor(originY + bz / (double) zoom / BLOCKS_PER_CELL) - 3;
        int cells = n / zoom / BLOCKS_PER_CELL + 8;
        for (int v = v0; v < v0 + cells; v++)
            for (int u = u0; u < u0 + cells; u++)
                if (sediment[cell(u, v)] > 0.01f) return true;
        return false;
    }

    /** Format 126: how much of a butte stands at (x, z), 0..1, and in cap[0] the caprock level it rises to. */
    private float butteShare(double x, double z, double u, double v, float smooth, float[] cap) {
        float share = cubic(sediment, u, v) * (1 - smoothstep(cubic(lakes, u, v) / 0.3f));
        if (share <= 0.01f) return 0;
        float e = BUTTE_REACH, hi = Math.max(Math.max(unraised(u + e, v), unraised(u - e, v)), Math.max(unraised(u, v + e), unraised(u, v - e))) + rise(u, v); // land raised round a canyon (168) is no cliff: buttes stood along its rim as a wall
        float near = smoothstep((hi - smooth - tableStep) / tableStep); // a cliff a bed or more tall stands within reach
        if (near <= 0) return 0;
        float dip = SEA_Y + rise(u, v) + tableStep * fine(x, z, 2048, 81); // the beds as tableland lays them
        cap[0] = dip + (float) Math.floor((hi - dip) / tableStep) * tableStep; // the plateau's caprock: the highest bed top under its land
        float n = fine(x, z, 64, 160) + 0.5f * fine(x, z, 32, 161);
        return share * Math.min(1, 2 * near) * smoothstep((n - BUTTE_RARE - 0.3f * (1 - near)) / BUTTE_EDGE); // sharp: cliffs round the cap
    }

    /**
     * Format 108: a tilted fault block (the Sierra Nevada, the Tetons). Where the crust behind a trench starts to
     * stretch, the unstretched block on the trench side breaks off along one great fault and tilts: its crest stands
     * over a steep scarp facing the stretched basins, its back slopes down toward the trench over TILT_BACK cells, as
     * tall as the crust beyond is stretched. Blocks run a few hundred blocks along the trench and die out at their ends.
     * Only raises the ground (rivers keep their channels and saw gorges through it), and not into lakes or the sea.
     */
    private float tiltBlock(double x, double z, double u, double v, float natural) {
        float dist = cubic(arcDist, u, v) + TILT_WANDER * fine(x, z, 256, 83), back = (dist - (TILT_CREST - TILT_BACK)) / TILT_BACK, scarp = TILT_SCARP / BLOCKS_PER_CELL; // the fault's trace wanders
        if (back <= 0 || dist >= TILT_CREST + scarp || natural < SEA_Y + 2) return 0;
        float e = 0.5f, du = cubic(arcDist, u + e, v) - cubic(arcDist, u - e, v), dv = cubic(arcDist, u, v + e) - cubic(arcDist, u, v - e);
        float len = (float) Math.max(hyp(du, dv), 1e-6), ahead = TILT_CREST + TILT_AHEAD - dist; // on away from the trench, past the crest
        float stretch = cubic(data.backArc, u + ahead * du / len, v + ahead * dv / len);
        float along = smoothstep((fine(x, z, 1024, 82) + 0.1f) / 0.3f); // blocks with ends, not one wall the length of the trench
        float onLand = smoothstep((natural - SEA_Y - 2) / 8) * (1 - smoothstep(cubic(lakes, u, v) / 0.3f));
        float up = Math.min(back, 1) * (1 - smoothstep((dist - TILT_CREST) / scarp)); // up the back, then over the scarp
        float peaks = 0.65f + 0.7f * (fine(x, z, 128, 84) + 0.5f * fine(x, z, 64, 85)); // summits and passes along the crest
        // The distance is only mapped behind trenches and falls from ~14 cells to 0 over a few cells at the map's edge: a crest
        // on that fall stands nowhere near 6.5 cells from a trench, squeezed to a thin wall.
        if (trueTilts) up *= 1 - smoothstep((len - TILT_TRUE) / (TILT_FALSE - TILT_TRUE));
        return TILT_HEIGHT * Math.min(1, 2 * stretch) * up * along * onLand * Math.max(0.3f, peaks);
    }

    /** Format 76: blocks the fault block at this column was lifted (0 in a basin); its rock layers go up as far. */
    private float faultUplift(double x, double z, double u, double v) {
        float stretch = cubic(data.backArc, u, v);
        if (stretch < 0.02f) return 0;
        float[] b = faultBlock(x, z, u, v, stretch);
        return b[0] * b[1];
    }

    /**
     * Format 76: {the block's full lift here, ending at a cross-fault where its fault dies out; 1 on its top, stepping
     * down across the scarp to 0 in the basin}. The scarp spans SCARP_BLOCKS whatever the spacing, which widens where
     * the distance to the trench changes slowly, or a far block's scarp came out a gentle ramp. Where a block ends is
     * picked on its middle line (the column stepped back across the strike to it), so a block stands or ends whole,
     * never cut lengthwise into a sliver ridge.
     */
    private float[] faultBlock(double x, double z, double u, double v, float stretch) {
        float dist = cubic(arcDist, u, v), e = 0.5f;
        float du = cubic(arcDist, u + e, v) - cubic(arcDist, u - e, v), dv = cubic(arcDist, u, v + e) - cubic(arcDist, u, v - e);
        float grad = (float) hyp(du, dv) / (2 * e);
        double phase = dist * BLOCKS_PER_CELL / HORST_SPACING + 0.25 * fine(x, z, 512, 79);
        float scarp = Math.max(0.02f, SCARP_BLOCKS * grad / HORST_SPACING); // in phase: blocks times phase per block
        float off = (float) Math.abs(phase - Math.rint(phase)), k = Math.clamp((off - HORST_HALF) / scarp, 0, 1) * SCARP_STEPS;
        float step = (float) Math.floor(k), down = Math.min(1, (step + smoothstep((k - step - 0.5f) / 0.5f)) / SCARP_STEPS);
        float lift = (HORST + (TALL_HORST - HORST) * smoothstep((stretch - 0.5f) / 0.4f)) * Math.min(1, 2 * stretch);
        // Blocks back to the middle line; none where the distance peaks between two trenches, as there it flips side to side
        double back = (phase - Math.rint(phase)) * HORST_SPACING / Math.max(grad, 0.05f) * smoothstep((grad - 0.1f) / 0.3f), len = Math.max(hyp(du, dv), 1e-6);
        return new float[]{lift * smoothstep((fine(x - back * du / len, z - back * dv / len, 512, 80) + 0.2f) / 0.1f), 1 - down};
    }

    /**
     * The lake's shores at a column near one (lakeness over 0.02, ly its level, sill a higher lake's when on the lip
     * between two): {ground, water, 1 if a salt flat}. Moved out of column() unchanged, to keep it small for the JIT.
     * floor: the lowest a dry column may be cut to (format 93: a river bank's, else Integer.MIN_VALUE). bare: the land
     * before the river cut or raised it. outlet: on the banks of a river running out below the lake, blocks the ring has fallen there; else 0.
     */
    private int[] lakeShore(float lakeness, float rain, float ly, float sill, int ground, int water, int floor, int bare, float outlet, double u, double v) {
        int salt = 0;
        if (!Float.isNaN(sill)) ground = Math.max(ground, Math.round(sill)); // the rock lip holding a higher lake above a lower one
        else if (!Float.isNaN(ly)) {
            // From format 22 water also fills any hollow below the surface inside the shore ring, so a lake one or
            // two cells across (a caldera's) is water, not a flat floor raised to its level.
            // From format 25 the shore band slopes: the ground there may rise from the water's edge up to
            // LAKE_SHORE_RISE blocks across the band, so a hill reaching the lake meets it as a slope, not a cut cliff.
            // From format 30 the lake's blurred outline, drawn on 32-block cells, may only cut land that barely rises
            // above it; a volcano or a range standing inside the outline is the lake's shore, not cut off along it.
            // From format 31 that limit is a ramp, not a line: the higher the land stands above the lake the less of it
            // the outline cuts, so a shore climbing past the limit rises as a slope, not a wall 40 blocks high.
            float kept = rampShores ? smoothstep((ground - ly) / LAKE_CUT_MAX) : solidShores && ground > ly + LAKE_CUT_MAX ? 1 : 0;
            boolean standing = kept >= 1;
            int uncut = ground;
            if (gentleShores && !standing && lakeness > SHORE_FULL && lakeness <= 0.5f) {
                ground = Math.min(ground, Math.round(ly - 1 + LAKE_SHORE_RISE * smoothstep((0.5f - lakeness) / (0.5f - SHORE_FULL))));
                ground = Math.round(ground + kept * (uncut - ground));
            }
            // From format 136 by the land before the river: where a river runs on into a lake's shallows, base level and levees hold
            // its banks at the water, so they stood dry, and from 134's deep floors as walls 25-40 blocks over them (seed 777, x -2880 z 2690).
            int below = drownedBanks ? Math.min(ground, bare) : ground;
            boolean flooded = !standing && (lakeness > 0.5f || simCalderas && lakeness > SHORE_FULL && below < (int) ly);
            if (flooded) {
                ground = below;
                // From format 134 the floor's depth under the water counts a block per LAKE_METRES, not per landMetresPerBlock as the
                // land's height does (a Como 400 m deep: 100 blocks, not 27); the shore stays where it was, never into the bedrock.
                if (deepLakes && ground < (int) ly - 1) ground = Math.max(MIN_Y + 8, Math.round((int) ly - 1 - ((int) ly - 1 - ground) * landMetresPerBlock / LAKE_METRES));
                ground = Math.min(ground, (int) ly - 1 - Math.max(0, Math.round((lakeness - 0.5f) * 8)));
                // From format 165 the floor climbs to a sill of rock at the edge: the ring leaves an outlet river's channel open (format
                // 73), and where that river had cut a gorge the lake ended in the air, a bare wall of water 19 blocks high over the
                // river, its floor 87 down (the gorge's bed, stretched by 134; a player, seed 777, x 8658 z 7636). Now it falls over rock.
                if (lakeSills) ground = Math.max(ground, (int) ly - (int) (SILL_DEPTH + SILL_SLOPE * Math.max(0, -pastShore(u, v, lakeness))));
                ground = Math.round(ground + kept * (uncut - ground)); // partly kept: dry land above the water, holding it in
                if (ground < (int) ly) water = Math.max(water, (int) ly);
            } else if (!gentleShores || lakeness <= SHORE_FULL || standing) {
                // The shore ring stands at the surface; past it the ground slopes down instead of ending in a wall
                // where an outlet canyon has cut the land below the lake.
                float taper = folds ? LAKE_TAPER * smoothstep((SHORE_FULL - lakeness) / (SHORE_FULL - 0.02f)) : 0;
                // From format 73 not across the channel of a river at or below the lake: the ring filled the outlet with a strip of
                // land between the lake and its river (the user: "the lakes borders cut the river"); now the lake spills
                // into it, a step from water to lower water.
                // From format 147 nor across an outlet river's banks: the ring stood them at the lake's level all along it, a
                // wall 9 blocks over the river running out below (seed 777, x 10309 z 12236: lake 102, river 93, bank 102).
                // From format 163 the lake keeps a rim there too, falling steeply to the river: it floods its shallows out to the
                // ring, and with no ring beside a gorge it stood up to 37 blocks over the gorge's sides with nothing to hold it.
                if (!(lakeOutlets && water != Column.NO_WATER && water <= ly)) ground = Math.max(ground, Math.round(ly - (outlet > 0 ? outlet : taper)));
                // Salt flats: a desert lake shrinks and leaves its old bed as a flat white crust around it.
                if (landforms && rain < SALT_RAIN && lakeness > 0.08f && !(outletRims && outlet > 0) && ground <= ly + SALT_RISE && (!folds || ground >= ly - SALT_RISE)) {
                    ground = (int) ly;
                    salt = 1;
                }
            }
            // From format 93 the shore slope stops at a river's banks: a river coming down into the lake stands above
            // it, and the ramp cut its banks to the lake's level, 2 blocks under the water running between them.
            if (water == Column.NO_WATER) ground = Math.max(ground, Math.min(uncut, floor));
        }
        return new int[]{ground, water, salt};
    }

    /** Blocks a lake's rim has fallen at an outlet river's bank, this far past the lake's edge: level for OUTLET_RIM blocks, then OUTLET_FALL a block. Before format 163 no rim. */
    private float outletRim(double u, double v, float lakeness) {
        if (!outletRims) return 1e6f;
        return Math.max(0.01f, (float) (pastShore(u, v, lakeness) - OUTLET_RIM) * OUTLET_FALL);
    }

    /** Blocks past the lake's edge (its share SHORE_FULL), by the share's slope here; below 0 inside the lake. */
    private double pastShore(double u, double v, float lakeness) {
        double du = cubic(lakes, u + 0.1, v) - cubic(lakes, u - 0.1, v), dv = cubic(lakes, u, v + 0.1) - cubic(lakes, u, v - 0.1);
        return (SHORE_FULL - lakeness) * 0.2 / Math.max(hyp(du, dv), 1e-4) * blocksPerCell;
    }

    /** x, z: unzoomed blocks. Large features are laid out in them; fine ones go through fine() and stay in real blocks. */
    private Column column(double x, double z) {
        return column(x, z, true);
    }

    /** ponds false: the ground as it would be without ponds, which is what a pond's rim is judged by. */
    private Column column(double x, double z, boolean ponds) {
        double u = warpU(x, z), v = warpV(x, z);
        float[] keep = new float[3];
        float natural = surfaceAt(x, z, u, v, keep), smooth = keep[0], shore = keep[1], rough = keep[2];
        // Scree: rock falling off a wall piles up at its foot. A few blocks away the ground stands far higher, while
        // on the other side it is gentle: a rubble apron, ragged at its edges.
        boolean scree = false;
        // From format 24 rock shatters most where the ground freezes and thaws through the year: more scree there.
        float screePatch = seasons ? SCREE_PATCH - SCREE_FROST * (frost(u, v, natural) - 0.5f) : SCREE_PATCH;
        if (folds && natural > SEA_Y + SCREE_ABOVE && fine(x, z, 16, 72) > screePatch) {
            double r = SCREE_REACH / (double) zoom;
            float up = 0, down = 0;
            for (int k = 0; k < 4; k++) { // four surfaces, mostly read from this square's (surfaceAt)
                double sx = x + (k == 0 ? r : k == 1 ? -r : 0), sz = z + (k == 2 ? r : k == 3 ? -r : 0);
                float d = surfaceAt(sx, sz, Double.NaN, Double.NaN, keep) - natural;
                up = Math.max(up, d);
                down = Math.max(down, -d);
            }
            scree = up > SCREE_RISE && down < up / 2;
        }
        int ground = Math.round(natural), water = Column.NO_WATER;

        int iu = (int) Math.round(u), iv = (int) Math.round(v);
        River river = riverAt(x, z, u, v);
        // From format 46, base level: no valley is cut below the water it drains to. The block-scale relief (ridges,
        // massif valleys, hills) knows nothing of rivers, and dug hollows beside them deeper than their water, leaving
        // rivers perched on thin levees above their own valley. Relief may still lower the land, but not below the
        // nearest river's surface plus a gentle grade away from it, nor below the planet's own surface.
        // From format 61 the raise fades out from BASE_FULL to BASE_FULL + BASE_FADE blocks off the bank: it ran out of
        // the river's reach in full, so a creek above a valley stood the land up to a flat table ending in a cliff.
        if (baseLevel && river != NO_RIVER && river.y >= SEA_Y) {
            float floor = Math.min(smooth, river.y + 1 + BASE_GRADE * Math.max(0, river.edge));
            if (baseFade && floor > ground) floor = ground + (floor - ground) * (1 - smoothstep((river.edge - BASE_FULL) / BASE_FADE));
            ground = Math.max(ground, Math.round(floor));
        }
        River valley = nearestRiver(u, v, Hydrology.GLACIATED, Hydrology.GLACIER_AREA);
        int ry = Math.max((int) Math.floor(river.y), SEA_Y - 1), vy = Math.max((int) Math.floor(valley.y), SEA_Y - 1), ice = Column.NO_WATER;
        // Ice Age glaciers left U-shaped troughs: flat floors, walls steepening upwards. Where they cut below today's
        // sea, it flooded them into fjords. In the coldest valleys glaciers still fill the trough.
        // Fjords are looked up on their own, so a side valley's higher floor never fills a fjord in.
        boolean inFjord = false;
        Cover cover = Cover.NONE;
        if (valley != NO_RIVER) {
            float width = 1 + 0.3f * noise(x, z, 256, 10), t = troughFraction(valley, width);
            if (glacierFlow && valley != NO_RIVER) { // a deep trough is a wide one: walls steep, not sheer
                float wide = Math.min(TROUGH_MAX, Math.max(1, TROUGH_SLOPE * (ground - vy - 1) / (troughWidth(valley) * width)));
                t /= wide;
            }
            // Cirque: where a glacier began, a wider bowl under a steep headwall instead of the trough's rounded end.
            if (landforms && valley.t == 0 && glacialHead[valley.cell]) {
                float bowl = t / CIRQUE_WIDTH;
                if (bowl < 1) ground = Math.min(ground, Math.round(vy + 1 + (ground - vy - 1) * bowl * bowl * bowl));
            }
            // Terminal moraine: a ridge of rubble across the valley where the Ice Age glacier ended; the river cuts it.
            if (landforms && t < 1 && valley.t > 0.75f && glacialEnd[valley.cell]) {
                float ridge = MORAINE_HEIGHT * smoothstep(1 - Math.abs(valley.t - 0.88f) / 0.1f) * (1 - t * t);
                if (ridge >= 1) {
                    ground += Math.round(ridge);
                    cover = Cover.GRAVEL;
                }
            }
            if (allTroughs) ground = Math.min(ground, troughCut(u, v, ground, width)); // every trough near, so overlaps blend
            if (t < 1) {
                if (!allTroughs) ground = Math.min(ground, trough(vy + 1, ground, t));
                float thick = glacierFlow ? glacier[valley.cell] + valley.t * (glacier[Math.max(0, data.receiver[valley.cell])] - glacier[valley.cell])
                        : Math.min(30, (GLACIER_MELT - temperature(u, v, vy + 1)) * 6);
                if (!iceSheets && valley.ice != Hydrology.FJORD && thick > 1 && (glacierFlow || bilinear(data.precipitation, u, v) >= GLACIER_MIN_RAIN))
                    ice = Math.round(vy + 1 + thick * (1 - 0.5f * t * t)); // a little convex, like a real glacier's surface
            }
        }
        // From format 78 a fjord's narrow head and branches have their trough too, near a big glacial valley or not
        River fjord = valley != NO_RIVER || fjordArea < Hydrology.GLACIER_AREA ? nearestRiver(u, v, Hydrology.FJORD, fjordArea) : NO_RIVER;
        float tf = troughFraction(fjord, (1 + 0.3f * noise(x, z, 256, 10)) * (fjordRim != null ? FJORD_HALF * FJORD_WALL : 1));
        if (tf < 1) {
            inFjord = fjordRim == null || tf * FJORD_WALL < 1;
            if (fjordRim != null) ground = fjordCut(fjord, ground, tf * FJORD_WALL);
            else ground = Math.min(ground, trough(SEA_Y - 2 - Math.min(40, 16 + 0.1f * (float) Math.sqrt(fjord.flow)), ground, tf));
            if (fjordArea < Hydrology.GLACIER_AREA && ice != Column.NO_WATER && ice < SEA_Y + FJORD_ICE) ice = Column.NO_WATER; // from 78 the sea took the trough: no ice hanging over it
        }
        float bank = 8 + 2 * river.half, drop = river.top - river.bottom, surface = river.y, plunge = 0; // surface: where the water really stands; plunge: a pool's depth under the bed
        boolean gorge = false, canyon = false, wetGorge = false;
        if (landforms && !inFjord && river != NO_RIVER) {
            // Waterfalls: a steep reach drops at one ledge instead of a block at a time. Its valley floor is lifted above
            // the ledge and cut down below it, fading out across three valley widths, so the pool above stays enclosed.
            boolean falls = falls(river, drop);
            if (falls && river.edge < 2 * bank) {
                float ledge = fallLedge(river, x, z, bank), ease = FALL_EASE * drop;
                // From format 143 a big drop may fall in tiers (Multnomah, Gullfoss): equal steps TIER_GAP of the reach apart,
                // still pools between them. One tier is the old single ledge.
                int tiers = tieredFalls ? tiers(river.cell, drop) : 1, past = 0;
                for (int i = 0; i < tiers; i++) if (river.t >= tierLedge(ledge, i, tiers)) past = i + 1;
                float first = tierLedge(ledge, 0, tiers), last = tierLedge(ledge, tiers - 1, tiers);
                float level = past == 0 ? river.top - ease * river.t / first : past == tiers ? river.bottom + ease * (1 - river.t) / (1 - last)
                        : river.top - ease - (drop - 2 * ease) * past / tiers;
                // From format 140 the land below the lip steps down only as wide as a gorge: lowered out to 2 banks, whole
                // hillsides beside a big fall sank 30 blocks (seed 777, x 1620 z 3036) once the rim no longer held them.
                float reach = trueBanks && level < river.y ? 4 + 1.2f * river.half : bank;
                float shift = (riverValleys ? Math.min(0, level - river.y) : level - river.y) * (1 - smoothstep((river.edge - reach) / reach)); // from 146 never up: heldBank holds the land at the pool above, the lift stood as a raised strip beside it
                natural += shift;
                ground += Math.round(shift);
                ry = Math.max((int) Math.floor(level), SEA_Y - 1);
                surface = level;
                if (rockFalls && past > 0 && (past == tiers || river.edge <= 0)) plunge = plunge(river, tierLedge(ledge, past - 1, tiers), drop / tiers); // a pool under each tier, past the banks only under the last (outer banks step down to the next tier sooner)
            }
            gorge = drop >= GORGE_MIN;
            canyon = !gorge && river.incision > 3;
            wetGorge = canyon && wetGorges && data.precipitation[river.cell] >= CANYON_RAIN;
            if (gorge) bank = gorgeBank(river);   // narrow, walls straight up from the water
            if (canyon) bank = wetGorge ? WET_GORGE_BANK + river.half + river.incision // steep and even: rain keeps no layered steps
                    : canyonBank(river); // wide, stepping down in benches
        }
        if (riverValleys && river != NO_RIVER && river.edge > 0 && surface >= SEA_Y && !inFjord && natural >= SEA_Y - 1) ground = heldBank(ground, surface, river.edge); // not a fjord or the sea floor: they filled with land
        // Alluvial fans: where a stream leaves its mountain valley for the dry plain it drops its gravel in a cone.
        if (landforms) for (Fan fan : deltasByCellFans.get(cell(iu, iv))) {
            double pu = wrapCells(u - fan.u) * blocksPerCell, pv = (v - fan.v) * blocksPerCell, d = hyp(pu, pv);
            double angle = Math.abs(Math.atan2(pu * fan.dirV - pv * fan.dirU, pu * fan.dirU + pv * fan.dirV));
            if (d >= fan.radius || angle > FAN_SPREAD) continue;
            float top = fan.apex - FAN_SLOPE * (float) d - 6 * smoothstep((float) (angle / FAN_SPREAD)) * (float) (d / fan.radius);
            if (top > ground) {
                ground = Math.round(top);
                natural = Math.max(natural, top);
                cover = Cover.GRAVEL;
            }
        }
        boolean inRiver = false;
        // Braided rivers: below the old glaciers, meltwater rivers spread wide and shallow over their gravel.
        boolean braided = landforms && river != NO_RIVER && (data.ice[river.cell] != 0 || seasons && seasonalFloods(river))
                && ice == Column.NO_WATER && !(iceSheets && glacier[river.cell] > 1) && !inFjord && !gorge; // braids start below the ice
        if (braided) {
            river = river.widened(BRAID_WIDTH);
            bank = 8 + 2 * river.half;
        }
        // From format 22 a river is at sea level across the coastal strip: a steep coastal river drops to the sea in a
        // fall where it reaches the strip, instead of running perched beside a dry beach.
        int bankRy = ry; // the banks keep the river's own height, so the water above the fall stays enclosed
        if (simCalderas && shore < MOUTH_SHORE) ry = (int) (surface = SEA_Y - 1);
        // From format 142 the banks hold the upper level only across the strip's inland half, where the water above the
        // fall is, down to the sea's by its middle: held all the way they stood as levees ~26 blocks over the sea, a
        // wall out into the water (a player's screenshot, x -229 z -137).
        if (mouthBanks && ry < bankRy) bankRy = Math.round(ry + (bankRy - ry) * smoothstep(2 * shore / MOUTH_SHORE - 1));
        if (!inFjord && river.edge < bank && natural >= SEA_Y - 1) { // at the mouth the sea takes over
            float low = landforms ? lowland(u, v) : 0;
            if (river.edge <= 0 && braided) { // shallow channels threading between gravel bars
                boolean bar = fine(x, z, 16, 43) + 0.5f * fine(x, z, 64, 44) > BRAID_BARS;
                // From format 52 the plain river's channel runs on down the middle: braiding starts at a cell's edge,
                // and a bed a block deep there met the channel above in a wall. Bars stand only on the shallows beside it.
                int core = deepBraids ? channelDepth(x, z, river.edge + river.half, river.half / BRAID_WIDTH) : 0;
                ground = Math.min(ground, core > 0 ? ry - 1 - core : bar ? ry : ry - 1);
                water = ry;
                cover = Cover.GRAVEL;
                inRiver = true;
            } else if (river.edge <= 0 || plunge >= 1) { // from 141 a plunge pool reaches past the banks
                ground = Math.min(ground, ry - 1 - (organic ? bedDepth(x, z, river.edge + river.half, river.half) : (int) Math.min(5, river.half / 4)) - Math.round(plunge));
                water = ry;
                inRiver = true;
            } else { // valley sides ease from just above the water back to the natural slope
                // The bank starts flush with the water (one block up on planets from before), then eases to the land.
                // A steep river climbs block by block, so its bank keeps a lip that high, or the water above spills over.
                float e = river.edge / bank, s = gorge ? (float) Math.sqrt(e) : canyon && !wetGorge ? benches(e) : smoothstep(e);
                int lip = landforms ? bankRy + Math.round(1.5f * drop / blocksPerCell * zoom) : ry + 1;
                // Never down from the water: where the land around lies lower, the bank is a flat floodplain at the water.
                // From format 20 that floodplain is only a levee: past PERCHED_HOLD blocks it eases down to the land.
                float down = perchedBanks ? smoothstep((river.edge - PERCHED_HOLD) / Math.max(1, bank - PERCHED_HOLD)) : 0;
                ground = Math.round(lip + (ground >= lip || !massifs ? s : down) * (ground - lip));
                if (landforms && (gorge || canyon) && (!wetGorge || crag(x, z, e))) cover = Cover.CLIFF; // walls that stand as bare rock
                else if (landforms && ground <= ry + BANK_RISE && river.edge < BANK_WIDTH) cover = Cover.BANK; // sand, gravel or mud at the water's edge
                // Oxbow lakes: loops the meandering river cut off, left as crescents of still water on its floodplain.
                if (low > 0.5f && river.flow > OXBOW_FLOW && river.edge > 3 && river.edge < 0.8f * bank && fine(x, z, 64, 48) > 0.35f
                        && (!flatOxbows || ground <= ry + OXBOW_RISE) // from format 51 only on the floodplain, not cut into a cliff
                        && oxbowAt(x, z, u, v).edge < 0) {
                    ground = ry - 2;
                    water = ry;
                }
            }
        }
        // From format 48 land the river left to the sea (just under its surface) but that rounds up to it is sea floor:
        // the sea floods only below its surface, so that half block stood as a dry line of sand between river and sea.
        // From format 50 the channel runs on past the coastline as deep as it was: the beach's ramp rises to the
        // surface at the coast, so a deep river ended against an underwater wall across its mouth.
        // A braided river's is the plain river's channel down its middle (from format 52; before, as deep as its widened shape).
        else if (openChannels && !inFjord && river.edge <= 0)
            ground = Math.min(ground, SEA_Y - 2 - (braided && deepBraids ? channelDepth(x, z, river.edge + river.half, river.half / BRAID_WIDTH)
                    : organic ? bedDepth(x, z, river.edge + river.half, river.half) : (int) Math.min(5, river.half / 4)));
        else if (openMouths && !inFjord && river.edge < BANK_WIDTH && ground == SEA_Y - 1) ground = SEA_Y - 2;

        if (wornSpurs && water == Column.NO_WATER && !inFjord && river.edge > 0 && river.edge < (deepCanyons && canyon ? CANYON_SPUR : SPUR_REACH) / 2 && surface >= SEA_Y - 1 && ground > SEA_Y) {
            int worn = spur(x, z, u, v, river, ground, surface);
            if (worn < ground - 2 && cover == Cover.CLIFF) cover = Cover.NONE; // soil on the rounded slope
            ground = worn;
        }

        // Deltas: the river drops its sediment as a low fan of marsh pushed out into the sea, crossed by channels.
        boolean marsh = false;
        DeltaSpot delta = lowlandRivers && !inFjord ? deltaAt(x, z, u, v) : null;
        if (delta != null && ground <= SEA_Y + 2) {
            if (delta.plain && delta.channel) {
                ground = Math.min(ground, SEA_Y - 2 - (organic ? bedDepth(x, z, delta.fromAxis, delta.channelHalf) : (int) (delta.channelHalf / 4)));
                water = SEA_Y - 1;
            } else if (delta.plain) {
                ground = Math.max(ground, fine(x, z, 32, 15) > 0.45f ? SEA_Y - 2 : SEA_Y); // pools among the reeds
                marsh = true;
            } else {
                ground = Math.max(ground, SEA_Y - 2 - Math.round(delta.beyondFront / DELTA_APRON));
            }
        }

        // Lakes: shores follow the blurred mask, and everything near a lake stands at least as high as its
        // surface, so lake water is always enclosed.
        float lakeness = cubic(lakes, u, v), rain = bilinear(data.precipitation, u, v);
        float ly = lakeness > 0.02f ? lakeLevel(iu, iv) : Float.NaN, sill = Float.NaN;
        if (nearestLakes && !Float.isNaN(ly)) {
            float[] near = nearestLake(u, v);
            ly = near[0];
            sill = near[1];
        }
        if (!Float.isNaN(ly)) { // the shores, in their own method: column() must stay under the JIT's 8,000 bytes
            int[] lake = lakeShore(lakeness, rain, ly, sill, ground, water, lakeBanks && river.edge > 0 && river.edge < 1.5f ? ry - 1 : Integer.MIN_VALUE, Math.round(natural),
                    outletBanks && river != NO_RIVER && river.edge > 0 && river.edge < bank && ry < ly - 1 ? outletRim(u, v, lakeness) : 0, u, v); // from 147 an outlet river's banks keep its own height
            ground = lake[0];
            water = lake[1];
            if (lake[2] != 0) cover = Cover.SALT;
        }
        // Dune seas in the driest deserts: long ridges across the wind (east-west here, so crests run north-south).
        if (landforms && !flatErgs && water == Column.NO_WATER && rain < DUNE_RAIN && ground > SEA_Y + 1 && cover == Cover.NONE) {
            float erg = smoothstep((DUNE_RAIN - rain) / 100) * smoothstep(noise(x, z, 512, 40) * 2 + 0.3f);
            if (erg > 0) {
                // x runs 4 times faster through a 4 times wider lattice: 32-block spacing east-west, 128 north-south,
                // and the lattice still repeats exactly around the planet. Cubed, so crests are sharp and troughs broad.
                float crest = 1 - Math.abs(noise(4 * x, z, 128, 41)), small = 1 - Math.abs(fine(x, z, 16, 42));
                ground += Math.round(erg * (DUNE_HEIGHT * crest * crest * crest + 1.5f * small));
            }
        }
        // Volcano summits, sharper than the cell grid can hold, and their craters. Craters hold lava while
        // active, rainwater once extinct; the pool sits well below the rim, so the crater always encloses it.
        int lava = Column.NO_WATER;
        boolean volcanic = false, crater = false; // crater: a crater or caldera holds this column's lake or lava
        for (Cone c : conesNear(x, z)) {
            double d = hyp(wrapBlocks(x - c.x), z - c.z);
            if (d >= (landforms ? c.radius + SPRING_MARGIN : c.reach())) continue;
            double dc = craterDistance(c, x, z, d); // from format 114 the crater's ragged edge
            float rim = dc < c.craterRadius ? craterRim(c) : 0, pool = rim - c.craterDepth * (c.caldera ? CALDERA_LAKE : 0.6f), wobble = rough * (1 + 0.02f * c.height);
            if (d < c.craterRadius && c.caldera) {
                // A flat floor under walls that steepen up to the rim; maybe a young cone rising from the lake as an island.
                float wall = smoothstep((float) (d / c.craterRadius - 0.7f) / 0.3f), floor = rim - c.craterDepth;
                ground = Math.round(floor + c.craterDepth * wall * wall + wobble * (0.3f + 0.7f * wall));
                if (hash01(Math.round(c.v.u() * 7919) ^ Math.round(c.v.v() * 104729) + 5) < CALDERA_ISLANDS) {
                    double ia = 2 * Math.PI * hash01(Math.round(c.v.u() * 31) + 7), ix = c.x + 0.4 * c.craterRadius * Math.cos(ia), iz = c.z + 0.4 * c.craterRadius * Math.sin(ia);
                    double e = hyp(wrapBlocks(x - ix), z - iz), ir = 0.3 * c.craterRadius;
                    if (e < ir) ground = Math.max(ground, Math.round(floor + c.craterDepth * 0.8f * (float) (1 - e / ir)));
                }
            } else if (dc < c.craterRadius && (realCraters || !(ownCraters && ground > coneY(c, x, z) + CRATER_OWN + (rampShores ? c.craterDepth : 0))) && !drowned(c)) {
                ground = pit(c, x, z, dc, ground, rim, wobble);
            } else if (d < c.reach() && !simCalderas) { // from format 22 the summit is sharpened in surface(), before the rivers
                float s = coneY(c, d) + wobble, fade = c.legacy ? 1 : smoothstep((float) ((c.reach() - d) / (0.1 * c.radius)));
                if (s > ground) ground = Math.round(ground + fade * (s - ground));
            }
            ground = Math.max(ground, domeY(c, x, z));
            for (float[] k : c.cinders) { // each a steep cone of ash with a crater, standing on the flank; rivers keep their course
                double e = hyp(wrapBlocks(x - k[0]), z - k[1]), cr = 0.3 * k[2];
                if (e >= k[2] || river.edge < 4 || water != Column.NO_WATER) continue;
                float rise = e < cr ? k[3] - 0.4f * k[3] * (1 - (float) (e * e / (cr * cr))) : k[3] * (float) ((k[2] - e) / (k[2] - cr));
                ground += Math.round(rise); // on the flank as it is: the cone leans with the slope it stands on
                volcanic = true;
            }
            // Fresh lava and ash near the top; plants have long since covered the lower flanks and extinct cones.
            volcanic |= d < c.radius * ((c.v.active() ? 0.35 : 0.12) + 0.08 * noise(x, z, 64, 7));
            if (landforms && c.v.active() && d > c.craterRadius) {
                // Lava flows: tongues of fresh basalt running down the flanks, each with a low levee of its own.
                double a = Math.atan2(z - c.z, wrapBlocks(x - c.x)) + 0.35 * noise(x, z, 64, 51) + 0.15 * noise(x, z, 32, 52); // flows wander downhill
                float tongue = noise(FLOW_RING * Math.cos(a), FLOW_RING * Math.sin(a), 16, 50); // the same noise all the way down a ray
                float reach = (float) (c.radius * (0.35 + 0.45 * Math.pow(Math.max(0, tongue), 0.7)));
                if (tongue > 0.15f && d < reach) {
                    volcanic = true;
                    // From format 93 not in a river's channel, as cinder cones never were: the levee's 2 blocks filled the
                    // water there, and beside a waterfall's lower pool the river above then spilled onto the dry lava.
                    if (!tongueRivers || water == Column.NO_WATER) ground += Math.round(2 * smoothstep((tongue - 0.15f) / 0.2f));
                }
            }
            // Hot springs on the lower flanks of young volcanoes: steaming pools ringed by terraces of sinter.
            if (ponds && landforms && (c.v.active() || c.v.hotspot() && c.v.age() < SPRING_AGE) && ground > SEA_Y + 2) {
                int gx = (int) Math.floor(x / SPRING_GRID), gz = (int) Math.floor(z / SPRING_GRID), cells = span / SPRING_GRID;
                for (int dz = -1; dz <= 1; dz++)
                    for (int dx = -1; dx <= 1; dx++) {
                        int key = Math.floorMod(gx + dx, cells) * 7919 + (gz + dz) * 104729 + 17;
                        if (hash01(key) > SPRING_CHANCE) continue;
                        double px = (gx + dx + 0.5) * SPRING_GRID, pz = (gz + dz + 0.5) * SPRING_GRID, out = hyp(wrapBlocks(px - c.x), pz - c.z);
                        if (noise(px, pz, 256, 53) < SPRING_FIELD) continue; // springs gather in geothermal basins
                        if (out < 0.3 * c.radius || out > c.radius - SPRING_MARGIN) continue; // on the lower flanks, rim and all
                        double r = hyp(wrapBlocks(x - px), z - pz), size = 2.5 + 2.5 * hash01(key + 1);
                        if (r >= size + 2) continue;
                        int level = gentleShores ? springLevel(key, px, pz, size) // the finished ground, level all round
                                : Math.round(landAt(px, pz)); // the pool's surface: the real ground at its middle, not the ideal cone
                        if (level == Integer.MIN_VALUE || level <= SEA_Y + 2 || nearCrater(px, pz)) continue; // not on the sea floor, nor in a crater
                        if (r < size) {
                            boolean geyser = hash01(key + 2) < GEYSER_SHARE && r < 1.2;
                            ground = level - (geyser ? 6 : 2);
                            water = level;
                            cover = Cover.SPRING;
                        } else { // the rim: sinter built up just above the water, so the pool never spills
                            ground = Math.max(ground, level + 1);
                            cover = Cover.SINTER;
                        }
                    }
            }
            if (dc < c.craterRadius && ground < pool && !drowned(c) && !(c.dome > 0 && c.v.active())) { // a dome plugs its vent: no lava lake
                crater = true;
                if (c.v.active() && pool > SEA_Y) lava = (int) pool;
                else water = Math.max(water, (int) pool);
            }
            for (Maar m : c.maars) { // from format 88, in their own methods (column() size)
                ground = maar(m, x, z, ground);
                int level = maarLake(m, x, z);
                if (level > ground && water == Column.NO_WATER) water = level;
            }
        }
        // Karst: rain dissolves limestone from below; the roof falls in as sinkholes, or as water-filled cenotes. From format
        // 96 a cenote is judged at its middle (rock, river, lake, rain), so each is whole: the columns only skip the dry lands.
        if (landforms && water == Column.NO_WATER && ground > SEA_Y + 3 && (variedCenotes ? ponds && rain > 0.8f * KARST_RAIN && river.edge > 10
                : rain > KARST_RAIN && river.edge > 10 && lakeness < 0.01f && Rock.of(data.rock[cell((int) Math.round(u), (int) Math.round(v))]) == Rock.BASIN)) {
            int[] k = karst(x, z, ground, rain);
            ground = k[0];
            water = k[1];
            if (k[2] != 0) cover = k[2] == 1 ? Cover.SCREE : Cover.CENOTE;
        }
        float spring = 0; // mm of rain an oasis's groundwater stands in for round its pool (format 95)
        if (ponds && folds && water == Column.NO_WATER && lava == Column.NO_WATER && ice == Column.NO_WATER && (rain > 0.8f * POND_RAIN || oases && oasisNear[cell((int) Math.round(u), (int) Math.round(v))])) { // the middle decides; this only skips the dry lands
            int[] p = pond(x, z, ground);
            ground = p[0];
            if (p[1] != Column.NO_WATER) { water = p[1]; cover = Cover.POND; }
            spring = p[2];
        }
        // Horns: four flat faces meeting in a point, cut back by the cirques around the summit.
        if (landforms && !(calderas && crater)) for (Horn horn : hornsByCell.get(cell((int) Math.floor(originX + 0.5 + x / (double) BLOCKS_PER_CELL),
                (int) Math.floor(originY + 0.5 + z / (double) BLOCKS_PER_CELL)))) {
            if (realCraters && hornOnCrater(horn)) continue;
            double dx = wrapBlocks(x - horn.x), dz = z - horn.z, ca = Math.cos(horn.angle), sa = Math.sin(horn.angle);
            double face = Math.max(Math.abs(dx * ca + dz * sa), Math.abs(dz * ca - dx * sa)) / HORN_RADIUS;
            if (face < 1) {
                ground += Math.round(horn.height * (float) Math.pow(1 - face, 1.6));
                // From format 28 a horn only raises the ground; a lake keeps its water up to the horn's foot, instead
                // of losing it inside the horn's square footprint.
                if (!nearestLakes) water = Column.NO_WATER;
            }
        }
        // Atolls: where an old volcano has sunk in warm sea, the reef that fringed it kept growing up to the surface.
        for (Atoll a : atollsNear(x, z)) {
            double d = hyp(wrapBlocks(x - a.x), z - a.z), ring = a.radius * (1 + 0.15 * noise(x, z, 64, 37));
            float half = REEF_HALF * (1 + 0.4f * noise(x, z, 32, 38)), off = (float) Math.abs(d - ring);
            if (off < half) ground = fine(x, z, 32, 39) > -0.25f ? SEA_Y + 1 : SEA_Y - 2;         // reef crest, sandy islets on it
            else if (d < ring) ground = SEA_Y - 4 - Math.round(3 * smoothstep((off - half) / 20));   // the lagoon, floored with coral sand
            else if (off < half + REEF_FRONT) ground = Math.max(ground, SEA_Y - 2 - Math.round(2 * (off - half))); // the steep reef front
        }
        if (lava != Column.NO_WATER && lava <= ground) lava = Column.NO_WATER; // a neighbouring cone buried this crater
        if (lava != Column.NO_WATER) water = Column.NO_WATER;
        if (water != Column.NO_WATER && water <= ground) water = Column.NO_WATER; // a lake shore or a cone dammed a channel
        // From format 27 glacier ice is one smooth surface over the land: it fills valleys and bowls, merges where
        // glaciers meet and slopes down to its edges, leaving ridges bare; at a lake or the sea it ends in a low cliff.
        if (iceSheets) {
            float top = cubic(iceTop, u, v);
            if (concave && top > ground - ICE_EDGE) { float g0 = cubic(groundY, u, v); top += concave(u, v, g0) - g0; } // format 118: the ice bent with the land under it, or it stood as a dome ending in a wall
            // From format 55 at most ICE_DRAPE thick: a cell's ice was one level sheet at the planet's height, and the block
            // relief cuts the rock ~30 blocks below that, so the ice stood up over it as a dome. Now it lies on the mountain.
            if (drapedIce && !blurredIce) top = Math.min(top, ground + ICE_DRAPE); // from 56 in relaxTile, over the blurred rock
            // A cell is coarse: its mean may be cold while its valley floors lie far lower and warmer. Ice thins out and
            // ends where the summer down here is too warm for it, as real snouts end at 11-15 °C summers.
            if (top > ground + 1) {
                float summer = temperature(u, v, ground) + bilinear(data.amplitude, u, v);
                top = ground + (top - ground) * smoothstep((ICE_SUMMER_MAX - summer) / 4);
            }
            // From format 31 the sheet thins toward a lake across its shore band, down to a calving front a few blocks
            // high, instead of keeping its full height to the water's edge as a cliff of ice dozens of blocks tall.
            if (rampShores && !Float.isNaN(ly) && top > ly + ICE_FRONT)
                top = ly + ICE_FRONT + (top - ly - ICE_FRONT) * smoothstep((SHORE_FULL - lakeness) / (SHORE_FULL - 0.02f));
            boolean lake = water != Column.NO_WATER && lakeness > SHORE_FULL;
            if (wetBanks) top = ground + (top - ground) * (1 - craterHeat(x, z)); // from 38 an erupting crater melts its ice away
            // Over a river the ice must stand above the water or the river stays open: a thin snout never lies below it.
            boolean over = top > ground + 1 && (water == Column.NO_WATER || top >= water + 2);
            ice = over && !lake && ground >= SEA_Y - 1 ? Math.round(top) : Column.NO_WATER;
        }
        if (ice <= ground || lava != Column.NO_WATER) ice = Column.NO_WATER;
        // From format 40, below the snow line on the ice the summer melts the snow off and the glacier shows bare blue
        // ice, streaked with the rock it carries: dark stripes running down the flow where the debris of each valley wall
        // joined the ice (medial moraines), and a rubble band along its thin edges (lateral moraines).
        if (flowingIce && iceSheets && ice != Column.NO_WATER && temperature(u, v, ice) + bilinear(data.amplitude, u, v) > ICE_BARE) {
            float axis = Math.abs(valley.edge + valley.half + MORAINE_WANDER * fine(x, z, 64, 90)); // real blocks from the trough's centreline
            boolean medial = valley != NO_RIVER && merged[valley.cell] && axis < MORAINE_HALF;
            cover = medial || edgeRubble(x, z, ice - ground) ? Cover.MORAINE : Cover.BARE_ICE;
        }
        if (ice != Column.NO_WATER) water = Column.NO_WATER; // the river runs out from under the snout
        if (water == Column.NO_WATER && lava == Column.NO_WATER && ice == Column.NO_WATER && ground < SEA_Y - 1) water = SEA_Y - 1;
        ground = Math.clamp(ground, MIN_Y + 1, MAX_Y - 2);
        water = Math.min(water, MAX_Y - 1); // NO_WATER stays NO_WATER; a glacier on the highest peaks stops at the build limit
        lava = Math.min(lava, MAX_Y - 1);
        ice = Math.min(ice, MAX_Y - 1);
        // Rock layers bend gently under plains and fold hard inside mountain ranges, where plates collided.
        int fold = Math.round(fine(x, z, 512, 5) * (12 + 0.1f * Math.max(0, ground - SEA_Y)) + fine(x, z, 64, 6) * 4);
        if (foldedStrata && folds) fold += strataFold(x, z, u, v);
        if (grabens) fold -= Math.round(faultUplift(x, z, u, v)); // a raised block carries its rock layers up with it
        // Province edges interfinger over a few dozen blocks instead of following the warped cell outline.
        Rock rock = Rock.of(data.rock[cell((int) Math.round(u + 0.4 * noise(x, z, 32, 8)), (int) Math.round(v + 0.4 * noise(x, z, 32, 9)))]);
        // From format 140 at the water the river really has: held at its level before it fell to the sea across the coastal
        // strip, the banks stood as a thin wall over the beach and the river's mouth (a player's screenshot, x 391 z -151).
        if (!trueBanks) surface = river.y();
        if (concave && water == Column.NO_WATER && river != NO_RIVER && river.edge() > 0 && river.edge() < 2 && surface >= SEA_Y)
            ground = Math.max(ground, (int) (levelBanks ? Math.floor(surface + BANK_PAD) : Math.ceil(river.y()))); // format 118: the bent land, then a glacial trough, left a bank under the water beside it; from 129 level with the water (which fills to floor(river.y)) unless the river nearly reaches the next block, not a block over it on every river
        // From format 38 a river waters its banks from below: through a desert it runs in a green strip (the Nile), wider
        // and greener the bigger the river.
        float big = wetBanks && river != NO_RIVER ? (float) Math.sqrt(Math.min(1, river.flow() / RIPARIAN_FLOW)) : 0;
        float banks = (big > 0 ? RIPARIAN_MM * big * (1 - smoothstep(Math.max(0, river.edge()) / (RIPARIAN_REACH * big))) : 0) + spring;
        Biome biome = marsh && ground >= SEA_Y - 2 ? marsh(x, z, u, v) : biome(x, z, u, v, Math.max(organic && !(landforms && smooth < SEA_Y && ground >= SEA_Y) ? Math.min(ground, smooth) : ground, ice), banks);
        if (spring > OASIS_MM / 2) biome = Biome.OASIS; // its own trees and grass, whatever forest the climate would grow on that water; the drier fringe takes the climate's
        if (richBiomes && water != Column.NO_WATER && water >= ground) {
            if ((inRiver || smoothCones && lakeness > SHORE_FULL) && water >= SEA_Y) biome = winterLook(u, v, temperature(u, v, water)) < 0 ? Biome.FROZEN_RIVER : Biome.RIVER; // from 42 lakes too: one water colour
        } else if (richBiomes && !marsh && ice == Column.NO_WATER && ground <= SEA_Y + (shoreKinds ? DUNE_TOP : 2) && shore > -0.25f && shore < 0.25f) {
            Beach look = beach(x, z, u, v, ground, shore, biome, cover);
            biome = look.biome;
            cover = look.cover;
        }
        if (forestVariety && cover == Cover.CLIFF && (biome == Biome.BADLANDS || biome == Biome.WOODED_BADLANDS || biome == Biome.DESERT))
            biome = Biome.ERODED_BADLANDS; // canyon walls
        if (scree && river.edge > SCREE_RIVER && cover == Cover.NONE && water == Column.NO_WATER && lava == Column.NO_WATER && ice == Column.NO_WATER) cover = Cover.SCREE;
        if (ashFall && cover == Cover.NONE && !volcanic && water == Column.NO_WATER && ice == Column.NO_WATER && ground > SEA_Y + 1 && ash(x, z)) cover = Cover.ASH;
        if (ignimbrites && cover == Cover.NONE && cubic(tuff, u, v) > 0.5f) cover = Cover.IGNIMBRITE;
        return new Column(ground, water, lava, ice, biome, fold, volcanic, rock, cover);
    }

    /**
     * Blocks below the shallowest bed, at this distance from a channel's axis: deepest along the middle and
     * shelving up to the banks, with pools and shallow bars along its length. Wide rivers run deeper.
     */
    /** Depth below the water of a channel half blocks wide, 0 beyond it: bedDepth, or the flat bed of planets before organic rivers. */
    private int channelDepth(double x, double z, float fromAxis, float half) {
        return fromAxis >= half ? 0 : organic ? bedDepth(x, z, fromAxis, half) : (int) Math.min(5, half / 4);
    }

    /** Format 141: how hard a cell's rock is to wear down, 0-1: crystalline and folded rock hard, arc lavas less, basin sediment soft. */
    private float hardness(int c) {
        Rock r = Rock.of(data.rock[c]);
        return r == Rock.CRATON || r == Rock.OROGEN ? 1 : r == Rock.OCEANIC ? 0.9f : r == Rock.ARC ? 0.7f : r == Rock.BASIN ? 0.2f : 0.5f;
    }

    /** Format 141: hardness lost from the reach's rock to its receiver's: water leaving hard rock for soft wears the soft away below and falls. */
    private float rockStep(int c) {
        int r = data.receiver[c];
        return r < 0 ? 0 : hardness(c) - hardness(r);
    }

    /**
     * Format 141: waterfalls gather where a river leaves hard rock for soft (a fall line: the Piedmont onto the coastal
     * plain), and soft-over-hard reaches rarely fall: FALL_CHANCE by the hardness lost, within 0.1-0.9.
     */
    /**
     * Format 143: how many tiers the falls of the reach from cell c, dropping this far, come down in: some big ones stay
     * one tall leap, and falls to the sea stay one (a pool between tiers over the low coast had its banks stand as walls).
     */
    private int tiers(int c, float drop) {
        int r = data.receiver[c];
        return drop < TIER_MIN || r < 0 || riverLevel[r] < SEA_Y + TIER_SEA ? 1 : 1 + (int) (hash01(c + 2) * (drop >= TIER_THREE ? 3 : 2));
    }

    /** Format 143: the lip of tier i of k: the first at the falls' own lip, the rest TIER_GAP apart below it (none above: the valley floor above a lip is lifted, and coastal falls stood pillars in the sea). */
    private static float tierLedge(float ledge, int i, int k) {
        return Math.clamp(ledge + i * TIER_GAP, 0.15f, 0.9f);
    }

    /** Whether the reach a river column lies on, dropping this many blocks, falls at a ledge. */
    private boolean falls(River river, float drop) {
        return drop >= FALL_MIN && (hash01(river.cell) < (rockFalls ? fallChance(river.cell) : FALL_CHANCE) || drop >= FALL_ALWAYS);
    }

    /**
     * A waterfall's lip at this column, as a share of its reach. The banks keep the upper level a little past the lip: a
     * rock rim beside the falls, so the pool above never spills sideways where the lip line crosses the block grid at a
     * slant. The lip itself curves upstream in the middle, where the water wears it back fastest: a horseshoe, not a weir.
     */
    private float fallLedge(River river, double x, double z, float bank) {
        float side = Math.clamp((river.edge + river.half) / (2 * bank), 0, 1);
        float bare = (rockFalls && rockStep(river.cell) >= ROCK_LIP ? 0.5f : 0.35f + 0.3f * hash01(river.cell + 1)) - 0.12f * (1 - side * side) + 0.05f * noise(x, z, 32, 30);
        float ledge = bare + (river.edge > 0 ? (riverValleys ? rimShare(river) : FALL_RIM) * (trueBanks ? Math.max(0, 1 - river.edge / RIM_REACH) : 1) : 0); // from 140 tapering off the water: in full out to 2 banks it stood over the pool below as a wall (a player, x 363 z 141)
        // From format 145 a bank column inside the last tier's plunge pool, past the river's own lip, is the pool: held at the
        // upper level as the rim it stood as a one-block pillar 12 blocks over the pool round it (the player's waterfall, x 358
        // z 144). The rim keeps the pool above from spilling onto dry land; spilling into the pool below is the waterfall.
        if (poolRims && rockFalls && river.edge > 0) {
            float drop = river.top - river.bottom, lip = Math.clamp(bare, 0.15f, 0.9f);
            int k = tieredFalls ? tiers(river.cell, drop) : 1;
            if (river.t >= tierLedge(lip, k - 1, k) && plunge(river, tierLedge(lip, k - 1, k), drop / k) >= 1) return lip;
        }
        return Math.clamp(ledge, 0.15f, 0.9f);
    }

    /**
     * Format 144: a cave behind a waterfall's curtain. The spray wears the cliff back under the lip, softer rock faster,
     * so the water falls clear in front of a hollow you can walk into from the plunge pool's edge (Seljalandsfoss). Under
     * the last ALCOVE_DEPTH blocks of the pool above the first lip (the middle deepest, within the river and ALCOVE_SIDE past its
     * banks): the lowest y of air, one over the pool below, times 16 plus ALCOVE_HEIGHT; 0 for none. The generator carves it,
     * leaving ALCOVE_ROOF blocks of rock under the pool above: columns hold no air under rock.
     */
    public int alcove(int bx, int bz) {
        if (!alcoves) return 0;
        double x = bx / (double) zoom, z = bz / (double) zoom, u = warpU(x, z), v = warpV(x, z);
        River river = riverAt(x, z, u, v);
        float drop = river.top - river.bottom;
        if (river == NO_RIVER || river.edge > ALCOVE_SIDE || !falls(river, drop) || hash01(river.cell + 3) >= ALCOVE_CHANCE + rockStep(river.cell)) return 0;
        float ledge = fallLedge(river, x, z, 8 + 2 * river.half), ease = FALL_EASE * drop;
        int tiers = tieredFalls ? tiers(river.cell, drop) : 1, p = 0, r = data.receiver[river.cell]; // p: the first lip only, a tier's own plunge pool fills the cliff under the next
        if (river.t >= tierLedge(ledge, p, tiers) || r < 0) return 0;
        float len = (float) hyp(wrap(r % w - river.cell % w), r / w - river.cell / w) * blocksPerCell;
        float into = (tierLedge(ledge, p, tiers) - river.t) * len, across = (river.edge + river.half) / (river.half + ALCOVE_SIDE);
        float step = (drop - 2 * ease) / tiers, low = p == tiers - 1 ? river.bottom + ease : river.top - ease - step * (p + 1);
        if (step < ALCOVE_MIN || into >= ALCOVE_DEPTH * (1 - across * across)) return 0;
        return (Math.max((int) Math.floor(low), SEA_Y - 1) + 1) * 16 + ALCOVE_HEIGHT;
    }

    /** Format 146: FALL_RIM's share of the reach cut to RIM_BLOCKS: on tiered falls the rim ran as far as the next lip, walling in every pool. */
    private float rimShare(River river) {
        int c = river.cell, r = data.receiver[c];
        return r < 0 ? FALL_RIM : Math.min(FALL_RIM, RIM_BLOCKS / ((float) hyp(wrap(r % w - c % w), r / w - c / w) * blocksPerCell));
    }

    /**
     * Format 146: base level (format 46) again after the glacial troughs and the falls, at the water the river really
     * has. A trough's floor falls evenly between cells while its river comes down in steps, so the pools stood over the
     * floor beside them, held in by banks raised as levees: a wall either side all down the river (x -15396 z -545: a pool
     * at 228, the floor beside it 215-219, the bank 239). Now the land beside a river stands at least at its water plus
     * BASE_GRADE a block, fading out from BASE_FULL to BASE_FULL + BASE_FADE: a river terrace, not a levee.
     */
    private static int heldBank(int ground, float surface, float edge) {
        float floor = surface + 1 + BASE_GRADE * edge;
        return floor <= ground ? ground : Math.round(ground + (floor - ground) * (1 - smoothstep((edge - BASE_FULL) / BASE_FADE)));
    }

    /**
     * Format 150: the ridge between two rivers that nearly touch. Each river cut its own valley and the strip left between
     * them stood as a rock fin 26 blocks tall and a few wide (a player's screenshot, x -8292 z -197). Slopes fed by a
     * stream at each foot wear to a parabola whose height goes with the square of its width (hillslope creep), so a thin
     * one is a low rounded spur falling to a point where the rivers meet, and a wide one stands as it was.
     */
    private int spur(double x, double z, double u, double v, River river, int ground, float surface) {
        float low = lowland(u, v);
        double ru = u + wander(x, z, low, 11, 16, 70, 71, 76), rv = v + wander(x, z, low, 12, 17, 72, 73, 77);
        double[] to = new double[4]; // 0-1 the way to the first river, 2-3 to the one just found
        nearestRiver(ru, rv, (byte) 0, WILD_CREEK_AREA, to);
        to[0] = to[2];
        to[1] = to[3];
        River far = nearestRiver(ru, rv, (byte) 0, WILD_CREEK_AREA, to).widened(1 + 0.5f * low);
        if (far != NO_RIVER && (data.ice[far.cell] != 0 || seasons && seasonalFloods(far)) && far.top - far.bottom < GORGE_MIN) far = far.widened(BRAID_WIDTH); // as column() draws it
        float near = river.edge, other = Math.max(0, far.edge), wide = near + other;
        boolean deep = deepCanyons && river.incision > 3;
        float full = deep ? SPUR_REACH : SPUR_FULL, reach = deep ? CANYON_SPUR : SPUR_REACH;
        if (far == NO_RIVER || wide >= reach) return ground;
        float worn = (surface * other + Math.max(far.y, SEA_Y - 1) * near) / wide + 4 * near * other / SPUR_ROUND;
        if (worn >= ground) return ground;
        float share = (1 - smoothstep((wide - full) / (reach - full))) * smoothstep((float) (-(to[0] * to[2] + to[1] * to[3]) - SPUR_OPPOSITE) / 0.4f)
                * (1 - smoothstep(cubic(lakes, u, v) / 0.02f)); // not a lake's rim: it holds the water in
        return Math.min(ground, heldBank(Math.round(ground + (worn - ground) * share), surface, near)); // never under the nearer river's water
    }

    private float fallChance(int c) {
        return Math.clamp(FALL_CHANCE + FALL_ROCK * rockStep(c), 0.1f, 0.9f);
    }

    /**
     * Format 141: the falling water digs a round pool at the foot of the falls, wider than the river, centred a little
     * below the lip; deeper the taller the fall and the softer the rock below. Its depth under the bed at this column.
     */
    private float plunge(River river, float ledge, float drop) {
        float radius = river.half + POOL_WIDEN, along = (river.t - ledge) * blocksPerCell - 0.5f * radius, across = river.edge + river.half;
        float d2 = (along * along + across * across) / (radius * radius);
        int r = data.receiver[river.cell];
        return d2 >= 1 || r < 0 ? 0 : Math.min(POOL_MAX, POOL_SHARE * drop) * (1.25f - 0.5f * hardness(r)) * (1 - d2);
    }

    private int bedDepth(double x, double z, float fromAxis, float half) {
        float across = 1 - (fromAxis / half) * (fromAxis / half); // 1 on the axis, 0 at the bank
        float deepest = Math.min(12, 1.5f + half / 3);
        float pools = 1 + 0.45f * fine(x, z, 64, 28) + 0.2f * fine(x, z, 16, 29);
        return Math.max(0, Math.round(across * deepest * pools));
    }

    /** A horn: a pyramid peak where cirques ate into a summit from three or four sides. Unzoomed blocks. */
    private record Horn(double x, double z, double angle, float height) {}

    /** Glacier heads and ends along the Ice Age valleys, and horns on the highest glaciated summits. */
    private void glacialForms() {
        for (int c = 0; c < w * h; c++) {
            if (data.ice[c] == 0 || data.flow[c] <= Hydrology.GLACIER_AREA) continue;
            int up = mainDonor[c], r = data.receiver[c];
            glacialHead[c] = up < 0 || data.ice[up] == 0 || data.flow[up] <= Hydrology.GLACIER_AREA;
            glacialEnd[c] = r >= 0 && data.metres[r] >= 0 && data.ice[r] == 0;
        }
        for (int c = 0; c < w * h; c++) {
            if (data.ice[c] == 0 || data.metres[c] < HORN_METRES) continue;
            boolean top = true;
            for (int dy = -2; dy <= 2 && top; dy++)
                for (int dx = -2; dx <= 2; dx++) if ((dx != 0 || dy != 0) && data.metres[cell(c % w + dx, c / w + dy)] >= data.metres[c]) top = false;
            if (!top) continue;
            Horn horn = new Horn(wrapBlocks((c % w - originX) * BLOCKS_PER_CELL), (c / w - originY) * BLOCKS_PER_CELL, hash01(c) * Math.PI / 2, HORN_HEIGHT);
            for (int dy = -2; dy <= 2; dy++)
                for (int dx = -2; dx <= 2; dx++) hornsByCell.add(cell(c % w + dx, c / w + dy), horn);
        }
    }

    /** Which coasts get cliffs and which barrier islands; spread a cell out to sea so both sides of a shore agree. */
    private void coastTypes() {
        for (int g = 0; g < w * h; g++) {
            if (data.metres[g] < 0) continue;
            Rock r = Rock.of(data.rock[g]);
            boolean hard = r == Rock.CRATON || r == Rock.OROGEN || r == Rock.ARC || r == Rock.OCEANIC;
            float hills = 0; // the shore ramp flattens the coast itself: judge it by the ground just behind
            for (int dy = -2; dy <= 2; dy++)
                for (int dx = -2; dx <= 2; dx++) hills = Math.max(hills, data.metres[cell(g % w + dx, g / w + dy)]);
            if (hard && hills > CLIFF_METRES) cliffy[g] = 1;
            if (!hard && hills < BARRIER_METRES && data.temperature[g] > 0) barriers[g] = 1; // sea ice grinds them away
        }
        for (float[] f : new float[][]{cliffy, barriers}) {
            float[] src = f.clone();
            for (int g = 0; g < w * h; g++) {
                if (data.metres[g] >= 0) continue;
                int x = g % w, y = g / w;
                for (int dy = -1; dy <= 1; dy++)
                    for (int dx = -1; dx <= 1; dx++) f[g] = Math.max(f[g], src[cell(x + dx, y + dy)]);
            }
            blur3x3(f);
        }
    }

    /**
     * Rivers on dry uplands cut canyons: the drier and higher the plateau, the deeper. Levels are then made to never
     * rise downstream, so canyon water always runs downhill and meets the open river at its mouth without a step up.
     */
    /** Format 74: a wet gorge's wall is wooded, with bare crags where it stands steepest, mid-wall (the Taurus, the Verdon). */
    private boolean crag(double x, double z, float e) {
        return fine(x, z, 32, 78) > 4 * Math.abs(e - 0.5f) - 0.6f;
    }

    /** Format 118: each cell's valley floor (the lowest river level round it) and top (the highest land round it, plus the valleys' relief). */
    /** Format 127: the highest smooth land within PLATEAU_REACH cells of each cell (a square, in two passes). */
    private void plateauTops() {
        float[] rows = new float[w * h];
        plateauTop = new float[w * h];
        for (int g = 0; g < w * h; g++) {
            float hi = 0;
            for (int d = -PLATEAU_REACH; d <= PLATEAU_REACH; d++) {
                int c = Math.floorMod(g % w + d, w) + g / w * w;
                hi = Math.max(hi, groundY[c] - (raised == null ? 0 : raised[c])); // as before a canyon raised it
            }
            rows[g] = hi;
        }
        for (int g = 0; g < w * h; g++) {
            float hi = rows[g];
            for (int d = -PLATEAU_REACH; d <= PLATEAU_REACH; d++) hi = Math.max(hi, rows[g % w + Math.clamp(g / w + d, 0, h - 1) * w]);
            plateauTop[g] = hi;
        }
    }

    private void feet() {
        footY = new float[w * h];
        topY = new float[w * h];
        for (int g = 0; g < w * h; g++) {
            int x = g % w, y = g / w;
            float lo = riverLevel[g], hi = groundY[g];
            for (int dy = -CONCAVE_REACH; dy <= CONCAVE_REACH; dy++)
                for (int dx = -CONCAVE_REACH; dx <= CONCAVE_REACH; dx++) {
                    int k = Math.floorMod(x + dx, w) + Math.clamp(y + dy, 0, h - 1) * w;
                    if (groundY[k] > SEA_Y) lo = Math.min(lo, riverLevel[k]); // the sea is no valley floor
                    hi = Math.max(hi, groundY[k]);
                }
            footY[g] = Math.max(lo, SEA_Y);
            topY[g] = hi; // the smooth surface's tops: summits keep their height
        }
    }

    /**
     * Format 118: concave mountains. The cells' smooth surface swells over a range like a dome, steepest half-way down;
     * real ranges are concave: wide valley floors and gentle foothills, slopes steepening upward into rocky walls and
     * sharp tops (rivers widen their floors, frost and rockfall steepen the heights). The land between the valley floor
     * round and the top round is bent to that profile (a power of its height above the floor); summits keep their
     * height. Never below the local river's level, so the floors flatten at their river and no water stands above its
     * banks; not on flat-lying beds (their stairs shape them) nor round lakes.
     */
    private float concave(double u, double v, float natural) {
        float foot = cubic(footY, u, v), span = cubic(topY, u, v) - foot;
        if (natural <= foot || span <= CONCAVE_MIN) return natural;
        float share = smoothstep((span - CONCAVE_MIN) / (CONCAVE_FULL - CONCAVE_MIN)) * (1 - smoothstep(cubic(lakes, u, v) / 0.3f))
                * (1 - cubic(sediment, u, v) * smoothstep((cubic(groundY, u, v) - SEA_Y - TABLE_LOW) / (TABLE_HIGH - TABLE_LOW)));
        float t = Math.min(1, (natural - foot) / span), shaped = foot + span * (float) Math.pow(t, CONCAVE_POWER);
        return natural + share * (shaped - natural);
    }

    /**
     * Format 123: jagged crests. A real high range's crest is a saw of summits and cols a kilometre or two apart, where
     * the heads of valleys from both sides bite into it (the Himalaya's, the Alps'); Valleys' 4-block points and their
     * smoothing left smooth crests rising to one summit (49 summits in 224 blocks where the real ranges have 77-142).
     * Crests are where the valleys' relief stands over its mean 16 blocks round; there 32- and 16-block noise raises
     * summits and lowers cols, fading in from 60 blocks over the sea. Not over lakes. A narrower band (8 blocks round,
     * 16-block noise) raised the crest line alone and stood it up as a comb of thin teeth (the user: "why these ridges are spiky").
     * From format 153 the noise is gentler and the strongest crests are drawn up by their own height over the land round
     * (aretes, where glaciers bite into a ridge from both sides): rock ridges over gentle, snowy valleys.
     */
    private float crest(double x, double z, double u, double v, float natural) {
        float above = natural - SEA_Y;
        if (above < CREST_ABOVE) return 0;
        double e = CREST_REACH;
        float around = 0.25f * (valleyGrid.at(x + e, z) + valleyGrid.at(x - e, z) + valleyGrid.at(x, z + e) + valleyGrid.at(x, z - e));
        float over = valleyGrid.at(x, z) - around, crest = smoothstep(over / CREST_SHARP);
        if (crest <= 0) return 0;
        float share = smoothstep((above - CREST_ABOVE) / CREST_ABOVE) * (1 - smoothstep(cubic(lakes, u, v) / 0.3f));
        float jag = fine(x, z, 32, 150) + 0.5f * fine(x, z, 16, 151);
        if (!gentleSlopes) return crest * share * CREST_JAG * jag;
        float arete = ARETE * over * Math.min(1, over / ARETE_FULL);
        return share * (crest * GENTLE_JAG * jag + arete / (1 + arete / ARETE_MAX));
    }

    private void canyons() {
        Integer[] byHeight = new Integer[w * h];
        for (int g = 0; g < byHeight.length; g++) byHeight[g] = g;
        Arrays.sort(byHeight, (a, b) -> Float.compare(groundY[a], groundY[b])); // receivers mostly come first
        for (int g : byHeight) {
            int r = data.receiver[g];
            if (!Float.isNaN(lakeY[g])) { // a river entering a lake ends at its surface, not on its floor
                riverLevel[g] = Math.max(groundY[g], lakeY[g]);
                continue;
            }
            float below = r >= 0 ? Math.max(riverLevel[r], SEA_Y - 1) : groundY[g], level = Math.max(groundY[g], below);
            float rain = data.precipitation[g];
            if (r >= 0 && data.flow[g] >= CREEK_AREA && groundY[g] > SEA_Y + CANYON_HEIGHT && (rain < CANYON_RAIN || wetGorges) && data.ice[g] == 0) {
                // Cut in from where the river leaves the plateau: never below the reach downstream, so the canyon
                // deepens by the river's own fall with every cell upstream, as real canyons grow headward.
                float want = Math.min(CANYON_MAX, CANYON_CUT * (groundY[g] - SEA_Y - CANYON_HEIGHT));
                float dry = smoothstep((CANYON_RAIN - rain) / 150), big = smoothstep(data.flow[g] / (4 * CREEK_AREA));
                // From format 128 flat-lying sandstone and limestone stand in canyon walls in wetter country too (the Blue
                // Mountains, the Grand Canyon's runoff from wet highlands): on tableland the cut fades out only by TABLE_CANYON_RAIN.
                if (tableCanyons && sediment != null)
                    dry = Math.max(dry, sediment[g] * smoothstep((groundY[g] - SEA_Y - TABLE_LOW) / (TABLE_HIGH - TABLE_LOW)) * smoothstep((TABLE_CANYON_RAIN - rain) / 500));
                // From format 74 rain does not stop the cut on limestone and marble: water sinks into them instead of
                // wearing the slopes back, so a river steepened by uplift cuts a gorge whose walls stand (the Tarn, the
                // Verdon, the Taurus). Only steep reaches cut, so the gorge starts at a knickpoint and grows headward.
                float cut = want * dry * big;
                if (wetGorges && (data.rock[g] == Rock.BASIN.ordinal() || data.rock[g] == Rock.OROGEN.ordinal())) {
                    float steep = smoothstep((groundY[g] - groundY[r] - WET_GORGE_STEEP) / WET_GORGE_STEEP);
                    // Above its steep reach the gorge shallows a little per cell, as the knickpoint eats back into the plateau
                    cut = Math.max(cut, Math.min(want, Math.max(want * steep * big, groundY[r] - riverLevel[r] - WET_GORGE_TAPER)));
                }
                level = Math.max(below, groundY[g] - cut);
            }
            riverLevel[g] = level;
        }
    }

    /** Blocks from a steep reach's water to its gorge's rim. From format 168 wider the deeper: 60 blocks straight up left thin blades between channels. */
    private float gorgeBank(River river) {
        return 4 + 1.2f * river.half + (deepCanyons ? GORGE_WALL * river.incision : 0);
    }

    /** Blocks from a dry canyon's water to its rim: wide, stepping down in benches. */
    private float canyonBank(River river) {
        return 12 + 2 * river.half + (deepCanyons ? CANYON_WALL : 1.5f) * river.incision;
    }

    /**
     * Format 168: the Grand Canyon is deep because its plateau rose while the river held its level and sawed down. canyons()
     * only cuts, never under the sea, so on low plateaus a canyon was ~10 blocks deep, 25 a deep one, and read as a terraced
     * valley (the user: "it doesnt feel like a canyon in game"). Now the land round each canyon rises by its depth times
     * CANYON_RISE, easing out over CANYON_RISE_REACH cells; the rivers keep their level, side creeks ride up with the land
     * and saw down to the canyon near its rim. Lakes, ice and the coast stay where they are. Returns each cell's rise.
     */
    private float[] raiseCanyons() {
        float[] rise = new float[w * h];
        for (int g = 0; g < w * h; g++) {
            float cut = groundY[g] - riverLevel[g];
            if (cut <= 6 || !Float.isNaN(lakeY[g])) continue; // a real canyon, not a river between low banks
            float up = Math.min(CANYON_RISE_MAX, CANYON_RISE * cut) * smoothstep((cut - 6) / 8);
            for (int dy = -CANYON_RISE_REACH; dy <= CANYON_RISE_REACH; dy++)
                for (int dx = -CANYON_RISE_REACH; dx <= CANYON_RISE_REACH; dx++) {
                    int y = g / w + dy;
                    if (y < 0 || y >= h) continue;
                    int c = cell(g % w + dx, y);
                    rise[c] = Math.max(rise[c], up * (1 - smoothstep((float) (Math.hypot(dx, dy) - 1.5) / (CANYON_RISE_REACH - 1.5f))));
                }
        }
        for (int pass = 0; pass < 2; pass++) blur3x3(rise);
        Integer[] byHeight = new Integer[w * h];
        for (int g = 0; g < w * h; g++) {
            byHeight[g] = g;
            double near = 9; // cells to the nearest lake, ice or sea
            for (int dy = -4; rise[g] > 0 && dy <= 4; dy++)
                for (int dx = -4; dx <= 4; dx++) {
                    int y = g / w + dy;
                    if (y < 0 || y >= h) continue;
                    int c = cell(g % w + dx, y);
                    if (data.metres[c] < 0 || !Float.isNaN(lakeY[c]) || data.ice[c] != 0) near = Math.min(near, Math.hypot(dx, dy));
                }
            rise[g] *= smoothstep((float) (near - 1.5) / 2.5f);
        }
        Arrays.sort(byHeight, (a, b) -> Float.compare(groundY[a], groundY[b])); // receivers mostly come first
        float[] cap = new float[w * h], creek = new float[w * h], old = riverLevel.clone();
        Arrays.fill(cap, Float.MAX_VALUE);
        for (int i = w * h - 1; i >= 0; i--) { // down the rivers: a creek rides up with the land, never over the water it comes from
            int g = byHeight[i], r = data.receiver[g];
            creek[g] = (1 - smoothstep((data.flow[g] - CREEK_AREA) / (5 * CREEK_AREA))) * (1 - smoothstep((groundY[g] - old[g] - 3) / 5));
            cap[g] = Math.min(cap[g], old[g] + rise[g] * creek[g]);
            if (r >= 0) cap[r] = Math.min(cap[r], cap[g]);
        }
        for (int g : byHeight) { // and back up: it saws down to the canyon over a few cells, to join its river at its level (hanging over it, it spilled on the banks)
            int r = data.receiver[g];
            if (r >= 0 && cap[g] > old[g]) riverLevel[g] = Math.max(old[g], Math.min(cap[g], riverLevel[r] + Math.max(old[g] - old[r], CANYON_HANG * creek[r])));
        }
        for (int g = 0; g < w * h; g++) groundY[g] += rise[g];
        return rise;
    }

    /** Blocks the smooth land rose here round a canyon (format 168), and its height without that. */
    private float rise(double u, double v) {
        return raised == null ? 0 : bilinear(raised, u, v);
    }

    private float unraised(double u, double v) {
        return cubic(groundY, u, v) - rise(u, v);
    }

    /** The height the climate goes by: the land's before its canyon raised it, so the biomes stay as they were. */
    private float climateY(double u, double v, float y) {
        float up = rise(u, v);
        return up <= 0 ? y : Math.max(y - up, Math.min(y, cubic(groundY, u, v) - up));
    }

    /**
     * Coasts by rock and relief. Hard rock on high ground meets the sea in cliffs, with deep water at their foot and
     * sea stacks standing off them. Soft, low coasts get a sandy barrier island offshore, broken by inlets, with a
     * shallow lagoon behind it. Elsewhere the plain beach stays.
     */
    private float coast(double x, double z, double u, double v, float shore, float natural) {
        float cliff = cubic(cliffy, u, v) * smoothstep((noise(x, z, 256, 31) + 0.35f) / 0.3f); // cliffs come and go along a coast
        float inland = cubic(groundY, u, v) - SEA_Y, barrier = cubic(barriers, u, v) * (1 - cliff) * smoothstep(noise(x, z, 512, 36) * 2);
        inland = Math.max(inland, CLIFF_HEIGHT * 0.5f); // cliffs stand on the hills behind the flattened shore
        if (softBars && shore < 0 && (cliff <= 0.05f || shore <= -0.3f)) return sandbar(x, z, -shore, natural, barrier * (1 - smoothstep(cliff / 0.05f)));
        if (cliff > 0.05f) {
            float height = Math.min(CLIFF_HEIGHT * cliff * (0.7f + 0.3f * noise(x, z, 64, 35)), inland);
            if (shore > 0) return Math.max(natural, SEA_Y - 1 + height * smoothstep(shore / 0.03f));
            if (!wornStacks && -shore < STACK_REACH && fine(x, z, 16, 32) > STACK_NOISE) return SEA_Y - 1 + 0.8f * height; // a sea stack
            float floor = Math.min(natural, SEA_Y - 2 - 8 * cliff * smoothstep(-shore / 0.05f));      // deep water at the foot
            return wornStacks ? floor + seaStack(x, z, shore, SEA_Y - 1 + 0.8f * height - floor) : floor;
        }
        if (barrier > 0.3f && shore < 0) {
            float out = -shore;
            if (Math.abs(out - BARRIER_AT) < BARRIER_HALF && noise(x, z, 128, 33) > -0.55f) // the island, cut by inlets
                return SEA_Y + 0.5f + 1.5f * Math.max(0, fine(x, z, 16, 34));               // with low dunes
            if (out < BARRIER_AT) return Math.min(natural, SEA_Y - 2 - 1.5f * smoothstep(out / BARRIER_AT)); // the lagoon
        }
        return natural;
    }

    /**
     * Format 171: blocks a sea stack stands over the sea floor, tall: as high as it gets. The waves wear a stack from all
     * sides, so it narrows upward from a broad foot to a broken top, and a thin one has been worn lower than a thick one.
     * Before, the ground jumped to one height wherever the noise passed STACK_NOISE: a flat-topped tower with sheer walls
     * (the user's screenshot, x 15244 z 2362).
     */
    private float seaStack(double x, double z, float shore, float tall) {
        float out = smoothstep((STACK_REACH + shore) / 0.04f), core = fine(x, z, 16, 32) - STACK_FOOT;
        if (out <= 0 || core <= 0) return 0;
        float worn = core / (1 - STACK_FOOT), rough = 1.5f * fine(x, z, 4, 176) + 3 * fine(x, z, 8, 177); // blocks: a tall one is no spikier than a low one
        return out * Math.max(0, tall * Math.min(1, STACK_STEEP * worn) + rough * smoothstep(4 * worn));
    }

    /**
     * Format 148: a barrier island is sand the waves heaped up from the sea floor, so it slopes into the water on both
     * sides, and at an inlet or where the soft coast ends its crest dips under and runs on as a shoal. Before, a band of
     * the coast was set to 1-3 blocks over the sea and cut off at its edge: a slab with walls 4 blocks tall (a player's
     * screenshot, x 31 z -2577). out: how far offshore, in land-mask units; soft: 0-1, how much of a barrier coast it is.
     */
    private float sandbar(double x, double z, float out, float natural, float soft) {
        soft = smoothstep((soft - 0.15f) / 0.3f);
        if (soft <= 0) return natural;
        float lagoon = Math.min(natural, SEA_Y - 2 - 1.5f * smoothstep(out / BARRIER_AT)); // shallow behind the island, back to the open sea floor past it
        natural += (lagoon - natural) * soft * (1 - smoothstep((out - BARRIER_AT) / BARRIER_HALF));
        float whole = soft * smoothstep((noise(x, z, 128, 33) + 0.7f) / 0.3f), off = out - BARRIER_AT;
        float crest = SEA_Y + BAR_CREST + 1.5f * Math.max(0, fine(x, z, 16, 34)) - BAR_DIVE * (1 - whole);
        return Math.max(natural, crest - (off > 0 ? BAR_SEA * off : -BAR_LAGOON * off));
    }

    /**
     * Gullies: every mountainside is veined with small valleys running straight downhill, the way runoff cuts them.
     * Stripes across the local slope, each grid point's own wave turned to the slope it sits on and blended with its
     * neighbours', so the grooves follow the mountain's shape and branch where slopes meet. Two sizes, in real blocks.
     */
    private float gullies(double x, double z, double u, double v, float above) {
        double e = 0.05; // cells: the slope of the planet's own surface, in blocks per real block
        double gu = (cubic(groundY, u + e, v) - cubic(groundY, u - e, v)) / (2 * e * blocksPerCell);
        double gv = (cubic(groundY, u, v + e) - cubic(groundY, u, v - e)) / (2 * e * blocksPerCell);
        double steep = hyp(gu, gv);
        if (steep < 0.05) return 0;
        double px = -gv / steep, pz = gu / steep; // across the slope: the gullies run perpendicular to this
        float depth = (float) Math.min(GULLY_DEPTH, GULLY_DEPTH * steep * 4) * smoothstep((above - 20) / 40);
        return depth * (gullyWaves(x, z, px, pz, GULLY_WIDE, 60) + 0.35f * gullyWaves(x, z, px, pz, GULLY_NARROW, 61));
    }

    private final ThreadLocal<long[]> lastSpring = ThreadLocal.withInitial(() -> new long[]{Long.MIN_VALUE, 0}); // spring key, its level

    /**
     * A hot spring's pool level: the finished ground at its middle, or MIN_VALUE where the ground around it is not
     * level enough to hold a pool behind a low sinter rim. Like pondLevel, the last answer is kept per thread.
     */
    private int springLevel(int key, double px, double pz, double size) {
        long[] last = lastSpring.get();
        if (last[0] == key) return (int) last[1];
        Column mid = column(px, pz, false);
        int level = mid.ground();
        if (mid.water() != Column.NO_WATER || mid.lava() != Column.NO_WATER || mid.ice() != Column.NO_WATER) level = Integer.MIN_VALUE;
        for (int k = 0; k < 8 && level != Integer.MIN_VALUE; k++) {
            double a = k * Math.PI / 4;
            int rim = column(px + (size + 1) * Math.cos(a), pz + (size + 1) * Math.sin(a), false).ground();
            if (rim < level - 1 || rim > level + SPRING_TILT) level = Integer.MIN_VALUE; // the sinter rim would stand as a tower
        }
        last[0] = key;
        last[1] = level;
        return level;
    }

    /** Rain over what the land needs to stay out of dryness (Köppen), at real block (x, y, z): below 0.5 desert, below 1 steppe. */
    public float aridity(int realX, int realZ, float y) {
        double x = realX / (double) zoom, z = realZ / (double) zoom, u = warpU(x, z), v = warpV(x, z);
        float t = localTemperature(x, z, u, v, y), rain = bilinear(data.precipitation, u, v) * (1 + 0.12f * noise(x, z, 256, 24) + 0.06f * noise(x, z, 64, 25));
        float s = bilinear(data.summerRain, u, v), need = 20 * t + (s >= 0.7f ? 280 : s >= 0.3f ? 140 : 0);
        return need <= 0 ? 10 : rain / need;
    }

    /**
     * Sinkholes where rain dissolves limestone from below: {ground, water or NO_WATER, 1 where the fallen roof lies bare, 2 a cenote's water}.
     * Before format 96 every cenote was the same sheer shaft with its water 4 blocks under each column's own ground. From 96
     * they come in Hall's (1936) kinds from the Yucatan: (A) a jug, a small hole over a wide chamber, here a narrow deep well
     * (a column holds no overhang); (B) a cylinder, sheer walls down to the water (Ik Kil, the Sacred Cenote); (C) an
     * aguada, an old one whose walls fell in, a shallow basin with sloping banks; (D) a half-fallen cave, reached down the
     * rubble of its roof. Cylinders and caves may keep a mound of that rubble standing out of the water. The water table
     * stays near sea level, so the higher the rim the deeper the shaft. Each takes one level from the lowest of its rim, and
     * a berm closes the rim as round a pond, so none spills; the outline wanders.
     */
    private int[] karst(double x, double z, int ground, float rain) {
        int water = Column.NO_WATER, rubble = 0;
        int gx = (int) Math.floor(x / KARST_GRID), gz = (int) Math.floor(z / KARST_GRID), cells = span / KARST_GRID;
        for (int dz = -1; dz <= 1; dz++)
            for (int dx = -1; dx <= 1; dx++) {
                int key = Math.floorMod(gx + dx, cells) * 7919 + (gz + dz) * 104729; // repeats around the planet
                if (hash01(key) > KARST_CHANCE * smoothstep((rain - KARST_RAIN) / 600)) continue;
                double px = (gx + dx + 0.2 + 0.6 * hash01(key + 1)) * KARST_GRID, pz = (gz + dz + 0.2 + 0.6 * hash01(key + 2)) * KARST_GRID;
                if (maars && !conesNear(px, pz).isEmpty()) continue; // from format 88: lava over the limestone; a sinkhole dug beside a maar's lake (x 15631 z 11347)
                double d = hyp(wrapBlocks(x - px), z - pz);
                if (variedCenotes && hash01(key + 5) < CENOTE_SHARE) {
                    int kind = (int) (4 * hash01(key + 6)); // 0 jug, 1 cylinder, 2 aguada, 3 half-fallen cave
                    double r = CENOTE_SIZE[kind] * (0.6 + 0.8 * hash01(key + 3)) / zoom;
                    if (d >= 1.5 * r + POND_BERM + 1) continue;
                    double a = Math.atan2(z - pz, wrapBlocks(x - px)), shore = cenoteShore(px, pz, r, a);
                    if (d >= shore + POND_BERM) continue;
                    int lo = karstSite(key, px, pz, r, true);
                    if (lo == Integer.MIN_VALUE) continue;
                    int level = lo - (kind == 2 ? 2 + Math.round(hash01(key + 4)) : Math.round(Math.min(CENOTE_DEEPEST, 3 + CENOTE_TABLE * (lo - SEA_Y)) * (0.7f + 0.6f * hash01(key + 4))) + (kind == 0 ? 4 : 0));
                    if (d >= shore) { // the berm
                        ground = Math.max(ground, level);
                        continue;
                    }
                    double t = d / shore;
                    int floor = level - Math.max(1, (int) Math.round((2 + 5 * hash01(key + 9)) * Math.sqrt(1 - t * t)));
                    if (kind == 2 && t > 0.4) floor = Math.max(floor, level - 1 + (int) Math.round((lo + 2 - level) * Math.pow((t - 0.4) / 0.6, 1.3))); // banks sloping to the water
                    if (kind == 3 && t > 0.3 && Math.cos(a - 2 * Math.PI * hash01(key + 10)) > 0.5) { // the fallen roof: a rubble ramp down to the water
                        int ramp = level - 1 + (int) Math.round((lo - level + 1) * (t - 0.3) / 0.7);
                        if (ramp > floor) { floor = ramp; rubble = 1; }
                    }
                    if (kind % 2 == 1 && t < 0.45 && hash01(key + 11) < CENOTE_MOUND) { // the roof's rubble, piled where it fell: an islet
                        int mound = level + 2 - (int) Math.round(8 * (t / 0.45) * (t / 0.45));
                        if (mound > floor) { floor = mound; rubble = 1; }
                    }
                    ground = Math.min(ground, floor);
                    if (ground < level) { water = level; rubble = 2; } // the generator hangs vines over it
                    continue;
                }
                double radius = 3 + 4 * hash01(key + 3);
                if (d >= radius || variedCenotes && karstSite(key, px, pz, radius, false) == Integer.MIN_VALUE) continue;
                int depth = 4 + Math.round(8 * hash01(key + 4));
                if (!variedCenotes && hash01(key + 5) < CENOTE_SHARE && rain > CENOTE_RAIN) { // a sheer shaft down to the water table
                    water = ground - 4;
                    ground -= depth + 4;
                } else ground -= Math.round(depth * (float) Math.pow(1 - d * d / (radius * radius), 0.7)); // a bowl
            }
        return new int[]{ground, water, rubble};
    }

    /** A cenote's shore, blocks from its middle in direction a: about r, wandering by a third in lobes and bays. */
    private double cenoteShore(double px, double pz, double r, double a) {
        return r * (1 + 0.3 * fine(px + 12 * Math.cos(a), pz + 12 * Math.sin(a), 16, 107) + 0.15 * fine(px + 6 * Math.cos(a), pz + 6 * Math.sin(a), 4, 108));
    }

    private final ThreadLocal<long[]> lastKarst = ThreadLocal.withInitial(() -> new long[]{Long.MIN_VALUE, 0}); // sinkhole key, its rim

    /**
     * Format 96: whether a sinkhole is there, judged at its middle (limestone, wet enough, no river, lake or the sea near),
     * and for a cenote the lowest ground round its rim (16 points on its wandering shore), or MIN_VALUE where there is none.
     * Its neighbouring columns ask in turn, so the last answer is kept per thread.
     */
    private int karstSite(int key, double px, double pz, double r, boolean cenote) {
        long[] last = lastKarst.get();
        if (last[0] == key) return (int) last[1];
        double cu = warpU(px, pz), cv = warpV(px, pz);
        int lo = Rock.of(data.rock[cell((int) Math.round(cu), (int) Math.round(cv))]) != Rock.BASIN || cubic(lakes, cu, cv) > 0.01f
                || riverAt(px, pz, cu, cv).edge < r + 10 || bilinear(data.precipitation, cu, cv) < (cenote ? CENOTE_RAIN : KARST_RAIN) ? Integer.MIN_VALUE : Integer.MAX_VALUE;
        for (int k = 0; cenote && lo != Integer.MIN_VALUE && k < 16; k++) {
            double a = k * Math.PI / 8, s = cenoteShore(px, pz, r, a) + 0.5;
            Column c = column(px + s * Math.cos(a), pz + s * Math.sin(a), false);
            double sx = px + s * Math.cos(a), sz = pz + s * Math.sin(a); // and no river near its rim: a river's columns keep their own ground, so its banks would break the berm
            lo = c.water() != Column.NO_WATER || c.lava() != Column.NO_WATER || c.ice() != Column.NO_WATER || c.ground() < SEA_Y + 4
                    || riverAt(sx, sz, warpU(sx, sz), warpV(sx, sz)).edge < 12 ? Integer.MIN_VALUE : Math.min(lo, c.ground());
        }
        last[0] = key;
        last[1] = lo;
        return lo;
    }

    /**
     * Ponds: small hollows in wet, level ground hold rainwater. The level sits a block under the lowest point of the
     * rim, only level rims get one, and a low berm closes the rim, so a pond never spills. Everything that decides
     * whether a pond is there is read at its middle, so each pond is whole or absent. From format 95 the same pools are
     * oases in desert where springs rise (oasisField), in a ring of green their water keeps alive. Returns the ground,
     * the water (NO_WATER outside a pool) and the mm of rain the spring stands in for.
     */
    private int[] pond(double x, double z, int ground) {
        int water = Column.NO_WATER;
        float green = 0;
        int gx = (int) Math.floor(x / POND_GRID), gz = (int) Math.floor(z / POND_GRID), cells = span / POND_GRID;
        for (int dz = -1; dz <= 1; dz++)
            for (int dx = -1; dx <= 1; dx++) {
                int key = Math.floorMod(gx + dx, cells) * 6007 + (gz + dz) * 92639 + 17; // repeats around the planet
                if (hash01(key) > (oases ? OASIS_CHANCE : POND_CHANCE)) continue;
                double px = (gx + dx + 0.2 + 0.6 * hash01(key + 1)) * POND_GRID, pz = (gz + dz + 0.2 + 0.6 * hash01(key + 2)) * POND_GRID;
                double d = hyp(wrapBlocks(x - px), z - pz), radius = (4 + 6 * hash01(key + 3)) / zoom;
                if (d >= (oases ? OASIS_FAR / zoom : radius + POND_BERM)) continue;
                double cu = warpU(px, pz), cv = warpV(px, pz);
                float wet = bilinear(data.precipitation, cu, cv), seep = oases ? bilinear(oasisField, cu, cv) : 0;
                if (seep == 0 && d >= radius + POND_BERM) continue;
                if (hash01(key) > Math.max(POND_CHANCE * smoothstep((wet - POND_RAIN) / 800), OASIS_CHANCE * seep) || cubic(lakes, cu, cv) > 0.01f
                        || !conesNear(px, pz).isEmpty() || riverAt(px, pz, cu, cv).edge < radius + POND_BERM + (seep > 0 ? 1 : 4)) continue; // an oasis may lie by its wadi's creek
                // Oases differ: a long lake between dunes in a thin line of trees, a small pool with a tree or two on bare damp
                // ground, a broad lake in a thick belt of palms. Each takes its own size, stretch and heading; the green belt
                // widens with the water that feeds it and narrows along a long lake.
                if (seep > 0) radius = (OASIS_SMALL + (OASIS_BIG - OASIS_SMALL) * hash01(key + 3) * hash01(key + 3)) / zoom;
                double shore = seep > 0 ? shore(key, px, pz, radius, Math.atan2(z - pz, wrapBlocks(x - px))) : radius; // blocks from the middle to the water's edge this way
                int level = pondLevel(key, px, pz, radius, seep > 0);
                if (level == Integer.MIN_VALUE) continue;
                if (seep > 0) level++; // a spring keeps it brim-full: flush with the lowest rim, which the berm still closes
                if (seep > 0) // the green reaches as far as the water does under the sand, out from the shore: in lobes and clumps, not a ring
                    green = Math.max(green, OASIS_MM * (1 - smoothstep((float) Math.max(0, d - shore - POND_BERM)
                            / (OASIS_REACH * (OASIS_BELT + (1 - OASIS_BELT) * (float) Math.sqrt(Math.max(0, radius * zoom - OASIS_SMALL) / (OASIS_BIG - OASIS_SMALL) / oasisStretch(key)) * (0.7f + 0.6f * hash01(key + 9)))
                               * (1 + 0.6f * fine(x, z, 32, 103) + 0.25f * fine(x, z, 8, 104))))));
                if (d >= shore + POND_BERM) continue;
                int depth = 2 + Math.round(2 * hash01(key + 4));
                if (d >= shore) { // the berm
                    ground = Math.max(ground, level);
                    continue;
                }
                ground = Math.min(ground, level - Math.max(1, Math.round(depth * (float) Math.sqrt(1 - d * d / (shore * shore)))));
                water = level;
            }
        return new int[]{ground, water, Math.round(green)};
    }

    /**
     * An oasis pool's shore, blocks from its middle (px, pz) in direction a: an ellipse of the pool's own stretch and heading
     * (round to OASIS_STRETCH + 1 times as long as wide, the area kept), whose radius swings with direction (broad lobes,
     * small bays), so each pool has its own outline yet stays one piece, and its berm still closes all round.
     */
    private double oasisStretch(int key) { // how many times as long as wide; the green belt narrows with it, a strip along a long lake
        return 1 + OASIS_STRETCH * hash01(key + 7);
    }

    private double shore(int key, double px, double pz, double radius, double a) {
        double stretch = oasisStretch(key), along = a - Math.PI * hash01(key + 8);
        double ellipse = radius / Math.sqrt(Math.cos(along) * Math.cos(along) / stretch + stretch * Math.sin(along) * Math.sin(along));
        return ellipse * Math.max(0.5, 1 + OASIS_LOBES * fine(px + 16 * Math.cos(a), pz + 16 * Math.sin(a), 16, 105) + OASIS_BAYS * fine(px + 8 * Math.cos(a), pz + 8 * Math.sin(a), 4, 106));
    }

    private final ThreadLocal<long[]> lastPond = ThreadLocal.withInitial(() -> new long[]{Long.MIN_VALUE, 0}); // pond key, its level

    /**
     * A pond's water level, or MIN_VALUE where it can't hold one: a block under the lowest of eight points on its rim,
     * judged on the finished ground (rivers and valleys cut), dry and level all round, with no gully under the middle.
     * The neighbouring columns of a pond ask in turn, so the last answer is kept per thread.
     */
    private int pondLevel(int key, double px, double pz, double radius, boolean oasis) {
        long[] last = lastPond.get();
        if (last[0] == key) return (int) last[1];
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE, n = oasis ? 32 : 8; // an oasis's rim is read along its own wandering shore, closer round
        for (int k = 0; k <= n; k++) {
            double a = k * 2 * Math.PI / n, r = k == n ? 0 : oasis ? shore(key, px, pz, radius, a) + 0.5 : radius + 1; // an oasis's on its very bank
            Column c = column(px + r * Math.cos(a), pz + r * Math.sin(a), false);
            if (c.water() != Column.NO_WATER || c.lava() != Column.NO_WATER || c.ice() != Column.NO_WATER) { lo = Integer.MIN_VALUE; break; }
            if (k == n) { if (c.ground() < lo - POND_LEVEL) lo = Integer.MIN_VALUE; break; } // the middle: no hidden gully
            lo = Math.min(lo, c.ground());
            hi = Math.max(hi, c.ground());
        }
        int level = lo == Integer.MIN_VALUE || hi - lo > POND_LEVEL || lo < SEA_Y + 4 ? Integer.MIN_VALUE : lo - 1;
        last[0] = key;
        last[1] = level;
        return level;
    }

    /**
     * Talus: rock on a slope steeper than it can stand slides down until it can. The planet's cells are far wider than
     * they are tall in blocks, so a range one or two cells across turns into a needle; here the steepest cells shed
     * onto their lower neighbours, mass kept, so the range widens at its foot and its peaks settle. The limit is a real
     * slope in blocks, so wider world scales are barely touched. Rivers, lakes and the sea are left as they are, so
     * no river is dammed and no coast moves.
     */
    private void talus() {
        float limit = (broadMassifs ? BROAD_TALUS_SLOPE : TALUS_SLOPE) * blocksPerCell;
        boolean[] fixed = new boolean[w * h];
        for (int g = 0; g < w * h; g++)
            fixed[g] = data.metres[g] < 0 || data.flow[g] >= CREEK_AREA || !Float.isNaN(data.lakeMetres[g]);
        int[] dx = {1, -1, 0, 0, 1, 1, -1, -1}, dy = {0, 0, 1, -1, 1, -1, 1, -1};
        for (int pass = 0; pass < TALUS_PASSES; pass++) {
            boolean moved = false;
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++) {
                    int g = x + y * w;
                    if (fixed[g] || groundY[g] < SEA_Y + TALUS_ABOVE) continue;
                    for (int k = 0; k < 8; k++) { // ponytail: Gauss-Seidel sweep, order-dependent but converges; fine for a one-off pass
                        int ny = y + dy[k];
                        if (ny < 0 || ny >= h) continue;
                        int n = cell(x + dx[k], ny);
                        float excess = groundY[g] - groundY[n] - limit * (k < 4 ? 1 : 1.4142f);
                        if (excess <= 0) continue;
                        groundY[g] -= excess * 0.25f;
                        if (!fixed[n]) groundY[n] += excess * 0.25f; // into a river valley the rubble is carried away
                        moved = true;
                    }
                }
            if (!moved) break;
        }
    }

    /** 0..1: how much of the year the ground at height y crosses freezing; most where the mean is near 0 and the swing large. */
    private float frost(double u, double v, float y) {
        float a = bilinear(data.amplitude, u, v);
        return a <= 0 ? 0 : Math.clamp(1 - Math.abs(temperature(u, v, y)) / a, 0, 1);
    }

    /**
     * Rivers whose water comes in one flood season (snowmelt in spring, the monsoon in summer) carry more gravel than
     * they can keep in one channel: on gentle reaches they braid across it.
     */
    private boolean seasonalFloods(River river) {
        if (river.flow < BRAID_FLOW || river.top - river.bottom > BRAID_DROP) return false;
        int c = river.cell;
        float melt = Climate.frozenShare(data.temperature[c], data.amplitude[c]);
        return data.summerRain[c] > MONSOON_BRAID || melt > 0.3f && melt < 0.7f;
    }

    /**
     * From format 81: a lava dome's top at this column, or Integer.MIN_VALUE off it. Lava too sticky to flow piled up
     * over the vent: a flat top of blocky rubble, falling off in steep sides that rockfall turns into talus.
     */
    private int domeY(Cone c, double x, double z) {
        double e = hyp(wrapBlocks(x - c.x), z - c.z) / c.dome;
        if (!(e < 1) || realCraters && drowned(c)) return Integer.MIN_VALUE; // NaN when there is no dome
        float q = (float) (e * e), rim = craterRim(c), floor = rim - c.craterDepth;
        return Math.round(floor + (c.domeTop - c.rim + rim - floor) * (1 - q * q * q) + DOME_LUMPS * fine(x, z, 8, 93) * (1 - q));
    }

    /**
     * The crater's rim, which its pool sits under. Before format 83 the ideal cone's at the crater's edge, scaled by how
     * much of the summit erosion left: a strato cone's profile is a cusp, so that lay 60 blocks under the summit, while
     * the land the cells hold there is a broad top, and the crater was a shaft 55 blocks deep and 18 across, its sheer
     * walls crumbling into pillars (x 1248 z -3936, seed 3747905650848365592). From 83 the lowest of the land round
     * the crater's edge, worked out on first use (the same every time, so threads may race to it).
     */
    private float craterRim(Cone c) {
        if (!realCraters) return c.rim;
        // While a rim is being found every crater counts as breached, so the land sampled is the land without craters:
        // the same whichever thread got there first, and two craters never wait on each other.
        boolean[] busy = RIMMING.get();
        if (busy[0]) return BREACHED;
        float rim = c.edge[0];
        if (!Float.isNaN(rim)) return rim;
        rim = Float.MAX_VALUE;
        // Craters reaching into each other: each one's pool hung over the pit the other cut (seed 777, x -6688 z 3904).
        for (Cone o : conesNear(c.x, c.z))
            if (o != c && o.craterRadius > 0 && !o.collapsed && hyp(wrapBlocks(o.x - c.x), o.z - c.z) < craterOut(c) + craterOut(o)) rim = BREACHED;
        // The rim: the finished ground just outside the crater. The surface alone missed the summit's creeks, whose banks
        // stand 20-30 blocks over its massif valleys. Water or lava there or half-way in (a lake's shore, a creek crossing
        // the summit) breaches it: a pit cut beside them left dry ground under their surface (seed 777, x 9077 z 9491).
        double r = c.craterRadius + 1, out = raggedCraters ? (1 + CRATER_RAGGED + CRATER_FRAY) * c.craterRadius + 1 : r; // out: the farthest the ragged edge reaches
        busy[0] = true;
        try {
            for (int i = 0; i < 32; i++) {
                double a = i * Math.PI / 16, ca = Math.cos(a) * craterReach(c, a), sa = Math.sin(a) * craterReach(c, a); // from format 114 round its own edge
                Column at = column(c.x + r * ca, c.z + r * sa, false), in = i % 2 == 0 ? column(c.x + r * ca / 2, c.z + r * sa / 2, false) : at;
                if (wet(at) || wet(in)) rim = BREACHED;
                rim = Math.min(rim, at.ground());
            }
        } finally {
            busy[0] = false;
        }
        // From format 97 a creek anywhere across the crater breaches it too: the samples half-way in lie 13 blocks apart,
        // and a creek slipping between them had its banks cut away by the bowl, its water left over dry ground (seed 777,
        // x -9822 z 351: lobed summits gather more creeks).
        if (naturalCones && riverAt(c.x, c.z, warpU(c.x, c.z), warpV(c.x, c.z)).edge < out + 1) rim = BREACHED;
        return c.edge[0] = rim;
    }

    private static boolean wet(Column c) {
        return c.water() >= c.ground() && c.water() != Column.NO_WATER || c.lava() != Column.NO_WATER;
    }

    private static final ThreadLocal<boolean[]> RIMMING = ThreadLocal.withInitial(() -> new boolean[1]); // craterRim at work on this thread
    private static final float BREACHED = Float.NEGATIVE_INFINITY; // craterRim: water or lava in or at the crater, or another crater, so no pit

    /** The ground in a volcano's crater, d blocks from its middle; rim from craterRim. */
    private int pit(Cone c, double x, double z, double d, int ground, float rim, float wobble) {
        float q = (float) (d * d / (c.craterRadius * c.craterRadius));
        // From format 83 a bowl craterDepth under the rim, rising to meet the land at the crater's edge: whatever stands
        // over the rim there (the summit, a high side) is cut away less the nearer the edge it stands.
        // From format 105 never more than CRATER_MAX_CUT depths below the land itself: the rim is the lowest of the ground round
        // the crater, so a small cone on a steep slope had its bowl cut to under its downhill side, a round shaft 300
        // blocks deep into the hill above, open only downhill (a player, x -11282 z -3633). Now it follows the slope.
        // From format 132 a cone whose crater a younger neighbour's flank stands over (the land round it more than CRATER_BURIED
        // depths over its own cone, as along a hotspot chain) keeps less of it, none past CRATER_FILLED: the neighbour's lava
        // filled it. Before, a round bowl up to 75 blocks deep was cut into that flank, two or three in a row (a player, x 10432 z -4992).
        float depth = c.craterDepth * (buriedCraters ? 1 - smoothstep((rim - coneY(c, c.x + c.craterRadius, c.z) - CRATER_BURIED * c.craterDepth) / ((CRATER_FILLED - CRATER_BURIED) * c.craterDepth)) : 1);
        if (realCraters) return Math.min(ground, Math.max(Math.round(rim - depth * (1 - q) + Math.max(0, ground - rim) * q * q + wobble),
                slopeCraters ? Math.round(ground - (CRATER_MAX_CUT * depth - wobble) * (1 - q)) : Integer.MIN_VALUE));
        // From format 26 a crater is only cut where this volcano is the land: where a neighbour in the chain or a
        // mountain stands higher, the crater ends against it instead of boring a round pit into it.
        // From format 31 it fades out over a crater's depth of rise, so it meets the neighbour as a slope, not a wall.
        float kept = rampShores ? smoothstep((ground - coneY(c, x, z) - CRATER_OWN) / c.craterDepth) : 0;
        // From format 42 the pit's walls rise to the rim on their own side, from its lowest point at the middle,
        // instead of the whole floor sitting below the rim's lowest notch under sheer walls on the high sides.
        double off = wrappedRims ? wrapBlocks(x - c.x) : x - c.x;
        float rimHere = smoothCones && d > 0 ? rim + (coneY(c, c.x + off * c.craterRadius / d, c.z + (z - c.z) * c.craterRadius / d) - rim) * (float) (d / c.craterRadius) : rim;
        int pit = Math.round(rimHere - c.craterDepth * (1 - q) + wobble);
        return Math.round(pit + kept * Math.max(0, ground - pit));
    }

    /** From format 30: a summit standing in a lake keeps no crater; a sealed bowl there would ring the lake with a wall. */
    private boolean drowned(Cone c) {
        return solidShores && lakes[cell(Math.round(c.v.u()), Math.round(c.v.v()))] > 0.02f || realCraters && craterRim(c) == BREACHED;
    }

    /** Within a collapsed volcano's caldera (and a little beyond its rim), in unzoomed blocks. */
    /** 1 deeper than wall blocks inside a collapsed caldera's edge, easing to 0 at it; with wall 0, above 0 anywhere inside. */
    /**
     * From format 115: 0 over a collapsed volcano's caldera and its rim, out to RIM_CALM radii, rising to 1 over RIM_FADE
     * more. The rim is a divide, water running in to the lake and out down the flanks, and Valleys stood its ridges up
     * there by their full relief: a free-standing blade of spires round the hole (a player, 3650 -5330). A real rim is
     * a crest over the caldera's cliff with the volcano's flank falling away outside (Crater Lake), as the cells have it.
     * From format 164 cells wider: a caldera 58 blocks in radius has its rim 100 out, where the calm had already faded, and
     * a blade 60 blocks high stood on it (a player, seed 777, x -2296 z 3080).
     */
    private float rimCalm(double x, double z) {
        float calm = 1;
        for (Cone c : conesNear(x, z)) {
            if (!c.collapsed) continue;
            double r = volcanoKinds && c.v.supervolcano() ? c.v.superBlocks() : Volcano.CALDERA_SHARE * c.radius;
            double cell = wideCalm ? BLOCKS_PER_CELL / r : 0; // in radii
            calm = Math.min(calm, smoothstep((float) ((hyp(wrapBlocks(x - c.x), z - c.z) / r - RIM_CALM - RIM_CELLS * cell) / (RIM_FADE + RIM_FADE_CELLS * cell))));
        }
        return calm;
    }

    private float insideCaldera(double x, double z, double wall) {
        float in = 0;
        for (Cone c : conesNear(x, z)) {
            double past = c.collapsed ? 1.2 * (volcanoKinds && c.v.supervolcano() ? c.v.superBlocks() : Volcano.CALDERA_SHARE * c.radius) - hyp(wrapBlocks(x - c.x), z - c.z) : 0;
            if (past > 0) in = Math.max(in, wall > 0 ? smoothstep((float) (past / wall)) : 1);
        }
        return in;
    }

    /**
     * Format 100: the land Valleys shapes, at unzoomed (x, z): the planet's smooth surface, how much relief it may have
     * (as much as the massifs had), whether a lake holds it at its level, and the unevenness water finds its way by.
     */
    private void valleyLand(double x, double z, float[] out) {
        double u = warpU(x, z), v = warpV(x, z);
        float natural = cubic(groundY, u, v), high = Math.min(hillRoom != null ? cubic(hillRoom, u, v) : Float.MAX_VALUE, natural - SEA_Y);
        out[0] = natural;
        if (high <= VALLEY_HIGH) { out[1] = out[3] = out[4] = 0; out[2] = 2; return; }
        float relief = Math.min(talus ? TALUS_MASSIF_RELIEF : MASSIF_RELIEF, MASSIF_SHARE * high) * smoothstep((high - 20) / 60);
        if (calmRims) relief *= rimCalm(x, z);
        if (mesaWoods) relief *= 1 - TABLE_CALM * cubic(sediment, u, v) * smoothstep((natural - SEA_Y - TABLE_LOW) / (TABLE_HIGH - TABLE_LOW)); // format 117: flat-lying beds keep flat tops; their cliffs come from the stairs
        out[1] = Math.min(valleyCap, relief * valleyDepth); // both the ridges' slope over their valleys and how far either may stand off the cell's mean
        boolean wet = !Float.isNaN(lakeY[cell((int) Math.round(u), (int) Math.round(v))]); // lakes hold their water's level; rivers are cut later, along the valleys
        out[2] = wet ? 1 : 0;
        out[3] = VALLEY_ROUGH * (fine(x, z, 64, 130) + 0.5f * fine(x, z, 16, 131));
        // Format 122: how steep ridges stand comes from the rock, not from how high the land is. Folded, metamorphosed belt
        // rock and arc lavas hold steep slopes however worn down (the Smokies, at 2 km, are as steep as the Alps, only lower);
        // basin sediments and cratons wear to gentle ground. The relief cap ([1]) still bounds how tall, and no steeper than
        // the cap's own ranges: at World scale 1 (cap 60) a floor of 120 doubled the young ranges' cliffs (15 -> 41% over 70°).
        out[4] = ruggedRock ? out[1] + hardRock(u, v) * Math.max(0, Math.min(Math.min(VALLEY_STEEP, valleyCap), 4 * out[1]) - out[1]) : out[1];
    }

    /** Format 122: share of collision-belt or arc rock round cell position (u, v), blended across the four cells so province edges leave no squares. */
    private float hardRock(double u, double v) {
        int iu = (int) Math.floor(u), iv = (int) Math.floor(v);
        float fu = (float) (u - iu), fv = (float) (v - iv), share = 0;
        for (int b = 0; b < 2; b++)
            for (int a = 0; a < 2; a++) {
                int r = data.rock[cell(iu + a, iv + b)];
                if (r == Rock.OROGEN.ordinal() || r == Rock.ARC.ordinal()) share += (a == 0 ? 1 - fu : fu) * (b == 0 ? 1 - fv : fv);
            }
        return share;
    }

    /** Ridged massif relief, 0 in the valleys to 1 on the crests: finer ridges ride on the bigger ones. */
    private float ridgeline(double x, double z) {
        float r1 = 1 - Math.abs(fine(x, z, 512, 64)), r2 = 1 - Math.abs(fine(x, z, 256, 65)), r3 = 1 - Math.abs(fine(x, z, 128, 66));
        return (r1 * r1 + 0.5f * r2 * r2 * r1 + 0.25f * r3 * r3 * r2) / 1.75f;
    }

    /**
     * Foothills: rolling hills on the low ground under a range, higher the more the range towers over it. Fold
     * mountains: on the flanks of collision belts the rock is crumpled into long parallel ridges (Zagros, Jura,
     * Appalachian Valley and Ridge). They follow the contours of the smoothed range, wobble, and plunge out along
     * their length. Both only raise the ground, so they never open a pit that would hold or spill water.
     */
    private float foothills(double x, double z, double u, double v, float natural) {
        float low = natural - SEA_Y, onLand = smoothstep((low - 2) / 10) * (1 - smoothstep(cubic(lakes, u, v) / 0.3f));
        if (onLand <= 0) return 0;
        float bumps = Math.clamp(0.5f + 0.5f * (0.65f * fine(x, z, 128, 68) + 0.35f * fine(x, z, 64, 69)), 0, 1);
        float hills = Math.min(FOOTHILL_MAX, FOOTHILL_SHARE * Math.max(0, cubic(foothill, u, v))) * bumps * (1 - smoothstep((low - 100) / 60));
        float belt = Math.min(1, 3 * cubic(orogen, u, v));
        if (belt <= 0.05f) return onLand * hills;
        double e = 0.5;
        double gu = (cubic(rangeY, u + e, v) - cubic(rangeY, u - e, v)) / (2 * e * blocksPerCell);
        double gv = (cubic(rangeY, u, v + e) - cubic(rangeY, u, v - e)) / (2 * e * blocksPerCell);
        float spacing = (float) (FOLD_RISE / Math.max(hyp(gu, gv), 1e-4)); // real blocks between ridges
        float even = smoothstep((spacing - 48) / 48) * (1 - smoothstep((spacing - 384) / 256)); // none on flats or steep walls
        double phase = cubic(rangeY, u, v) / FOLD_RISE + 0.35 * fine(x, z, 256, 70);
        float crest = (float) (0.5 + 0.5 * Math.cos(2 * Math.PI * phase)), plunge = smoothstep((fine(x, z, 512, 71) + 0.5f) / 0.8f);
        float fold = FOLD_HEIGHT * belt * even * plunge * crest * crest * smoothstep((low - 4) / 12) * (1 - smoothstep((low - 80) / 80));
        return onLand * Math.max(hills, fold + 0.5f * hills);
    }

    /**
     * From format 34: how far the rock layers are pushed up or down here, in blocks, where plates collided. Squeezed
     * between two plates the layers buckle into folds whose axes run along the range (the same contours the fold
     * ridges follow), tight and steep where the collision was strongest, open at the belt's edge, and crumpled
     * smaller on top, so a range shows bands dipping and arching across its faces instead of lying level.
     */
    private int strataFold(double x, double z, double u, double v) {
        float belt = Math.min(1, 3 * cubic(orogen, u, v));
        if (belt <= 0.05f) return 0;
        double phase = cubic(rangeY, u, v) / STRATA_RISE + 0.35 * fine(x, z, 256, 75);
        float folds = STRATA_FOLD * belt * (0.6f + 0.4f * fine(x, z, 512, 76)); // fold amplitude swells and dies along each axis
        return Math.round(folds * (float) Math.sin(2 * Math.PI * phase) + STRATA_CRUMPLE * belt * fine(x, z, 128, 77));
    }

    /** -1 in a gully's bottom to 1 on the rib between: waves across the slope from a jittered grid, blended. */
    private float gullyWaves(double x, double z, double px, double pz, int spacing, int salt) {
        double grid = spacing / (double) zoom; // unzoomed blocks per grid step, so gullies keep their real-block size
        int gx = (int) Math.floor(x / grid), gz = (int) Math.floor(z / grid), cells = (int) Math.round(span / grid);
        double sum = 0, weights = 0, sigma = 0.7 * grid, k = 2 * Math.PI / grid;
        for (int dz = -1; dz <= 2; dz++)
            for (int dx = -1; dx <= 2; dx++) {
                int key = Math.floorMod(gx + dx, cells) * 92821 + (gz + dz) * 68917 + salt * 31;
                double cx = (gx + dx + hash01(key)) * grid, cz = (gz + dz + hash01(key + 1)) * grid;
                double ox = wrapBlocks(x - cx), oz = z - cz, wgt = Math.exp(-(ox * ox + oz * oz) / (2 * sigma * sigma));
                float strength = massifs ? 0.3f + 0.7f * hash01(key + 3) : 1; // some gullies deep, some faint, some gone
                sum += wgt * strength * Math.cos((ox * px + oz * pz) * k + 2 * Math.PI * hash01(key + 2));
                weights += wgt;
            }
        float wave = (float) (sum / weights);
        return wave > 0 ? (float) Math.sqrt(wave) : -(float) Math.pow(-wave, 1.5); // sharp ribs, rounded gully floors
    }

    static final int DEEP_DARK_Y = -16;            // the deep dark lies below this, under high old crust
    static final float DEEP_DARK_SHARE = 0.08f;    // of that crust holding it at its top (format 149)
    static final float DEEP_DARK_WIDENS = 0.0075f; // and this much more of it each block down

    /**
     * 0..1 at real block (x, z), coherent over several hundred blocks with ragged edges: which of a climate's biomes
     * grows here, so one climate zone holds stands of different woods and grasslands, as real ones do.
     */
    public float variety(int realX, int realZ) {
        double x = realX / (double) zoom, z = realZ / (double) zoom;
        float n = fine(x, z, 1024, 64) + 0.35f * fine(x, z, 256, 65); // bell-shaped: tanh spreads it so each option gets an even share
        return Math.min(0.999f, 0.5f + 0.5f * (float) Math.tanh(2.5 * n));
    }

    /**
     * The highest y of the deep dark under old high rock at real block (x, z). From format 149 only the patches that reach up
     * this far, widening with depth: about 2% of the land at y -16, 5% where the ancient cities stand (-27), 12% at -52,
     * as in vanilla. Before, all such rock held it: 26-41% of the land.
     */
    public int deepDarkTop(int realX, int realZ) {
        if (!rareDeepDark) return DEEP_DARK_Y;
        return DEEP_DARK_Y - (int) (Math.max(0, variety(realX, realZ - 8192) - DEEP_DARK_SHARE) / DEEP_DARK_WIDENS); // read far off, so it doesn't follow the woods above
    }

    /** variety for the mixed vegetation between two climates (Biome.ecotone): from format 154 in stands a few dozen blocks wide, as the climates round it. */
    public float mixVariety(int realX, int realZ) {
        return fadingBelts && !largeStands ? 0.5f + 0.499f * (float) Math.tanh(2.5 * stands((realX + 8192) / (double) zoom, realZ / (double) zoom)) : variety(realX, realZ); // read far off, so it doesn't follow the stands round it
    }

    /** Patchiness for snow and rock, -1..1, at real block (x, z): coherent over a few dozen blocks. */
    public float patch(int realX, int realZ) {
        double x = realX / (double) zoom, z = realZ / (double) zoom;
        return 0.7f * fine(x, z, 32, 62) + 0.3f * fine(x, z, 8, 63);
    }

    /** Canyon wall profile, 0 at the river to 1 at the rim: flat benches joined by steep cliffs, as layered rock erodes. */
    private static float benches(float e) {
        float k = Math.clamp(e, 0, 1) * CANYON_BENCHES, step = (float) Math.floor(k);
        return Math.min(1, (step + smoothstep((k - step - 0.6f) / 0.4f)) / CANYON_BENCHES);
    }

    /** 0..1, fixed per cell and seed. */
    private float hash01(int cell) {
        long hsh = (cell * 0x9E3779B97F4A7C15L) ^ seed;
        hsh = (hsh ^ (hsh >>> 31)) * 0xBF58476D1CE4E5B9L;
        return ((hsh >>> 40) & 0xFFFF) / 65536f;
    }

    /**
     * From format 83: a horn reaching over a volcano's crater. A summit with a crater is a cone the lava keeps
     * building, not a peak the cirques carved; laid over the crater, a horn stood 40 blocks up out of its floor.
     */
    private boolean hornOnCrater(Horn horn) {
        for (Cone c : conesNear(horn.x, horn.z)) if (c.craterRadius > 0 && hyp(wrapBlocks(horn.x - c.x), horn.z - c.z) < craterOut(c) + HORN_RADIUS) return true;
        return false;
    }

    private boolean nearCrater(double x, double z) {
        for (Cone c : conesNear(x, z)) if (hyp(wrapBlocks(x - c.x), z - c.z) < 2 * c.craterRadius + SPRING_MARGIN) return true;
        return false;
    }

    /** The ground at unzoomed (x, z) before rivers, lakes and landforms: the planet's surface plus its small hills. */
    private float landAt(double x, double z) {
        double u = warpU(x, z), v = warpV(x, z);
        float natural = cubic(groundY, u, v), above = Math.max(0, Math.min(hillRoom != null ? cubic(hillRoom, u, v) : Float.MAX_VALUE, natural - SEA_Y));
        return natural + detail(x, z) * (5 + 0.06f * above);
    }

    /** 0 in the hills, rising to 1 on the coastal plain. */
    private float lowland(double u, double v) {
        return lowlandRivers ? Math.clamp(1 - (unraised(u, v) - SEA_Y) / LOWLAND_BLOCKS, 0, 1) : 0;
    }

    /** Cells a wild river wanders off its course at (x, z), along one axis (its noise salts): meanders, then its twists. */
    private double wander(double x, double z, float low, int m1, int m2, int t1, int t2, int t3) {
        double bend = low > 0 ? low * MEANDER / zoom * (fine(x, z, 128, m1) + 0.5 * fine(x, z, 64, m2)) : 0;
        return bend + WIGGLE * (0.5 + 0.5 * low) / blocksPerCell * (fine(x, z, 64, t1) + 0.5 * fine(x, z, 32, t2) + 0.25 * fine(x, z, 16, t3));
    }

    /** The river channel the game carves near (x, z): lowland rivers swing in meanders and spread wider. */
    private River riverAt(double x, double z, double u, double v) {
        float low = lowland(u, v); // the query point wanders instead of the channel; meanders are sized in real blocks
        if (!wildRivers) {
            double mu = low > 0 ? low * MEANDER / zoom * (fine(x, z, 128, 11) + 0.5 * fine(x, z, 64, 16)) : 0;
            double mv = low > 0 ? low * MEANDER / zoom * (fine(x, z, 128, 12) + 0.5 * fine(x, z, 64, 17)) : 0;
            return nearestRiver(u + mu, v + mv, (byte) 0, organic ? CREEK_AREA : Hydrology.RIVER_AREA).widened(1 + 0.5f * low);
        }
        // Wild rivers twist every few dozen blocks as well, pinch and swell along their length, have ragged banks,
        // and gather far more small creeks.
        River r = nearestRiver(u + wander(x, z, low, 11, 16, 70, 71, 76), v + wander(x, z, low, 12, 17, 72, 73, 77), (byte) 0, WILD_CREEK_AREA);
        if (r == NO_RIVER) return r;
        r = r.widened((1 + 0.5f * low) * (1 + PINCH * fine(x, z, 64, 74)));
        float ragged = RAGGED * fine(x, z, 8, 75);
        // From format 104 a river rises as a creek: on its first reach (no river upstream) it starts at HEAD_MIN of its
        // width and widens down HEAD_TAPER of the reach, and its banks run in and out by up to HEAD_RAGGED of their
        // width there (the distance off the water stretched or squeezed, so the creek itself stays whole). It began
        // full width in a round end with even banks all round: a bowl in rings, as if a sphere had carved it (a
        // player, x -6034 z -7113).
        int up = mainDonor[r.cell()];
        float edge = r.edge() + ragged;
        if (riverHeads && (up < 0 || data.flow[up] <= WILD_CREEK_AREA)) {
            r = r.widened(HEAD_MIN + (1 - HEAD_MIN) * smoothstep(r.t() / HEAD_TAPER));
            edge = r.edge() + ragged;
            if (edge > 0) edge *= Math.max(0.3f, 1 + HEAD_RAGGED * (1 - r.t()) * (fine(x, z, 16, 105) + 0.5f * fine(x, z, 8, 106)));
        }
        return new River(edge, r.half(), r.y(), r.ice(), r.flow(), r.top(), r.bottom(), r.t(), r.cell(), r.incision());
    }


    /** A loop the river once took: the same channel along another meander path, for oxbow lakes. */
    private River oxbowAt(double x, double z, double u, double v) {
        double mu = 1.6 * MEANDER / zoom * (fine(x, z, 128, 45) + 0.5 * fine(x, z, 64, 46));
        double mv = 1.6 * MEANDER / zoom * (fine(x, z, 128, 47) + 0.5 * fine(x, z, 64, 49));
        return nearestRiver(u + mu, v + mv, (byte) 0, OXBOW_FLOW);
    }

    /** The river channel nearest a warped position: blocks outside its edge (negative inside), half width, water level, its cell's ice. */
    /** ... top, bottom: water level at the reach's two ends; t: how far along it; cell: where the reach starts. */
    private record River(float edge, float half, float y, byte ice, float flow, float top, float bottom, float t, int cell, float incision) {
        River widened(float k) {
            return this == NO_RIVER ? this : new River(edge - half * (k - 1), half * k, y, ice, flow, top, bottom, t, cell, incision);
        }
    }

    private static final River NO_RIVER = new River(Float.MAX_VALUE, 0, 0, (byte) 0, 0, 0, 0, 0, -1, 0);

    /** Format 157: the reach from a lake cell to the next runs along an arm too narrow for the lake's blurred outline to hold water in. */
    private boolean lakeArm(int c) {
        int r = data.receiver[c];
        return lakeArms && r >= 0 && !Float.isNaN(lakeY[c]) && !Float.isNaN(lakeY[r]) && Math.min(lakes[c], lakes[r]) <= 0.5f;
    }

    /** Distance from a glacial valley's centreline as a fraction of its trough's half width; 1 and beyond is outside. */
    private static float troughFraction(River valley, float width) {
        return valley == NO_RIVER ? 1 : (valley.edge + valley.half) / (troughWidth(valley) * width);
    }

    /**
     * The ground after every glacial trough within reach has cut it: the deepest cut wins. Taking only the nearest
     * trough left a wall where two wide troughs overlap and the nearest switches from one to the other.
     */
    private int troughCut(double u, double v, int ground, float width) {
        int iu = (int) Math.round(u), iv = (int) Math.round(v), cut = ground;
        for (int dy = -3; dy <= 3; dy++)
            for (int dx = -3; dx <= 3; dx++) {
                int cy = iv + dy;
                if (cy < 0 || cy >= h) continue;
                int c = cell(iu + dx, cy), r = data.receiver[c];
                if (r < 0 || data.metres[c] < 0 || data.ice[c] < Hydrology.GLACIATED || data.flow[c] <= Hydrology.GLACIER_AREA) continue;
                double au = iu + dx, su = wrap(r % w - c % w), sv = r / w - cy;
                double t = Math.clamp(((u - au) * su + (v - cy) * sv) / (su * su + sv * sv), 0, 1);
                float dist = (float) hyp(u - au - t * su, v - cy - t * sv) * blocksPerCell;
                float floor = Math.max(groundY[c] + (float) t * (groundY[r] - groundY[c]), SEA_Y - 1) + 1;
                float base = Math.min(64, 40 + 0.3f * (float) Math.sqrt(data.flow[c])) * width;
                float wide = Math.min(TROUGH_MAX, Math.max(1, TROUGH_SLOPE * (ground - floor) / base));
                float f = dist / (base * wide);
                if (f < 1) cut = Math.min(cut, trough(floor, ground, f));
            }
        return cut;
    }

    /** Blocks from a trough's axis to where its walls meet the land, before widening for depth. */
    private static float troughWidth(River valley) {
        return Math.min(64, 40 + 0.3f * (float) Math.sqrt(valley.flow));
    }

    /**
     * Today's glaciers, by mass balance. Above the snow line each cell gains ice from its snowfall; below it the ice
     * melts, faster the warmer it is. Ice flows downhill along the drainage, adding up from every cell above, so a
     * glacier's tongue reaches down its valley as far as its supply outlasts the melt. Thickness in blocks per cell.
     */
    private float[] glaciers() {
        float[] flux = new float[w * h], thick = new float[w * h];
        long[] order = new long[w * h];
        for (int g = 0; g < order.length; g++) { // highest first: sort by elevation, keeping the cell in the low bits
            int bits = Float.floatToIntBits(data.metres[g]);
            order[g] = (long) (bits ^ (bits >> 31) & 0x7fffffff) << 32 | g;
        }
        java.util.Arrays.sort(order);
        for (int i = order.length - 1; i >= 0; i--) {
            int g = (int) order[i];
            if (data.metres[g] < 0) continue;
            float t = data.temperature[g], balance; // metres of ice a year
            if (seasons) { // the winter's snow against the summer's melt
                float a = data.amplitude[g], s = data.summerRain[g], frozen = Climate.frozenShare(t, a);
                float snowShare = frozen <= 0.5f ? (1 - s) * 2 * frozen : (1 - s) + s * 2 * (frozen - 0.5f); // the frozen months are winter first
                balance = data.precipitation[g] / 1000 * snowShare - ICE_DDF * Climate.warmMean(t, a);
            } else {
                float snow = data.precipitation[g] / 1000 * Math.clamp((ICE_LINE - t) / 4, 0, 1);
                balance = t < ICE_LINE ? snow : -ICE_MELT * (t - ICE_LINE);
            }
            flux[g] = Math.max(0, flux[g] + balance);
            if (flux[g] <= 0) continue;
            int r = data.receiver[g];
            // From format 40 ice lies where it is fed: snow on steep ground slides down to the cell below as avalanches,
            // and a thin sheet on an open slope does not last, so ice gathers in the valleys and hollows and the ridges
            // and walls between them stand bare.
            boolean steep = flowingIce && r >= 0 && (groundY[g] - groundY[r]) / blocksPerCell > ICE_STEEP;
            thick[g] = steep ? 0 : Math.min(ICE_MAX, Math.max(0, ICE_THICK * (float) Math.pow(flux[g], 0.4) - (flowingIce ? ICE_SHED : 0)));
            if (r >= 0 && data.metres[r] >= 0) flux[r] += flux[g];
        }
        return thick;
    }

    /** U-shaped cross-section: flat floor, walls steepening up to the untouched ground at t = 1. */
    /**
     * Format 78: a fjord's cross-section, t 0 on its axis to 1 at its rim. A real fjord is narrow and deep, a flat
     * floor between walls that rise straight out of the water (Geirangerfjord: 1.5 km wide under 1,600 m walls), so
     * the trough is a steep U (t^FJORD_POWER) narrower than a glacial trough on land. Toward its mouth the floor rises
     * to a rock sill a few blocks under the water (Sognefjord: 100 m over 1,300 inside), where the glacier ended.
     */
    private int fjordCut(River fjord, int ground, float t) {
        float floor = SEA_Y - 2 - Math.min(FJORD_DEPTH_MAX, FJORD_DEPTH + 0.15f * (float) Math.sqrt(fjord.flow));
        if (fjord.cell >= 0 && data.receiver[fjord.cell] >= 0 && data.metres[data.receiver[fjord.cell]] < 0) // the last reach before the open sea
            floor = Math.max(floor, SEA_Y - FJORD_SILL - (SEA_Y - FJORD_SILL - floor) * (1 - smoothstep((fjord.t - 0.4f) / 0.4f)));
        // The walls stand up to the valley's rim, the high land either side: on 32-block cells a fjord's valley is
        // narrower than a cell, and the land between its axis and the rim was only a smoothed ramp. Past the trough
        // the wall eases back down onto the land over the rest of the band, so it only ever raises the land there.
        float rim = Math.max(ground, fjordRim[fjord.cell] + fjord.t * (fjordRim[Math.max(0, data.receiver[fjord.cell])] - fjordRim[fjord.cell]));
        if (t >= 1) return Math.round(Math.max(ground, rim + (ground - rim) * smoothstep((t - 1) / (FJORD_WALL - 1))));
        return Math.round(floor + (rim - floor) * (float) Math.pow(t, FJORD_POWER));
    }

    private static int trough(float floor, int ground, float t) {
        return Math.round(floor + (ground - floor) * t * t);
    }

    /** Segments run from each cell with at least this ice and flow to its receiver; the nearest edge wins. */
    private River nearestRiver(double u, double v, byte minIce, float minFlow) {
        return nearestRiver(u, v, minIce, minFlow, null);
    }

    /** With `to`, its 2-3 become the way to the river found (a unit vector), and only one lying opposite to the way in 0-1 counts (0, 0: any). */
    private River nearestRiver(double u, double v, byte minIce, float minFlow, double[] to) {
        int iu = (int) Math.round(u), iv = (int) Math.round(v), n = minIce == Hydrology.FJORD || glacierFlow && minIce == Hydrology.GLACIATED ? 3 : 2; // fjord mouths and wide troughs reach further
        if (minIce > 0 && minFlow == Hydrology.GLACIER_AREA && iceNear[cell(iu, iv)] < minIce) return NO_RIVER; // no trough within reach: the search finds none
        River best = NO_RIVER;
        for (int dy = -n; dy <= n; dy++)
            for (int dx = -n; dx <= n; dx++) {
                int cy = iv + dy;
                if (cy < 0 || cy >= h) continue;
                int c = cell(iu + dx, cy), r = data.receiver[c];
                if (r < 0 || data.metres[c] < 0 || data.ice[c] < minIce || data.flow[c] <= minFlow) continue;
                // From format 82 a reach inside a lake is no river: drawn at the lake's surface, its banks stood up as
                // ridges a few blocks under the water of a deep lake (a caldera's, x -62 z 2825, seed 3747905650848365592).
                // From format 157 but where the lake is an arm a cell wide: its blurred outline holds no water there (share under 0.5),
                // so a river ended in a point short of the lake it feeds (28 of 74 on seed 777; x -5592 z 6060, a player's report). It runs on to the water.
                if (lakeRivers && minIce == 0 && !Float.isNaN(lakeY[c]) && !Float.isNaN(lakeY[r]) && (!lakeArm(c) || cubic(lakes, u, v) > 0.5f)) continue;
                double au = iu + dx, bu = au + wrap(r % w - c % w), bv = r / w;
                double su = bu - au, sv = bv - cy;
                // A fjord's mouth runs on one more cell out to sea: its first sea cell can be a pocket the smooth coastline closes.
                // From format 103 a river entering a lake runs on along its reach past the first lake cell's centre,
                // while the lake deepens, until it meets the water (blurred lake share 0.5): that cell is a shore cell,
                // under half lake, and the river ended at its centre 10-15 blocks short of the water, across a dry flat
                // at the lake's level (x 1266 z 770, a player's report). Not into the lake, where its banks were ridges.
                boolean mouth = lakeMouths && minIce == 0 && !Float.isNaN(lakeY[r]) && !lakeArm(r); // down an arm the next reach goes on, and this one left a dead end beside it
                double reach = minIce == Hydrology.FJORD && data.metres[r] < 0 || mouth ? 2 : 1;
                double t = Math.clamp(((u - au) * su + (v - cy) * sv) / (su * su + sv * sv), 0, reach);
                if (mouth && t > 1) {
                    float lake = cubic(lakes, u, v);
                    if (lake > 0.5f || lake < lakes[r]) t = 1;
                }
                double nu = au + t * su - u, nv = cy + t * sv - v; // the way to the reach's nearest point
                float dist = (float) hyp(u - au - t * su, v - cy - t * sv) * blocksPerCell; // real blocks: rivers keep their width
                float half = riverWidth * Math.min(40, organic ? 0.5f + 0.13f * (float) Math.sqrt(data.flow[c]) : 2 + 0.12f * (float) Math.sqrt(data.flow[c]));
                if (organic && t <= 1 && dist - BULGE * blocksPerCell - half < best.edge) {
                    // The channel curves through the cell centres instead of kinking at each: a Catmull-Rom spline
                    // from the main branch upstream, through this cell and its receiver, on to the next one down.
                    int up = mainDonor[c], down = data.receiver[r];
                    double pu0 = up < 0 ? 2 * au - bu : au + wrap(up % w - c % w), pv0 = up < 0 ? 2 * cy - bv : up / w;
                    double pu3 = down < 0 ? 2 * bu - au : bu + wrap(down % w - r % w), pv3 = down < 0 ? 2 * bv - cy : down / w;
                    double bestD = Double.MAX_VALUE, prevU = au, prevV = cy;
                    for (int k = 1; k <= SPLINE_STEPS; k++) {
                        double s = k / (double) SPLINE_STEPS;
                        double qu = catmullD(pu0, au, bu, pu3, s), qv = catmullD(pv0, cy, bv, pv3, s);
                        double eu = qu - prevU, ev = qv - prevV, len2 = eu * eu + ev * ev;
                        double f = len2 == 0 ? 0 : Math.clamp(((u - prevU) * eu + (v - prevV) * ev) / len2, 0, 1);
                        double dd = hyp(u - prevU - f * eu, v - prevV - f * ev);
                        if (dd < bestD) { bestD = dd; t = (k - 1 + f) / SPLINE_STEPS; nu = prevU + f * eu - u; nv = prevV + f * ev - v; }
                        prevU = qu;
                        prevV = qv;
                    }
                    dist = (float) bestD * blocksPerCell;
                }
                if (dist - half < best.edge) {
                    if (to != null) {
                        double len = Math.max(1e-9, hyp(nu, nv));
                        if ((to[0] != 0 || to[1] != 0) && (nu * to[0] + nv * to[1]) / len > -SPUR_OPPOSITE) continue;
                        to[2] = nu / len;
                        to[3] = nv / len;
                    }
                    float[] lv = minIce == 0 ? riverLevel : groundY; // glacial troughs follow the ground, rivers their own level
                    float top = lv[c], bottom = Math.max(lv[r], SEA_Y - 1), along = (float) Math.min(t, 1);
                    float cut = (groundY[c] - lv[c]) + along * ((groundY[r] - lv[r]) - (groundY[c] - lv[c]));
                    best = new River(dist - half, half, top + along * (bottom - top), data.ice[c], data.flow[c], top, bottom, along, c, cut);
                }
            }
        return best;
    }

    /**
     * The planet map as the game builds it, one pixel per cell: what stands at each cell's centre, with the warp,
     * rivers, lakes and volcanoes the player will actually find there. Geology shows rock provinces instead of biomes.
     */
    public int[] mapColors(boolean geology) {
        int[] rgb = new int[w * h], top = new int[w * h];
        IntStream.range(0, h).parallel().forEach(cy -> {
            Valleys.COARSE_ONLY.set(true); // format 131: a pixel per cell needs no fine regions, and all of them would take minutes
            try {
            for (int cx = 0; cx < w; cx++) {
                int g = cx + cy * w, x = wrap(cx - originX) * blocksPerCell, z = (cy - originY) * blocksPerCell;
                Column c = column(x, z);
                top[g] = c.ground();
                boolean sea = c.water() == SEA_Y - 1 && c.ground() < SEA_Y - 1;
                // Rivers are narrower than a pixel and the warp bends them, so near a channel look at the pixel's own
                // blocks: it is water on the map only if the game really puts water somewhere in it.
                boolean river = !sea && c.water() != Column.NO_WATER;
                double sx = x / (double) zoom, sz = z / (double) zoom;
                int reach = blocksPerCell / 2 - 2, step = Math.max(7, 2 * reach / 8); // a 5x5 grid at zoom 1, 9x9 above
                boolean near = !sea && !river && nearestRiver(warpU(sx, sz), warpV(sx, sz), (byte) 0, Hydrology.RIVER_AREA).edge < 1.5f * blocksPerCell;
                Biome biome = c.biome();
                if (near)
                    search:
                    for (int oz = -reach; oz <= reach; oz += step)
                        for (int ox = -reach; ox <= reach; ox += step) {
                            double px = (x + ox) / (double) zoom, pz = (z + oz) / (double) zoom, pu = warpU(px, pz), pv = warpV(px, pz);
                            if (riverAt(px, pz, pu, pv).edge > 2 && cubic(lakes, pu, pv) < 0.4f) continue; // cheap: only a likely channel gets a full column
                            Column s = column(x + ox, z + oz);
                            if (s.water() != Column.NO_WATER) { // a fjord counts too: it is narrower than a pixel
                                river = true;
                                break search;
                            }
                        }
                // A river through dry land waters a green strip narrower than a pixel (format 38): show it, as the Nile
                // shows from space, by the greenest of the pixel's own blocks.
                if (near && !river && wetBanks && !geology && (biome == Biome.DESERT || biome == Biome.STEPPE || biome == Biome.BADLANDS))
                    green:
                    for (int oz = -reach; oz <= reach; oz += step)
                        for (int ox = -reach; ox <= reach; ox += step) {
                            Biome b = column(x + ox, z + oz).biome();
                            if (b == Biome.SAVANNA || b == Biome.GRASSLAND || b == Biome.TEMPERATE_FOREST || b == Biome.TROPICAL_SEASONAL_FOREST) {
                                biome = b;
                                break green;
                            }
                        }
                rgb[g] = c.lava() != Column.NO_WATER ? LAVA_COLOR : river ? WATER_COLOR : c.ice() != Column.NO_WATER && !geology ? GLACIER_COLOR
                        : geology ? c.rock().color : biome.color;
            }
            } finally { Valleys.COARSE_ONLY.set(false); } // the pool's threads build game terrain too
        });
        for (int g = 0; g < rgb.length; g++) { // hillshade, light from the west
            int x = g % w, row = g - x;
            if (rgb[g] == WATER_COLOR || top[g] < SEA_Y - 1) continue;
            float f = Math.clamp(1 + (top[row + Math.floorMod(x - 1, w)] - top[row + (x + 1) % w]) * 0.015f, 0.4f, 1.6f);
            int c = rgb[g], r = c >> 16 & 255, gr = c >> 8 & 255, b = c & 255;
            rgb[g] = f <= 1 ? (int) (r * f) << 16 | (int) (gr * f) << 8 | (int) (b * f)
                    : (int) (r + (255 - r) * (f - 1)) << 16 | (int) (gr + (255 - gr) * (f - 1)) << 8 | (int) (b + (255 - b) * (f - 1));
        }
        for (Volcano v : data.volcanoes) { // a small plus: red if erupting, dark brown if not
            if (v.gone()) continue;
            int x = (int) v.u(), y = (int) v.v(), c = v.active() ? ACTIVE_VOLCANO_COLOR : EXTINCT_VOLCANO_COLOR;
            for (int k = -1; k <= 1; k++) {
                rgb[Math.floorMod(x + k, w) + y * w] = c;
                rgb[x + Math.clamp(y + k, 0, h - 1) * w] = c;
            }
        }
        return rgb;
    }

    /**
     * From format 28: the level of the nearest lake cell, so where two lakes at different levels lie close each keeps
     * its own; and the level of a higher lake when this spot is on the narrow sill between them (else NaN).
     */
    private float[] nearestLake(double u, double v) {
        int iu = (int) Math.round(u), iv = (int) Math.round(v);
        float level = Float.NaN, high = Float.NaN;
        double best = Double.MAX_VALUE, bestHigh = Double.MAX_VALUE;
        for (int dy = -2; dy <= 2; dy++)
            for (int dx = -2; dx <= 2; dx++) {
                float l = lakeY[cell(iu + dx, iv + dy)];
                if (Float.isNaN(l)) continue;
                double d = hyp(iu + dx - u, iv + dy - v);
                if (d < best) { best = d; level = l; }
            }
        for (int dy = -2; dy <= 2; dy++)
            for (int dx = -2; dx <= 2; dx++) {
                float l = lakeY[cell(iu + dx, iv + dy)];
                double d = hyp(iu + dx - u, iv + dy - v);
                if (!Float.isNaN(l) && l > level + 1 && d < bestHigh) { bestHigh = d; high = l; }
            }
        return new float[]{level, bestHigh - best < LAKE_SILL ? high : Float.NaN};
    }

    /** Highest lake surface within two cells: one level per lake, shared by its water and its shores. */
    private float lakeLevel(int iu, int iv) {
        float level = Float.NaN;
        for (int dy = -2; dy <= 2; dy++)
            for (int dx = -2; dx <= 2; dx++) {
                float l = lakeY[cell(iu + dx, iv + dy)];
                if (!Float.isNaN(l) && (Float.isNaN(level) || l > level)) level = l;
            }
        return level;
    }

    /** Cheap version for biome lookups: no rivers, no detail noise. */
    /**
     * biomeAt, read from a rockfall tile or a square of plain columns already worked out where there is one: the game
     * asks for biomes just before it builds a chunk, and building the whole column again for each was ~8% of the
     * generator's time. Rockfall keeps biomes, so the answer is the same. Never works out a tile just for this.
     */
    public Biome biomeAtCached(int realX, int realZ) {
        if (!richBiomes || fineRegions()) return biomeAt(realX, realZ); // a tile's biomes saw the fine valleys, biomeAt doesn't there
        Column c = ready(relaxedTiles, realX, realZ, RELAX_TILE);
        if (c == null) c = ready(baseBlocks, realX, realZ, BASE_BLOCK);
        return c != null ? c.biome() : biomeAt(realX, realZ);
    }

    /** The column at (x, z) from a square of side size in the cache, or null if that square isn't finished. */
    private static Column ready(java.util.concurrent.ConcurrentHashMap<Long, java.util.concurrent.CompletableFuture<Column[]>> map, int x, int z, int size) {
        int kx = Math.floorDiv(x, size), kz = Math.floorDiv(z, size);
        var f = map.get((long) kx << 32 | (kz & 0xffffffffL));
        return f != null && f.isDone() && !f.isCompletedExceptionally() ? f.join()[(x - kx * size) + (z - kz * size) * size] : null;
    }

    public Biome biomeAt(int realX, int realZ) {
        // rivers and shores need the whole column; format 131: without the fine valley regions, or the game's stronghold
        // and structure searches across the world would build hundreds of them (a Large world stood a minute at 0%)
        if (richBiomes) return (fineRegions() ? coarseColumn(realX, realZ) : column(realX, realZ)).biome();
        double x = realX / (double) zoom, z = realZ / (double) zoom, u = warpU(x, z), v = warpV(x, z);
        float y = cubic(groundY, u, v);
        for (Cone c : conesNear(x, z)) { // so a volcano's summit gets snow and peak biomes, not the plain below
            double d = hyp(wrapBlocks(x - c.x), z - c.z);
            if (d < c.reach() && !c.collapsed) y = Math.max(y, coneY(c, x, z));
        }
        DeltaSpot delta = lowlandRivers ? deltaAt(x, z, u, v) : null;
        if (delta != null && delta.plain && y <= SEA_Y + 2) return marsh(x, z, u, v);
        return biome(x, z, u, v, y);
    }

    /** Delta marsh: mangroves in the tropics, swamp in between, plain tundra or grass where it is cold. */
    private Biome marsh(double x, double z, double u, double v) {
        float t = temperature(u, v, SEA_Y);
        return t > 20 ? Biome.MANGROVE : t > 5 ? Biome.SWAMP : biome(x, z, u, v, SEA_Y);
    }

    /**
     * Climate blended between cells, then corrected to this block's own altitude (snow lines follow terrain).
     * Local weather wobbles around it at several scales, so biomes meet in ragged borders and patches of one
     * reach into the other (groves on the prairie, meadows in the forest) instead of along a smooth line.
     */
    private Biome biome(double x, double z, double u, double v, float y) {
        return biome(x, z, u, v, y, 0);
    }

    static final float STAND_COOL = 2.5f, STAND_WET = 0.3f, STAND_SUMMER = 0.08f, STAND_METRES = 60; // format 154: °C cooler, share wetter, share of the rain in summer more and metres higher a stand counts as at the noise's full swing (most are within half)
    static final float STAND_MIX = 0.4f;    // format 154: times Biome's ecotone margins, the mixed vegetation left round the stands
    /**
     * Format 154: about -1..1, shaded damp ground to open dry ground, in ragged stands a few dozen blocks wide. Real climates
     * meet as woods with clearings, then meadows with groves: soil, slope and shade tip each spot to one side or the other, the
     * more rarely the farther it lies from the border. Tipping the climate itself fades every border by its own distance; an even
     * mix (format 120) stopped at its edges and only five pairs of climates had one. From format 155 the stands are twice as
     * wide and smoother, and Biome.step's ordered steps replace the narrow ring of mixed biomes: with Biomes O' Plenty that held four, and
     * whole borders broke into biomes a chunk wide (a player's report; a new biome every 91 blocks walked).
     */
    private float stands(double x, double z) {
        if (largeStands) {
            double wx = x + 2 * STAND_WARP / zoom * fine(x, z, 128, 162), wz = z + 2 * STAND_WARP / zoom * fine(x, z, 128, 163);
            return fine(wx, wz, 256, 164) + 0.15f * fine(wx, wz, 64, 165);
        }
        double wx = x + STAND_WARP / zoom * fine(x, z, 64, 162), wz = z + STAND_WARP / zoom * fine(x, z, 64, 163); // bent, or the noise's square lattice shows
        return fine(wx, wz, 128, 164) + 0.5f * fine(wx, wz, 32, 165);
    }
    private static final double STAND_WARP = 20; // blocks

    /** banks: mm of rain a river's groundwater stands in for. */
    private Biome biome(double x, double z, double u, double v, float y, float banks) {
        y = climateY(u, v, y);
        float t = localTemperature(x, z, u, v, y), rain = bilinear(data.precipitation, u, v) + banks, rainAndBanks = rain;
        if (organic) rain *= 1 + 0.12f * noise(x, z, 256, 24) + 0.06f * noise(x, z, 64, 25);
        float swing = seasons ? bilinear(data.amplitude, u, v) : 0, summer = seasons ? bilinear(data.summerRain, u, v) : 0;
        float metres = toMetres(y), warm = t, wet = rain;
        if (fadingBelts && metres >= 0 && metres < 2000) { // higher the bare peaks start, by height
            float stand = stands(x, z);
            warm -= STAND_COOL * stand;
            wet *= 1 + STAND_WET * stand;
            summer += STAND_SUMMER * stand; // the Mediterranean ends where the summers get rain
            metres = Math.max(0, metres + STAND_METRES * stand);
        }
        Biome b = seasons ? Biome.classify(metres, warm, wet, swing, summer) : Biome.classify(metres, warm, wet, iceCapBelow);
        if (largeStands && seasons) { // where a river's groundwater grows other vegetation no steps: all of them would crowd its narrow banks
            float plain = banks > 0 ? wet * (1 - banks / rainAndBanks) : wet;
            if (banks <= 0 || Biome.classify(metres, warm, plain, swing, summer) == b) b = Biome.step(b, metres, warm, plain, swing, summer);
            if (tallJungles) b = Biome.wetTropics(b, plain, summer);
        } else if (ecotones && seasons) b = Biome.ecotone(b, metres, warm, wet, swing, summer, fadingBelts ? STAND_MIX : 1);
        return richBiomes ? zone(b, metres, t, wet, x, z) : b; // snow lies by the plain climate
    }

    /**
     * Patches within the broad climate zones, the way real forests vary: dark forest where it is wettest, birch where
     * cooler, flowers where warmer, a rare cherry grove in warm wet hills; snowy and old-growth taiga; badlands on
     * dry uplands, wooded at their wetter edges.
     */
    private Biome patches(Biome b, float metres, float t, float rain, double x, double z) {
        float patch = noise(x, z, 512, 55) + 0.5f * noise(x, z, 256, 56), other = noise(x, z, 256, 57);
        if ((b == Biome.TEMPERATE_FOREST || b == Biome.GRASSLAND) && t > 12 && t < 18 && rain > 900 && metres > 400 && other > CHERRY_PATCH)
            return Biome.CHERRY_GROVE;
        if (b == Biome.TEMPERATE_FOREST) {
            if (rain > 1000 && patch > 0.15f) return Biome.DARK_FOREST;
            if (t < 12 && rain > 800 && patch < -0.45f) return Biome.OLD_GROWTH_BIRCH_FOREST;
            if (t < 14 && patch < -0.15f) return Biome.BIRCH_FOREST;
            if (t > 13 && other > 0.25f) return Biome.FLOWER_FOREST;
        }
        if (b == Biome.TAIGA) {
            if (longWinters ? winterLook(warpU(x, z), warpV(x, z), t) < 0 : t < 3) return Biome.SNOWY_TAIGA;
            if (rain > 700 && patch > 0.1f) return Biome.OLD_GROWTH_PINE_TAIGA;
        }
        // From format 44 badlands only where soft layered rock (a sedimentary basin) stands high and is cut up (the
        // Colorado Plateau, the Dakota badlands); a high desert on old shield rock is sand and stone (the Sahara, Arabia).
        // From format 101 by the basin rock blurred over cells, with a wandering edge: the nearest cell's rock left
        // straight-edged squares of desert in the badlands (x 4321 z -2568, a player's report).
        if (b == Biome.DESERT && metres > (softBadlands ? SOFT_BADLANDS_METRES : BADLANDS_METRES)
                && (!softBadlands || (raggedBadlands ? bilinear(sediment, warpU(x, z), warpV(x, z)) + BASIN_RAGGED * noise(x, z, 64, 58) > 0.5f
                        : Rock.of(data.rock[cell((int) Math.round(warpU(x, z)), (int) Math.round(warpV(x, z)))]) == Rock.BASIN)))
            return rain > 200 || mesaWoods && metres > MESA_WOODS ? Biome.WOODED_BADLANDS : Biome.BADLANDS; // from format 117 high tops wooded (Mesa Verde's pinyon and juniper)
        if (massifs && b == Biome.ICE_CAP) return noise(x, z, 256, 67) > ICE_SPIKE_PATCH ? Biome.ICE_SPIKES : Biome.SNOWY_PLAINS;
        return b;
    }

    /**
     * Seas by their surface temperature (currents included) and depth; mountainsides in zones by height and
     * climate: snowy slopes under the peaks, spruce groves in the cold wet, alpine meadows, windswept dry uplands.
     */
    private Biome zone(Biome b, float metres, float t, float rain, double x, double z) {
        if (metres < 0) {
            boolean deep = metres < DEEP_SEA;
            return t < -2 ? deep ? Biome.DEEP_FROZEN_OCEAN : Biome.FROZEN_OCEAN : t < 10 ? deep ? Biome.DEEP_COLD_OCEAN : Biome.COLD_OCEAN
                    : t < 20 ? deep ? Biome.DEEP_OCEAN : Biome.OCEAN : t < 25 ? deep ? Biome.DEEP_LUKEWARM_OCEAN : Biome.LUKEWARM_OCEAN : Biome.WARM_OCEAN;
        }
        if (metres < MOUNTAIN_METRES) return forestVariety ? patches(b, metres, t, rain, x, z) : b;
        if (b == Biome.SNOWY_PEAKS) return metres > JAGGED_METRES && t < -6 ? Biome.JAGGED_PEAKS : b;
        if (b == Biome.ROCKY_PEAKS) return b;
        if (t < -2) return Biome.SNOWY_SLOPES;
        if (t < 4) return rain >= 400 ? Biome.GROVE : dryUplands ? Biome.upland(b) : Biome.WINDSWEPT_HILLS;
        if (t < 12 && metres > MEADOW_METRES && rain >= 350 && noise(x, z, 256, 54) > -0.3f) return Biome.MEADOW;
        if (rain < 600) return mesaWoods && bilinear(sediment, warpU(x, z), warpV(x, z)) > 0.5f ? Biome.WOODED_BADLANDS : dryUplands ? Biome.upland(b) : Biome.WINDSWEPT_HILLS; // from format 117 a dry plateau's top is pinyon-juniper woodland (Mesa Verde), not bare windswept upland
        return b;
    }

    /** Annual mean °C at block height y, with the local wobble biomes see. */
    private float localTemperature(double x, double z, double u, double v, float y) {
        return temperature(u, v, y) + (organic ? 1.5f * noise(x, z, 256, 22) + 0.75f * noise(x, z, 64, 23) : 0);
    }

    /** Annual mean °C at real block (x, y, z), as the biomes see it: below 0 snow lies and water freezes. */
    public float snowTemperature(int realX, int realZ, float y) {
        double x = realX / (double) zoom, z = realZ / (double) zoom;
        double u = warpU(x, z), v = warpV(x, z);
        return winterLook(u, v, localTemperature(x, z, u, v, climateY(u, v, y)));
    }

    /**
     * Minecraft has no seasons, so a block shows the state it is in most of the year. Below 0 here it is frozen for
     * more than two-thirds of it (from format 45; before, half: the annual mean): the tundra and the tree line stay
     * white, while boreal Canada and Siberia, frozen ~55% of the year with 16-18 °C summers, keep green taiga and open lakes.
     */
    private float winterLook(double u, double v, float t) {
        return longWinters ? t + FROZEN_MOST * bilinear(data.amplitude, u, v) : t;
    }

    /** Annual mean °C at block height y. */
    private float temperature(double u, double v, float y) {
        float cellTemp = bilinear(data.temperature, u, v), cellMetres = Math.max(bilinear(data.metres, u, v), 0);
        return cellTemp - Climate.LAPSE_RATE * (Math.max(toMetres(y), 0) - cellMetres);
    }

    /** A temperate, dry-footed land cell well away from the coast and off any volcano: the one nearest start, else picked by seed. */
    private int spawnCell(double[] start) {
        boolean[] volcanic = new boolean[w * h];
        for (Volcano v : data.volcanoes) {
            if (v.gone()) continue;
            int reach = Float.isNaN(v.baseMetres()) ? (v.hotspot() ? 34 : 18) // legacy: roughly the widest cone of each kind
                    : (int) Math.ceil(v.radiusBlocks() / BLOCKS_PER_CELL);
            for (int dy = -reach; dy <= reach; dy++)
                for (int dx = -reach; dx <= reach; dx++)
                    if (dx * dx + dy * dy <= reach * reach) volcanic[cell((int) v.u() + dx, (int) v.v() + dy)] = true;
        }
        List<Integer> good = new ArrayList<>();
        int anyLand = 0;
        for (int g = 0; g < w * h; g++) {
            if (data.metres[g] < 0) continue;
            anyLand = g;
            Biome b = Biome.classify(data.metres[g], data.temperature[g], data.precipitation[g], iceCapBelow);
            boolean pleasant = b == Biome.GRASSLAND || b == Biome.TEMPERATE_FOREST || b == Biome.SAVANNA || b == Biome.TROPICAL_SEASONAL_FOREST;
            if (pleasant && !volcanic[g] && Float.isNaN(data.lakeMetres[g]) && data.flow[g] < Hydrology.RIVER_AREA && inland(g, 3)) good.add(g);
        }
        if (good.isEmpty()) return anyLand;
        if (start == null) return good.get(Math.floorMod(Long.hashCode(seed), good.size()));
        // The planet's projection: columns by longitude from -180, equal-area rows (Climate.latitudeAt)
        double x = (start[1] + 180) / 360 * w - 0.5, y = (1 - Math.sin(Math.toRadians(start[0]))) / 2 * h - 0.5;
        return good.stream().min(java.util.Comparator.comparingDouble(g -> {
            double dx = Math.abs(g % w - x);
            return Math.pow(Math.min(dx, w - dx), 2) + Math.pow(g / w - y, 2);
        })).get();
    }

    private boolean inland(int g, int radius) {
        for (int dy = -radius; dy <= radius; dy++)
            for (int dx = -radius; dx <= radius; dx++) {
                int y = g / w + dy;
                if (y < 0 || y >= h || data.metres[cell(g % w + dx, y)] < 0) return false;
            }
        return true;
    }

    /** Degrees north (+) or south (-). */
    public double latitude(double z) {
        return Climate.latitudeAt(originY + 0.5 + z / blocksPerCell, h);
    }

    /** Degrees east (+) or west (-). Spawn is on the 0° meridian, so the wrap seam is the 180° line. */
    public double longitude(double x) {
        double deg = x / circumference * 360 % 360;
        return deg >= 180 ? deg - 360 : deg < -180 ? deg + 360 : deg;
    }

    /** Where block (x, z) lies on the planet map, in cells from its top-left corner; x wraps. */
    public double[] mapPosition(double x, double z) {
        double u = (originX + 0.5 + x / blocksPerCell) % w;
        return new double[]{u < 0 ? u + w : u, originY + 0.5 + z / blocksPerCell};
    }

    /** Block z of the north and south map edges: the poles. */
    public int northPoleZ() {
        return (int) Math.round((-0.5 - originY) * blocksPerCell);
    }

    public int southPoleZ() {
        return (int) Math.round((h - 0.5 - originY) * blocksPerCell);
    }

    /** Block x and z near the centre of a cell (before warping), on the copy of the planet nearest spawn. */
    /** Still-erupting volcanoes' summits at real blocks {x, z}: where the game's eruptions break out. */
    public List<int[]> activeVents() {
        List<int[]> out = new ArrayList<>();
        for (Volcano v : data.volcanoes)
            if (v.active() && !v.gone())
                out.add(new int[]{(int) Math.round(wrapBlocks((v.u() - originX) * BLOCKS_PER_CELL) * zoom), (int) Math.round((v.v() - originY) * BLOCKS_PER_CELL * zoom)});
        return out;
    }

    public int[] blockOf(int cell) {
        return new int[]{wrap(cell % w - originX) * blocksPerCell, (cell / w - originY) * blocksPerCell};
    }

    private double warpU(double x, double z) {
        return originX + x / (double) BLOCKS_PER_CELL + WARP * (noise(x, z, 256, 1) + 0.5 * noise(x, z, 128, 3));
    }

    private double warpV(double x, double z) {
        return originY + z / (double) BLOCKS_PER_CELL + WARP * (noise(x, z, 256, 2) + 0.5 * noise(x, z, 128, 4));
    }

    // ponytail: beyond the poles the last row repeats forever; a world border or the wrap portals (step 6) hide it
    private int cell(int cx, int cy) {
        return (widthMask >= 0 ? cx & widthMask : Math.floorMod(cx, w)) + Math.clamp(cy, 0, h - 1) * w; // the mask: same answer, faster
    }

    /**
     * Distance. From format 43 a plain square root: Math.hypot guards against overflow and underflow at sizes this
     * planet never reaches, and costs about a fifth of a column's time. The two can differ in the last bit, which can
     * flip a rare block, so older planets keep Math.hypot.
     */
    private double hyp(double a, double b) {
        return fastMath ? Math.sqrt(a * a + b * b) : Math.hypot(a, b);
    }

    /** Shortest east-west step between columns, across the seam if that is shorter. */
    private int wrap(int dx) {
        return Math.floorMod(dx + w / 2, w) - w / 2;
    }

    /** Catmull-Rom bicubic over cell centres, so slopes have no creases at cell edges. */
    private float cubic(float[] f, double u, double v) {
        int iu = (int) Math.floor(u), iv = (int) Math.floor(v);
        float fu = (float) (u - iu), fv = (float) (v - iv);
        // The four columns and rows once, not per sample: the same arithmetic in the same order, so the same answer.
        int x0 = cell(iu - 1, 0), x1 = cell(iu, 0), x2 = cell(iu + 1, 0), x3 = cell(iu + 2, 0);
        int r0 = Math.clamp(iv - 1, 0, h - 1) * w, r1 = Math.clamp(iv, 0, h - 1) * w, r2 = Math.clamp(iv + 1, 0, h - 1) * w, r3 = Math.clamp(iv + 2, 0, h - 1) * w;
        return catmull(catmull(f[r0 + x0], f[r0 + x1], f[r0 + x2], f[r0 + x3], fu), catmull(f[r1 + x0], f[r1 + x1], f[r1 + x2], f[r1 + x3], fu),
                catmull(f[r2 + x0], f[r2 + x1], f[r2 + x2], f[r2 + x3], fu), catmull(f[r3 + x0], f[r3 + x1], f[r3 + x2], f[r3 + x3], fu), fv);
    }

    /** Block height of a summit this many metres high at a mountain scale, before detail noise. */
    public static int peakY(float metres, float mountainScale) {
        return Math.round(softCeiling(SEA_Y + metres * mountainScale / LAND_METRES_PER_BLOCK));
    }

    /** Summits ease into the build limit instead of being sliced flat by it. */
    static float softCeiling(float y) {
        float knee = MAX_Y - 150, room = 140;
        return y < knee ? y : knee + room * (1 - (float) Math.exp(-(y - knee) / room));
    }

    private void blur3x3(float[] f) {
        float[] src = f.clone();
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                float sum = 0;
                for (int dy = -1; dy <= 1; dy++)
                    for (int dx = -1; dx <= 1; dx++) sum += src[cell(x + dx, y + dy)];
                f[x + y * w] = sum / 9;
            }
    }

    private float bilinear(float[] f, double u, double v) {
        int iu = (int) Math.floor(u), iv = (int) Math.floor(v);
        float fu = (float) (u - iu), fv = (float) (v - iv);
        float top = f[cell(iu, iv)] + fu * (f[cell(iu + 1, iv)] - f[cell(iu, iv)]);
        float bottom = f[cell(iu, iv + 1)] + fu * (f[cell(iu + 1, iv + 1)] - f[cell(iu, iv + 1)]);
        return top + fv * (bottom - top);
    }

    private static double catmullD(double a, double b, double c, double d, double t) {
        return b + 0.5 * t * (c - a + t * (2 * a - 5 * b + 4 * c - d + t * (3 * (b - c) + d - a)));
    }

    private static float catmull(float a, float b, float c, float d, float t) {
        return b + 0.5f * t * (c - a + t * (2 * a - 5 * b + 4 * c - d + t * (3 * (b - c) + d - a)));
    }

    private static float smoothstep(float t) {
        t = Math.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** Fractal detail, roughly -1..1, periodic around the planet like everything else. */
    private float detail(double x, double z) {
        float sum = 0, amp = 1, total = 0;
        for (int spacing : DETAIL_SPACING) {
            sum += amp * fine(x, z, spacing, spacing);
            total += amp;
            amp *= 0.5f;
        }
        return sum / total;
    }

    /** Noise sized in real blocks, sampled at unzoomed (x, z): the same lattice at every zoom. */
    private float fine(double x, double z, int spacing, int salt) {
        return noise(x, z, spacing / zoom, salt);
    }

    /**
     * Rubble on a glacier's thin edge (lateral and terminal moraines), for ice depth blocks thick. Format 40 laid it
     * wherever the ice was 2 blocks thick or less, so every snout wore an even dark ring (the user: "circle like things").
     * Real debris lies in heaps, dumped where the ice melted back: from format 93 how thick the rubbly ice runs varies
     * over a few dozen blocks and in clumps, so the band widens into dirty lobes, thins and breaks off in clean ice.
     */
    private boolean edgeRubble(double x, double z, int depth) {
        return depth <= (raggedMoraine ? MORAINE_EDGE + MORAINE_SWING * fine(x, z, 32, 101) + MORAINE_CLUMP * fine(x, z, 8, 102) : 2);
    }

    /** 2D gradient noise in unzoomed blocks; the lattice repeats every span blocks in x, so spacing must divide it (powers of two). */
    private float noise(double x, double z, int spacing, int salt) {
        double gx = x / spacing, gz = z / spacing;
        int period = span / spacing, x0 = (int) Math.floor(gx), z0 = (int) Math.floor(gz);
        double fx = gx - x0, fz = gz - z0, sx = fx * fx * (3 - 2 * fx), sz = fz * fz * (3 - 2 * fz);
        double n00 = grad(x0, z0, fx, fz, period, salt), n10 = grad(x0 + 1, z0, fx - 1, fz, period, salt);
        double n01 = grad(x0, z0 + 1, fx, fz - 1, period, salt), n11 = grad(x0 + 1, z0 + 1, fx - 1, fz - 1, period, salt);
        double top = n00 + sx * (n10 - n00), bottom = n01 + sx * (n11 - n01);
        return (float) ((top + sz * (bottom - top)) * 1.4);
    }

    private double grad(int ix, int iz, double dx, double dz, int period, int salt) {
        long hsh = seed ^ (((period & (period - 1)) == 0 ? ix & (period - 1) : Math.floorMod(ix, period)) * 0x9E3779B97F4A7C15L) ^ (iz * 0xC2B2AE3D27D4EB4FL) ^ (salt * 0x165667B19E3779F9L);
        hsh = (hsh ^ (hsh >>> 30)) * 0xBF58476D1CE4E5B9L;
        hsh = (hsh ^ (hsh >>> 27)) * 0x94D049BB133111EBL;
        double a = ((hsh ^ (hsh >>> 31)) & 1023) * (Math.PI * 2 / 1024);
        return Math.cos(a) * dx + Math.sin(a) * dz;
    }
}
