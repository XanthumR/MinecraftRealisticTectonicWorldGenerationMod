# Realistic Tectonic World Generation (Fabric, Minecraft 26.2)

This is the `fabric` branch: Fabric Loader 0.20, Fabric API, Minecraft 26.2 (unobfuscated: Mojang's names, nothing
remapped), Java 25, for official Voxy. The NeoForge 1.21.1 version lives on `main`; the simulation (`sim/`) is the same
code on both, so port sim changes across with `git cherry-pick`.

A Minecraft mod that simulates a planet (plates → erosion and rivers → climate and biomes) and builds terrain from it.
The world is a cylinder: X wraps east-west, the poles are a barrier. The user wants **a balance of realism and
gameplay** and play-tests in the client themselves.

## Layout
- `src/main/java/com/realtectonics/sim`: the simulation. **No Minecraft classes here**, so it runs headless in jshell and tests.
  - `Planet`: plates, collisions, subduction, rifts, hotspots, volcanoes, the supercontinent cycle (`mantleFlow`, `plan`).
    Land is kept by `growArcs` (format 109: arcs behind trenches make crust that rises as island chains, `arcIslands`) against
    what collisions consume (every overlapping continent cell is folded onto the winner, past `MAX_CRUST` lost; `COLLISION_DRAG`
    0.03 stops them soon); before 109 a 1200-step planet went from 30% land to 17%, erosion played no part (`landloss` numbers in docs/FORMATS.md).
    Back-arc seas (format 110, `splitBackArc`): where `backArc` stretching passes 0.4 the arc strip tears off into a slot freed by
    welding the smallest plate on (`weldOn`), rolls back toward its trench for `SPLIT_LIFE` steps (`Plate.parent`, `pullX/Y`), then
    moves with its parent; `spreadEvenly` fills the gap with new sea floor. Thinning the stretched crust in place never opened one (land creep refilled it).
    Collision belts (format 112): folded crust piles onto the winner's edge cell (`compositeRow`), so `diffuseRow` lets crust past `THICK`
    flow to lower neighbours on its plate (else one-cell 8 km walls, the excess deleted at `MAX_CRUST`), and `Hydrology.beltUplift` keeps
    belts that collided in the last ~50 steps (`Planet.orogeny`, not saved) rising through the 50 erosion passes; before, the passes wore every belt to ~1.2 km.
    Plates turn (format 116): `Plate.ang/spin` about a pivot (`px/py`), global cell to plate cell through `local()` (three Paeth shears: one to one,
    so no crust doubled or lost and rows stay parallel-safe; `global()` inverts it); a rifted or torn-off piece is `relay`ed into a fresh
    unturned frame about its own middle with its own `setSpin`; trenches, rifts, faults and back-arc stretching use the point velocity
    (`velX/velY`). Compositing looks a turned plate up only on rows within `NEAR_ROWS` of rows it owns (`nearRow`): crust a turn carries
    over a pole stays hidden there instead of appearing at the other pole. ~1.45x the plate sim's time.
    Plates keep their crust in 64-cell tiles allocated only where they hold any (`Plate.get/set`), so ~250 plates fit on Huge.
    `scaleWidth` (`PlanetSettings.mediumContinents`, "Continents: Medium-sized"): on Large/Huge the continents, plates, noise
    and climate rates stay Medium-sized and there are (w/1024)² of each (one supercontinent per Medium's worth, `homes`;
    pieces drift from their own home, no gathering; the Plates slider counts per Medium, capped at 256 by the byte plate map).
    Sim only: old planets are saved, so no format bump. `planethash.jsh` must keep normal planets' hashes; `continents.jsh` compares relief.
  - `PlanetData`: the whole run (`generate`), the save file, and `FORMAT`.
  - `Hydrology`: Rho8 routing, stream-power erosion, glaciers, lakes, volcano cones. Differential erosion (format 117, `caprock`/`rockRates`):
    `plateaus` lifts 3 ovals of flat-lying platform per Medium planet 3.2 km before the erosion (only the beds: belts and arcs keep their
    height; `plateau` passed to `Geology.provinces`, which keeps them BASIN), and platform 300 m+ (`Geology.platform`) is beds 250 m deep, each
    a 100 m hard top (0.3x, patchy) over shale (12x); an edge 80 m above a neighbour's bed foot is undercut; drier, the starker. Soft creep is
    capped (`CREEP_FASTEST`) or the update swings into a checkerboard. Plateau tops end ~1.7-1.9 km, a median 111 blocks over the plain within 8 cells.
    Mesas themselves (1-10 km, 1-8 blocks at Medium) are below the 32-block cell: the sim makes escarpments and wide shale valleys,
    `Terrain.tableland`'s stairs the steps; two block-scale tries (layered Valleys, layered rockfall) made no cliffs (memory `mesas-tried`).
  - `Climate`: yearly temperature (6.5 °C/km lapse), currents, rain with moisture recycling over land (capped 800 mm, plain rain only) and
    föhn drying in the lee, monsoon to 20°, a poleward summer flow off warm seas onto east coasts (`summerFlow`), a subtropical desert belt (`band`: sinking Hadley air
    at 26°, lifted on east coasts poleward of 24° with an ocean to the east), a monsoon drawn farther by a high plateau (`plateauReach`: Tibet) that draws on wet land as well as sea and recycles its own rain,
    blocking (`barrierAhead`: trade air below a pass-less range's crest less U/N turns aside and streams poleward along it, the jets
    east of the Andes and Rockies), monsoon regimes (`monsoonRegime`: a continent covering most latitudes poleward, i.e. Asia,
    reverses the winds, so no year-round trades and no warm western current there: Arabia dry), the eastern flank of the highs
    (`eastFlank`: equatorward coast winds off west coasts at 15-40°, under a 1 km marine layer, stop poleward flows: Baja, Sonora),
    orographic lift along the rows from Smith & Barstad's linear theory (`upslope`, format 130; the monsoon and summer flows still use the 3-cell smoothing), the mass elevation effect (`massElevation`: broad plateaus win back 30% of the lapse cooling: Tibet, the Puna), lake-effect rain. Rates are per cell of a 1024 planet, converted per km (`per()`, `REFERENCE_WIDTH`):
    any new per-cell rate must go through that, or Large planets dry out; check with `tune.sh -R-Dwidth=2048` (a second pass once lakes exist). Checked against the real Köppen map on the Earth planet
    (`tools/koppen.py`): main groups 57% -> 76% agree, all 30 classes 29% -> 42% (format 130); tune with `tools/tune.sh -R-D...` (region numbers from `kregion.py`); random planets now 12-15% desert climate (Earth ~14%), and seasons: `amplitude` (half the summer-winter range) and `summerRain` (rain share in the warm half); `warmMean`/`frozenShare` turn them into melt and frost.
    The player's Temperature (-10..+10 °C) and Rainfall (50-200%) settings (`PlanetSettings.warmer`/`rain`, codec defaults 0 and 1, so old worlds keep their climate; in `sameSimulation`) shift the finished climate in `Climate.shift` before Hydrology, so rivers, glaciers and biomes follow; the winds aren't re-run. `tools/climateopts.jsh` prints the biome shares and maps per setting (seed 777: -5 °C tropical forest 15 -> 4%, temperate forest 11 -> 20%; rain 50% desert 10 -> 18%).
  - `Biome`, `Rock`, `Volcano`, `Dome` (format 107 dome mountains: chosen and bowed up in `Hydrology.domes` before the erosion, saved, cores granite in `Geology`, hogback rings in `Terrain.tableland`; `tools/domes.jsh`), `PlanetSettings`.
  - `EarthData`, `Planet.earth()`: the "Earth" planet (`PlanetSettings.earth`, world type "Tectonic Earth"): real elevation, PB2002 plates
    and boundary steps, Natural Earth lakes, from `src/main/resources/realtectonics/earth/` (built by `tools/earthdata.py`, in the
    planet's equal-area projection). No plate motion; Hydrology skips its made-up shaping, fills fake hollows (`drainEarth`) and
    erodes 3 passes. jshell needs `build/resources/main` on the class path for it (`tools/earth.jsh`). "Start in"
    (`PlanetSettings.start`, `START_PLACES`) puts spawn at the pleasant cell nearest a real place (Europe: Greenwich, so X runs
    with real longitude); 0 = by seed, what worlds from before the setting decode to, so no format bump.
  - `Terrain`: per-block columns (`Column`: ground/water/lava/ice/biome/fold/volcanic/rock/cover).
    `surface()` is the land before rivers; `column()` adds rivers, lakes, cones, ponds and the rest.
    `relaxedColumn()` (what the game uses, format 29+) runs block-scale rockfall over cached 256-block tiles (RELAX_TILE; output is identical for any tile size, `tools/relaxhash.jsh` proves it) (computed once, rows in parallel, early stop); seamless
    because updates are synchronous and the margin exceeds the rounds. From format 33 it first cuts gullies by water flow (`gullies()`: D8 routing, from 41 spread to all lower neighbours and cut only above the local mean, area gathered from GULLY_REACH blocks upslope only, so tiles stay seam-exact; `hillshade.jsh` shows them). Check it with `tools/rockfall.jsh` (seams 0) and `tools/overshoot.jsh` (rubble never above its source: 0). Rate per neighbour must stay <= 1/16 or it grows spires (format 29 bug).
  - `Valleys` (format 100): the high land's relief within cells, from water: steady-state uplift and stream-power erosion
    (Cordonnier et al. 2016) on points `Terrain.VALLEY_STEP` 4 blocks apart (8 read as a dome, 2 spiky and 71 s), Small and
    Medium only (`VALLEY_WIDEST`: Large/Huge would cost 4-16x; Huge on a 16-block grid looked no better than the massifs, which
    they keep), carving priority flood with Rho8 picks, 2 rounds, only the relief
    within each cell kept (B-spline cell mean). Replaces the massif noise in `surface()`. Built once per world, single
    threaded flood: terrain build Medium 1.6 -> 7.8 s, Small 0.7 -> 1.6 s, ~29 bytes a point transient (12M points on seed 777). `tools/valleys.jsh`.
    Mountain types against real twins: `tools/mtntypes.jsh` (one spot per type) + `mtncompare.py` (rendered beside Himalaya, Rainier, Smokies, Sierra Nevada, Black Hills, Monument Valley at Huge x4, with `mtnstats.py` numbers).
- `src/main/java/com/realtectonics/mod`:
  - `TectonicChunkGenerator`: blocks, surfaces, snow, beardifier, cave sealing (`caveCeilings`, format 98: deep under water, roofed on gentle land; `tools/cavecheck.py`), post-decoration snow pass. `decoration()` (passed to `ChunkGenerator`'s constructor) drops William Wythers' Overhauled Overworld's ground disks, extra ores, all its `wythers:terrain/...` repainting (volcanic mud on windswept hills, river carvers, crusts, tepuis), its mesa pines and badlands berries (half the generation speed; our columns lay slopes, scree and snow). Many kept WWOO trees grow only over a marker those disks laid under the soil, so `wwooMarks` lays each vanilla biome's own in the column loop (rooted dirt under savanna and jungle grass, coarse dirt in grove and snowy taiga soil, granite and smooth basalt as the first rock under birch forests and mangroves; underground, so ungated). `tools/wwoo_marks.py <wwoo data dir>` lists what each biome's trees test; `tools/wwootrees.py` counts logs on the dev server. It extends
    `ChunkGenerator` and holds a vanilla `NoiseBasedChunkGenerator` (final in 26.x) only for carvers and first mobs. `moddedGround()`
    lays BOP's own ground (podzol, coarse dirt, orange sand, terracotta bands, gravel) in its biomes, over plain grass and sand only.
  - `TectonicBiomeSource`: maps sim biomes to vanilla biomes, or with the `biomesoplenty` pack to realistic Biomes O' Plenty
    biomes: `biomesoplenty` one per climate (`biomesOPlenty()`), `biomesoplenty_varied` several per climate picked by
    `Terrain.variety` in ~340-block patches (`varied()`). The preset says `"pack": "auto"` (= varied when BOP is loaded), saved resolved at world creation; worlds without the field stay
    vanilla. Biome mods register into vanilla's multi-noise source, which ours replaces, so they appear only through this table.
  - `RealTectonics` (Fabric `ModInitializer`): registers the generator and biome source, loads or saves `planet.bin`
    on `SERVER_STARTING`, keeps players off the poles. `MapTeleport`: the map's teleport packet (Fabric networking).
  - `client/`: `RealTectonicsClient` (map key), `PlanetScreen` sliders and a flat or 3D map (`sim/Relief`; `tools/relief.jsh`), `MapScreen`. Screens draw through 26.x's
    `GuiGraphicsExtractor` in `extractRenderState`.
  - `mixin/PresetEditorMixin`: adds the world type's "Customize" screen (Fabric API has no hook for preset editors).
  - BOP biome ids are checked against the mods' data files before lookup (`TectonicBiomeSource.exists`): on 26.x asking
    the registry for a missing biome (BOP 26.2 dropped `grassland`, `aspen_glade`) stops the world from loading.

## The user's principle: simulate, don't stamp
The user wants **most things simulated**: features should come out of the planet simulation (plates, erosion, lakes,
climate), not be stamped into blocks afterwards. Stamped features cut through whatever is there; for example, the
format 21 calderas sliced mountains. Prefer to put a feature into the sim's cells (`Hydrology`/`Planet`) and let
routing, lakes and erosion act on it; keep per-block work for detail finer than a cell (32 blocks). Example: format 22
calderas collapse in `Hydrology.collapseCalderas` after erosion, never below the pre-volcano land, and their lakes
come from `markLakes`.

## Rules that keep old worlds intact
- Every change to how terrain looks goes behind a **format flag**:
  - Bump `PlanetData.FORMAT`, add a line to its comment, and add a `private final boolean x; // ...: format N` field in `Terrain`.
  - Set it as `x = data.format >= N` and gate the new code on it. Old worlds keep their look and get no chunk seams.
  - Current format: **130** (sim only: the winds' orographic rain from Smith & Barstad's linear theory (2004, `Climate.upslope`), per row by FFT: the lift a mountain wave gives, `CONDENSE_TIME`/`FALL_TIME` 3000 s drifting the rain over the crest; the climate runs on the planet before erosion, where a collision belt can stand as an 8 km one-cell wall out of the sea, and the old 3-cell smoothing let it wring out 32,000 mm (seed 777), now 9,800 (Earth's record ~12,000); Köppen 75.1 -> 76.0%; 129 river banks level with the water again: format 118's bank guard rounded the river level up (`ceil`) while the water fills to `floor(river.y)`, so 82% of river edges stood a block over the water as a rim (95% level at 117); now `floor(river.y + BANK_PAD)` (0.3: the water a little upstream stands that much higher, less let banks spill): 77% level, 21% a block up, spills as at 128; 128 canyons into tablelands in wetter country: `canyons()` lets rivers on tableland (sediment, from `TABLE_LOW`) cut up to `TABLE_CANYON_RAIN` 1500 mm instead of `CANYON_RAIN` 400 (a seed's tableland river cells cut 151 -> 399 of 903); 127 hard and soft tableland beds: each bed `k` of `tableland`'s stairs is hard with `CLIFF_SHARE` 0.4's chance (hashed per bed, so the same along a plateau) and stands as a cliff; soft ones keep `CLIFF_LEDGES` 0.2 of their step, talus slopes with faint ledges: uneven stairs instead of a cliff every 24 blocks; the caprock (the topmost bed under `plateauTop`, the highest smooth land `PLATEAU_REACH` 4 cells round, `plateauTops()`) always a cliff; 126 buttes and mesas in front of tableland cliffs: where the land `BUTTE_REACH` 2 cells round stands a bed or more higher, 64- and 32-block noise past `BUTTE_RARE` raises flat-lying-bed ground to the plateau's own caprock level (`butte`, `butteShare`, after `tableland` and not gated by its height), and relaxTile makes those columns `BUTTE_HARD` 8x as strong so their walls stand (only where a column drops a block or more, and only in tiles with plateau rock near: `plateauRockNear`; rockfall time unchanged); 125 wet-tropics river banks mud only where level with the water beside them (`wetMudOnly`, `TectonicChunkGenerator.levelWithWater`); a bank a block over the river grass (mud under mangroves), not a dark mud rim; 124 glaciers in the valleys: in relaxTile the ice stands at most `ICE_FILL` 48 blocks over the valley floor round (the lowest rock within `ICE_FLOOR_REACH` 16, blurred as the bed is), so ridges above it stand bare instead of under one smooth sheet (a high range 60% -> 35% ice); ice that would sink under a river or lake's water is dropped; 123 jagged crests: where the valleys' relief stands 10+ blocks over its mean 16 blocks round (a crest), 32- and 16-block noise raises summits and lowers cols up to `CREST_JAG` 20 blocks (x1.5), from 60 blocks over the sea (`crest`): a rugged range 114 -> 144 summits in 224 blocks (Alps 92-142), a smooth ice-capped one 49 -> 52; a narrower band first made combs of thin teeth; 122 hard rock keeps steep ridges however low it stands: on collision-belt and arc rock (`hardRock`, blended over the 4 cells) Valleys' ridges get the steepness of `VALLEY_STEEP` 120 blocks of relief (up to 4x their own, never past the cap) while the cap still bounds their height (`Land` out[4], Valleys' `steep`), so old ranges and volcano flanks get Smokies-like ridges; basins and cratons unchanged; 121 valley relief capped per block of cell width: `VALLEY_CAP` x World scale and one smoothing pass at scale 2+ (`zoomedValleys`), so a zoomed world's massifs get side ridges and valleys as deep for their width as at scale 1; scale 1 unchanged; 120 in-between biomes: where 15% more or less rain or 1.5 °C either way would make a spot its neighbour's class, the belt between them is an ecotone (`Biome.ecotone`): forest-steppe, forest-tundra, semi-desert, wooded savanna, mixed forest, with BOP's in-between biomes or vanilla's two neighbours in patches (`TectonicBiomeSource.mix`); the Mediterranean class (mild winters, 12-20 °C, under 30% of the rain in the warm half); biomes only these bring are offered only to 120+ worlds (`ecotoneOnly`); 119 crags (ledges on 10-block rock bands and knobs on steep high ground) tried and removed at the user's request: in game every steep slope stood in even terraces, like steps; 119 adds nothing now; 118 concave mountains: the smooth surface bent between the valley floor and the tops round as a power 1.5 (`concave`, `footY/topY`), so foothills sink and spread and upper slopes steepen, summits keep their height and the block relief rides on top; the glacier ice bent with it; banks never under their river (a guard at the end of `column`); 117 differential erosion: uplifted sedimentary plateaus (sim, 3 a Medium planet, 3.2 km) of hard and soft beds, so they stand as stepped mesas ~100 blocks over the plain and rivers that cut through widen into shale lowlands; Valleys keeps flat-lying beds' tops flat (`TABLE_CALM`); dry plateau tops wooded badlands, badlands over 1.5 km too (`mesaWoods`); 116 sim only: plates turn as well as slide, small ones faster, so a boundary can close at one end and slide or open at the other, arcs curve, rifts open like scissors; 115 caldera rims calm: Valleys raises no ridges over a collapsed volcano's caldera and rim (`rimCalm`), which stood as a thin wall of spires; 114 summit craters drawn out and scalloped like 113's maars (`craterDistance`, `craterReach`, `lobes`; calderas stay round); 113 maars drawn out and scalloped (`maarReach`: 2nd, 3rd and 5th harmonics, `MAAR_RAGGED`), their crater and tuff edges frayed by 16-block noise; 112 ridge mountains: thick crust flows inland, belts still colliding keep rising while the rivers cut them, so young ranges stand 3-7.7 km instead of ~1.2; valley relief capped at 60 blocks a cell, or tall belts turn to spires; 111 valleys cut 1.5x as deep into high land, ridges standing 1.5x as high over them (`VALLEY_DEPTH`, Small/Medium); 110 sim only: back-arc seas, the arc strip behind a hard-stretched trench torn off as its own plate and rolled back, new sea floor opening behind it, 3-4 times a 300-step run; 109 sim only: arcs behind trenches make crust that rises as island chains, colliding continents brake 15x harder, so land keeps ~30% at 300 steps and ~27% at 1200 instead of 25% and 17%; 108 tilted fault blocks (the Sierra Nevada): a crest over a scarp facing the stretched basins, a long back slope toward the trench, at block scale (`tiltBlock`); 107 dome mountains: ovals bowed up ~2.5 km deep in calm continent before the erosion, granite cores, hogback rings from the bowed beds; 106 sim only: a hotspot volcano at least 4 cells from the last on its plate, a slow plate feeding one bigger shield; 105 a crater on a steep slope a bowl following it, open downhill, not a shaft into the hill; 104 rivers rise as creeks narrowing to a point, banks running in and out round the spring; 103 rivers run on into their lake's water instead of stopping on its dry shore flat; 102 sim only: rift coasts as ragged as the outer coasts; 101 badlands blend into desert across their basin rock's edge, no more squares; 100 valleys cut by water into high land, branching like a tree (`Valleys`); 99 newer Minecraft's biomes where the game has them, Vanilla Backport on 1.21.1 or 26.x's own: pale garden in a fifth of dark forest, dappled forest in a fifth of temperate forest, sulfur caves in volcanic arcs and under volcanoes; 98 caves stay 16 blocks under water and beside it, and open to the sky only where the land has 8+ blocks of relief within 8: hillsides, cliffs, mountains; 97 natural volcano shapes: small bulges, cones drawn out along their vents, gullied upper flanks, a ragged summit edge; tuyas where the Ice Age ice covered a volcano's base; 96 cenotes of four kinds: jug wells, cylinders, aguadas, half-fallen caves with rubble ramps and islets, deeper inland, vines down their walls; 95 oases where wadis gather groundwater in warm desert; 94 no dune seas; 93 ragged moraines of mixed rock on glacier edges; 92 ore deposits from the geology: porphyry copper under extinct arc volcanoes, veins round erupting ones, kimberlite pipes, folded iron, coal and lapis beds, placer gold in rivers; vanilla's ores thinned to a third; 91 travertine terraces where hot springs rise on graben faults; 90 fairy chimneys in valleys cut into ignimbrite, laid after rockfall; gullies and scree on ash and tuff; 89 ignimbrite plains round supervolcanoes, laid before the last erosion, tuff under their soil; 88 maars: explosion craters with tuff rings and lakes round young volcanoes in wet country; 87 magma patches round craters, only a few vents on the flanks; 86 erupting arc volcanoes' ash downwind as bare tuff; 85 blown volcanoes: horseshoe craters, debris avalanches with hummocks; 84 erupting summits bury relief only down to the planet's surface; 83 craters cut from the land round them; 82 no river drawn across a lake; 81 supervolcano calderas and lava domes; 80 calm rock as hilly as its valleys are deep; 79 atolls only on sunken land, calderas within 1,200 m of their rim; 78 fjords, 77 tablelands, 76 horsts and grabens, 75 the first fault blocks). Formats 65-71 (rain thinning with height, young rifts, side valleys, ores by province) were
    tried and reverted with git at the user's request: planets saved at 65-71 no longer load (`load()` refuses them);
    the next format is 131. `docs/FORMATS.md` says what each format added and why (most fix a bug the user saw);
    read its "recurring causes" before fixing an unnatural spot: stamps, on/off thresholds, unstable updates, tile seams.
- Noise and grid spacings must be **powers of two** (the planet wraps; the seam test fails otherwise).
- Water must never spill onto lower dry ground. Waterfalls dropping into lower water are fine. Every new water or terrain feature gets a spill check.
- `PlanetSettings` fields with codec defaults keep old worlds loading. `sameSimulation()` says which settings need a re-run.

## Scale facts (the answers to "why does X look like that")
- Cell = 32 × zoom blocks. Land is 15 m per block at Mountains 1.0.
- At Medium size and zoom 1, a block is about 1.2 km wide, so height is stretched about 80×. Huge with 4× is about 5×.
- So "thin, needle mountains" means scale first. World scale and the Mountains slider are the levers.
- Against real terrain (`tools/realdem.py`, Medium, 1.22 km grid): game mountain belts have mean slope ~0.7° vs 4.5-10° real,
  relief within 10 km ~150 m vs 700-1500 m, spectral slope 3.6-4.4 vs 2.4-3.1 (too little 1-10 km valley relief; format 100's valleys: 2,500 m belts' 10 km relief 74-121 -> 87-207 m; format 111's 1.5x depth: 117-196 -> 147-264 m, slope 0.6-1.0 -> 0.8-1.3°); the
  highest game plateaus sit at ~7 km median vs Tibet's ~5 km.
- Temperature falls about 0.1 °C per block at Mountains 1.0.
- Memory (seed 777, planet + Terrain, 2026-11-18): Medium peaks ~0.5 GB of heap; Large runs in a 1.5 GB cap (0.7 GB live, 52-71 s);
  Huge in a 4 GB cap (2.3-2.9 GB live, 211 s, 449 s with Medium-sized continents), ~2 GB kept. With the game itself the Size tooltip
  says ~6 GB for Large, 8+ for Huge; the launcher's default 2 GB crashes them (a player's report).

## Workflow and tools (scripts in `tools/`, renders in `out/`; `build/` is Gradle's and may be wiped)
- Speed: `tools/genab.sh` (whole pipeline on the dev server, its three areas 49/86/91 chunks/s; Distant Horizons takes about half the CPU
  samples there but only 10-16% of the speed), `relaxhash.jsh`
  (terrain area time and an output hash that must not change in pure speed work). Minecraft runs each chunk's steps on one
  worldgen mailbox, one at a time: anything done inline there (features, carvers, our cave sealing) holds every chunk up,
  so `fillFromNoise` hands its work to its own plain-thread pool (`FILL`), as vanilla's does (+16-36%). Profile with `jcmd <pid> JFR.start` or the
  `jdk.jfr.Recording` API inside jshell (the jshell JVM is killed, so -XX:StartFlightRecording never dumps).
- Gradle needs Java 25: prefix commands with `JAVA_HOME="/c/Program Files/Java/jdk-25.0.4"` (Gradle 9.8.1, Loom 1.19.1).
- Compile: `./gradlew compileJava -q`. Tests: `./gradlew test -q`. Jar: `./gradlew build -q`.
- **The `Terrain` constructor too** (8,008 bytes at format 98: every loop in it ran interpreted, world load 4.4 s; cones moved
  to `cones()`, 6,696 bytes, 1.6 s). Keep it under 8,000.
- **`Terrain.column(double, double, boolean)` is ~7,500 bytes of bytecode (lake shores moved to `lakeShore`, crater pits to `pit`, ponds and oases to `pond`, sinkholes to `karst`; ~7,240 at format 96); the JIT never compiles a method over 8,000**
  (HotSpot's DontCompileHugeMethods), and the generator would then run interpreted, many times slower. Put new features in
  their own methods; check the size with `javap -c -p` (largest offset) after adding to it.
- Speed work must keep `relaxhash.jsh` hashes: format 46 `acba683bd8c9b0cb` (`-Dfmt=46`), the file's own format
  `d4fc4b2912dbcb9`. `relaxprof.jsh` shows where the time goes. Measured dead ends: per-thread memos of river splines and
  pond sites (no gain), tile work on half the cores (smooth but slow).
- jshell: `"/c/Program Files/Java/jdk-25.0.4/bin/jshell" -R-Xmx6g [-R-Dkey=val] --class-path build/classes/java/main tools/X.jsh`
  - Most scripts build seed 777 at `PlanetSettings.DEFAULT` with `new Terrain(d, 777, 1, 1, 2)`.
  - Set `d.format = N` before building a `Terrain` to compare before and after.
- Multi-line edits: a Python script that starts with `exec(open('tools/edit_glacier.py').read().split("C = ")[0])`, then calls `edit(path, [(old, new), ...])`.
  - Each `old` must occur exactly once.
  - **Match whole lines including trailing comments.** Inserting after a field without its comment moves the comment onto the new line.
  - Write these scripts with the Write tool; heredocs break on quotes.
- **Look at renders before claiming terrain looks right.** `tools/README.md` lists the maintained checks (run them after any
  terrain change), the renderers, and the recipe for the user's "is this natural?" screenshots (player position from
  `nbt.py` → `topmap.jsh` → `uview3d.jsh` → `uprofile.jsh` across the spot). The other ~190 scripts are one-offs.
- Spill checks must count glacier ice as a wall (`max(ground, water, ice)`). `falls.jsh` baseline is 0 column edges on seed 777 since format 130's orographic rain (a new planet), 2 since format 117's plateaus (a new planet: river steps at confluences, 7821 4677), 0 since format 116's turning plates (a new planet), 9 since format 112's rising belts (a new planet), 14 since format 110's back-arc seas (a new planet: perched river banks, 2-3 blocks, in two clusters at 8975 7014 and -3958 5757), 3 since format 109's island arcs (a new planet: a stream stepping down a steep new arc island, a perched river bank), 0 since format 102's ragged rifts (a new planet), 2 since format 97's natural cones (a new planet), 16 since colliding land stays with its plate (a new planet; 20 before format 93 kept lava tongues out of rivers), 5 since format 79 (its random samples hit one more old perched bank), 4 since format 62 (Earth-like plate sizes: a new planet), 6 since format 52 (braided rivers keep a channel), 12 since the blocking, monsoon-regime, coast-wind and plateau-warmth climate changes (4 and 23 before; rivers move with the rain) (most along river reaches whose banks stand 1-2
  blocks under the water: open, perched banks); `lakeleak.jsh` 0 on seed 777 since format 102 (1 before: a lake stepping 3 blocks down into its own outlet river, water into water: format 73 by design), 0 on seeds 1-4.
- Dev server, for in-game checks:
  - It runs in `run-server/` (client-only mods would crash a server). The dev client runs in `run-fabric/`, not `run/`:
    `run/` holds the NeoForge version's 1.21.1 worlds, which 26.2 would upgrade for good, and NeoForge mod jars.
  - Append `enable-rcon=true`, `rcon.password=dev`, `rcon.port=25575` and `pause-when-empty-seconds=0` to `run-server/server.properties`
    (26.x pauses an empty server after 60 s, and forceloaded chunks then never generate: `genspeed.py` hangs). The server rewrites the file sorted.
  - Start it with `./gradlew runServer > run/gradle-server.log 2>&1 &` and wait for `Done (`.
  - Send commands with `python tools/rcon.py "cmd"` (`forceload add`, `execute if block ...`). `tools/topblock.py x z` reads a column's top block.
  - Afterwards: `stop`, remove the rcon lines, and `rm -rf run-server/world`.
  - **Never kill the user's client**; only stop processes I started.
- Dev mods, by Modrinth version id: client only (`clientMods`, loaded via `-Dfabric.addMods` so the dev server runs
  without them, as a real one would; on the server Voxy WorldGen's worker crashed loading Voxy's client classes): Sodium,
  Voxy (far terrain as LODs), Voxy WorldGen (generates chunks around the player in the background and feeds Voxy, so
  far terrain shows without exploring; settings in `run-fabric/config/voxyworldgenv2.json` or Mod Menu), Cloth Config,
  Mod Menu, OrthoCamera (orthographic view; Sodium's block face culling must be off for it). Both sides (`localRuntime`): Biomes O' Plenty with TerraBlender and GlitchCore; Streams Reflowing is off (commented out in `build.gradle`; its own streams
  carved over our terrain, ~44 chunks/s on land vs ~90 without; `vanillaWaterFlow=false` in `run-*/config/streamsreflowing.properties`,
  or our rivers' one-block steps spread as sheets).

## Style
- Ponytail: minimal code, reuse helpers in `Terrain` (`noise`/`fine`/`cubic`/`bilinear`/`smoothstep`/`hash01`/`wrapBlocks`/`cell`).
  - Mark shortcuts with `ponytail:` comments, and leave one runnable check per non-trivial feature.
- Comments explain the geology or the reason ("rubble into a river valley is carried away"), matching the existing dense, physical style.
- Constants are `static final` with a comment giving units and meaning.
- Replies to the user are short and plain (casual English, sometimes with typos). They can't see tool output; quote numbers.

## Roadmap
The user's "cons" list, in their order: 1-4 biome transitions, foothills and folds, scree, ponds (done); 5 decorated
rivers and oceans (skipped: they'll use other mods); 6 calderas (done); 7 glacier tongues (done, 23); 8 strike-slip
faults (done, 32; rift escarpments not done). 9 ridges and trenches (done, 35; no axial valleys, abyssal hills or outer rise yet). Also done on request: simulated gullies (33), folded strata (34), varied volcanoes and bigger volcanic islands (36), varied beaches and no gully pits (37), lake-effect rain, green riverbanks and ice-free active craters (38).
10 better plates: supercontinent cycle and ragged continents (39). Wet-country gorges (74), back-arc fault blocks (75, horst and graben 76; rifts and collapsing old ranges could feed the same field), tablelands (77), fjords (78), supervolcanoes and lava domes (81), blown volcanoes with debris avalanches (85), ash fall (86), maars (88), ignimbrite plains (89), fairy chimneys (90), travertine terraces (91), ore deposits (92), ragged moraines (93), dune seas removed at the user's request (94), oases (95), varied cenotes (96), natural volcanoes and tuyas (97), caves deep under rivers and opening only on steep ground (98). Dome mountains (107), tilted fault blocks (108), island arcs that keep the land from shrinking (109), back-arc seas behind torn-off arcs (110), valleys 1.5x as deep (111), ridge mountains that keep rising while they erode (112), ragged maars and craters (113-114), calm caldera rims (115), turning plates (116), differential erosion under caprock (117), concave mountain profiles (118), in-between biomes and the Mediterranean climate (120), valleys as steep at every World scale (121), steep ridges on hard rock however low (122), jagged crests of many summits (123), glaciers in the valleys with bare ridges above (124), mud only at the water's edge on jungle rivers (125), buttes and mesas in front of tableland cliffs (126), tableland cliffs only on hard beds (127), canyons into tablelands in wetter country (128), river banks level with the water (129), orographic rain from Smith & Barstad's linear theory (130). Taller collision ranges were tried twice and reverted (a thrust wedge built walls, then a plateau with an escarpment; memory `taller-ranges-tried`). Flowing-looking glaciers with bare ice and moraines (40). No gully comb on even slopes (41). Volcanoes as eroded as the sim left them, smooth scars, lakes one biome (42). Speed: plain sqrt distances, caves sealed from water only near it (43). Open: rift escarpments, ridge axial valleys, abyssal hills; rain on Earth's wet west coasts still half the real (Bergen 600 vs 2,250 mm, Mumbai 830 vs 2,500), lee sides wet (Yakima 540 vs 200).
The auto-memory `project-roadmap.md` keeps the user's preferences and their reference worlds.
