# Changelog

## Unreleased

- **Geyser basins**: like Yellowstone's, on the floor of supervolcano calderas: a great spring ringed in green, yellow, orange
  and brown, small hot pools and geyser cones on a white mineral flat. With Vanilla Backport the vents are its potent sulfur, so
  the pools steam and the geysers erupt; without it they bubble (new worlds only).
- **Natural sea stacks**: the rock pillars off high cliffs were flat-topped towers with sheer walls; now they have a broad foot,
  narrow upward and end in a broken top, and thin ones are worn low (new worlds only).
- **Hot springs bubble**: their soul sand did nothing until a block beside it changed (also in existing worlds, on new land).

## 0.1.8 (2026-12-31)

- **Create's rocks in the geology**: with the Create mod installed, its rocks are part of the rock layers. Limestone lies in
  lowland basins, crimsite around banded iron ore, asurine in zinc beds in the limestone, veridium in copper beds of volcanic
  ranges, ochrum in gold veins near active volcanoes and scoria between lava flows (new worlds only).
  Removing Create later turns those rocks into air, as with any mod's blocks.
- **Fixed a freeze when opening a second world** (NeoForge): opening another world, or the same one again, without restarting
  the game could leave new chunks unable to generate and the game stuck: no block could be broken or dropped.
- **Rarer sculk and ancient cities**: the deep dark no longer fills the whole deepslate layer under high inland country and
  mountains. It lies there in patches that widen with depth, about as common as in vanilla (new worlds only).
- **No thin rock fins between rivers**: where two rivers run close together before they meet, the strip of land between them
  is a low rounded spur falling to the junction instead of a tall, thin wall of rock (new worlds only).
- **Canyons that feel like canyons**: the land round a canyon now rises while its river saws down through it, as at the Grand
  Canyon, so they stand about twice as deep between steeper, stepped walls. The rest of the land stays as it was (new worlds only).
- **Shores with character**: hard coasts break into rocky points, coves, tide pools and small islets, beaches with much sand
  pile up into grassy dunes, and where no sand arrives the grass runs down to the water. Every beach was one smooth strip of
  sand before (new worlds only).
- **Mountain ranges inside continents**: old seams between the continents that once joined rise as ranges far from the sea, tall
  and snowy near a colliding coast, low and worn deep inland, so the middles of continents are less flat (new worlds only).
- **Lowlands beside mountains**: a young range's weight now bends the land next to it down into a long green plain with
  rivers along the mountains' foot, like the Ganges plain below the Himalaya (new worlds only).
- **No round islands of flat land**: a few volcanoes near the sea stood in a perfect circle of flat land over 1,000 blocks
  wide (new worlds only).
- **Gentler mountains with sharp ridges**: mountainsides are less steep, with smoother valleys to walk through, while the
  main peaks rise to clear rocky ridges (new worlds only).
- **No thin rock walls across the land**: tilted blocks of mountain could stand as a long, thin slice of wall in places far
  from where they belong (new worlds only).
- **Biomes change gradually**: walking from one climate to the next, the land goes over in steps instead of switching along a
  line: jungle, open jungle, savanna full of trees, savanna; forest, forest with clearings, fields with a few trees,
  grassland; desert, scrub, steppe. Best with Biomes O' Plenty (new worlds only).
- **Real jungles**: the rainiest tropics grow tall jungle with big trees, opening into sparse jungle where it gets drier. It was
  nearly all sparse jungle before (new worlds only).
- **Trees on high jungle** with William Wythers' Overhauled Overworld, which left jungles above y 140 bare (new worlds only).
- **Rivers reach their lakes**: some stopped a few blocks short of the lake the map shows them flowing into (new worlds only).
- **Lakes no longer hang over gorges**: where a river leaves a lake through a deep gorge, the lake keeps a rocky rim and pours out
  as a waterfall, instead of its edge standing in the air over dry ground (new worlds only).
- **Waterfalls out of lakes run over rock**: where a river leaves a lake far below its surface, the lake ended in a bare wall of
  water; now a sill of rock holds it and the water pours over a cliff (new worlds only).
- **No walls round small calderas**: a thin blade of rock up to 60 blocks high could stand on the rim (new worlds only).
- **Trees on wooded badlands** with William Wythers' Overhauled Overworld, which left our high plateaus bare (new worlds only).
- **Dry highlands fit their climate**: high, dry land was all "windswept hills", even next to a desert, and bare brown ground
  with William Wythers' Overhauled Overworld. Now it is desert, savanna with scattered trees, scrub, or grassy moorland,
  whichever the climate calls for (new worlds only).
- **Wider mountain ranges**: where continents collide, the mountains spread over twice the width, with long foothills and fewer
  gaps along the range (new worlds only).
- **Wind is now a fluid simulation**: air flows round continents, monsoons blow and the rain belt follows the sun, so deserts,
  forests and rainforests lie where they would on a real planet (new worlds only; making a world takes a few seconds more).
- **Monsoons in front of high mountains**: warm lowlands on the equator side of a great mountain range get summer rain, as India
  does below the Himalaya, instead of desert (new worlds only).
- **Natural rain shadows**: the desert behind a mountain range fans out and fades into savanna instead of ending in straight
  lines, and lakes no longer draw a green stripe across it (new worlds only).
- **Faster world generation**: about 10% more chunks a second; the terrain is the same, in worlds you already have too.
- **Distant Horizons' fast "Surface" mode** draws our land: its coasts, mountains, rivers and trees instead of a sea with
  nothing in it. Works in worlds you already have; far land it saved as sea stays so until its full chunks load, or until you
  delete that world's Distant Horizons data.

## 0.1.7 (2026-12-22)

- **Smoother sandbars**: the sandy barrier islands off soft coasts now slope up out of the sea like the mainland's beaches,
  and dip under the water at their ends, instead of standing as flat slabs with walls 4 blocks tall (new worlds only).
- **Geologist's Hammer**: a new tool that explains the land. Point it at ground, water or a mountain up to 128 blocks away
  and use it: it names the landform (glacial valley, caldera, fault block, waterfall...), says how the planet made it, what
  rock it is, and whether ore is likely below. Craft it from an iron ingot, a copper ingot and two sticks. Works in worlds
  you already have.
- **Ores setting**: a new "Ores" button on the planet screen. Deposits (the default, as before): ore lies where the
  geology put it and is scarce elsewhere. Everywhere: vanilla's ores stay as common as usual everywhere, with the deposits
  on top (about 2.5x the ore). On a dedicated server: `"scarce_ores": false` in `config/realtectonics-planet.json`.
- **Ember's Atlas**: works alongside it. Its world map is on M, so with it installed the planet map opens with N
  (rebind it under Controls; an existing install keeps the key it saved).
- **No walls at river mouths**: where a river drops to the sea across the last strip of coast, its banks no longer stand
  as a thin rock wall over the beach at the height the river had before it fell; below a waterfall the banks come down to
  the lower water instead of standing beside the plunge pool as a wall, and the land beside a big waterfall is no longer
  raised into wide shelves (new worlds only).
- **Plunge pools and fall lines**: the water at the foot of a waterfall digs a deep round pool, wider than the river and
  deeper the taller the fall (up to 12 blocks under the riverbed); and rivers leaving hard rock (granite, folded mountain
  rock) for soft sandstone and limestone fall there far more often, the lip right at the change (new worlds only).
- **No more river-mouth walls out into the sea**: a steep river dropping to the sea no longer holds its banks up at its
  old height all the way to the coast, where they stood as rock walls 20+ blocks tall out into the water (new worlds only).
- **Tiered waterfalls**: a river dropping 20 blocks or more may come down in two or three steps with a pool on each ledge
  instead of one tall leap; some stay one tall fall, and falls into the sea always do (new worlds only).
- **Caves behind waterfalls**: about half of all waterfalls (more where hard rock sits on soft) have a hollow worn into
  the cliff behind the falling water, up to 4 blocks deep and 5 high, that you can walk into from the pool below (new worlds only).
- **No rock pillars beside waterfalls**: where a river bends at a waterfall's lip, the bank beside the plunge pool no longer
  stands as a one-block pillar of rock in the pool (new worlds only).
- **Fewer walls along rivers**: where a river ran higher than the land beside it (in glacier-carved valleys and down
  waterfalls), its banks were raised as rock walls to hold the water in; now the land beside it is a flat bank at the
  water's level instead, and waterfalls no longer raise a strip of land beside their upper pool (new worlds only).
- **No walls along rivers leaving lakes**: the ring of shore that holds a lake in no longer stands the banks of its outlet
  river up at the lake's level, a wall over the river running out below it (new worlds only).

## 0.1.6.1 (2026-12-17)

- **Structures fit the ground**: ocean monuments now sit on the sea floor instead of on tall prismarine stilts in the
  deep oceans; ancient cities stand in their own cleared cavern instead of half buried in stone; strongholds and trial
  chambers under the deep oceans lie under the sea floor instead of standing in open water (new worlds only).

## 0.1.6 (2026-12-15)

- **Server file button**: the planet settings screen saves your settings as the server's
  `config/realtectonics-planet.json`, so you can pick a server's planet with the preview, in single-player.
- **Planet settings on servers**: a dedicated server has no settings screen, so a new world now takes its planet settings
  from `config/realtectonics-planet.json` (only the keys you write, e.g. `{"width": 2048, "zoom": 2}`). The world keeps them
  in its own folder; editing the config later never changes an existing world.
- **Survey for operators only**: servers can keep `/tectonic` (which tells you the nearest ore deposits) to operators with
  `/gamerule realtectonicsSurveyForAll false`, so players explore and prospect for themselves. The planet map (M) already
  works only in single-player.
- **Map legends**: the planet map (M) names the map you are looking at (Biome map, Height map, ...) and shows a
  legend of what its colours mean, and the line under the map says what is under your cursor on that map.
- **Voxel planet preview**: the 3D view on the planet screen is built from cubes like the game's blocks, lit like
  them, splitting into smaller cubes as you zoom in, so hills and slopes show as terraces; just as fast.
- **Volcanoes erupt**: active volcanoes now erupt while you are near (about once every 20 minutes on average), or on
  command with `/tectonic erupt`: the ground rumbles and your view shakes, a blast tears across the crater, a dark ash
  column 100+ blocks high rises from the whole crater with lightning in it, lava bombs fly onto the flanks, and lava
  pours over the rim's low points as several rivers down every side, then cools to fresh black basalt flows. Sized to
  each crater. Turn the automatic ones off with `/gamerule realtectonicsEruptions false`.

## 0.1.5 (2026-12-13)

- **Broader mountains**: big ranges now stand as wide massifs with several summits instead of one thin cone,
  with fewer sheer walls and more slopes you can walk; made for the look in game, where heights are stretched 20-80x
  (new worlds only).
- **Sharp mountain ridges**: mountains now rise to sharp crests and knife-edge ridges instead of rounded domes, at
  every world size and scale; lone spikes still get worn down (new worlds only).
- **No more sandstone stripes**: sedimentary rock is now layered stone with the odd white calcite bed instead of
  yellow sandstone bands across every hillside and cliff (deserts and badlands keep their terracotta; new worlds only).
- **Smoother map on Large and Huge worlds**: hovering over the map no longer lags.
- **No more river walls in lakes**: where a river ran on into a lake, its banks stood as a winding wall out into the
  water, tall since lakes got deeper; now they go under with the lake (new worlds only).
- **Rift lakes like Baikal**: a couple of continents per world now have a stalled rift, a long trough sinking between
  rising mountain ridges, holding a long, very deep lake (up to ~700 m, 130+ blocks; new worlds only).
- **Glacial lakes**: big Ice Age glaciers now scour hollows into their valley floors, below the land at their
  front, so long, deep lakes like Como or Geneva lie in the valleys they left (new worlds only).
- **No more round bowls in young volcanoes**: erupting volcanoes no longer have round, bowl-headed valleys cut into
  their flanks; fresh lava barely erodes, and volcanoes only get valleys as they die (new worlds only).
- **Deeper lakes**: lake depth now counts 4 m per block instead of 15, so lakes are 3.75 times as deep as before;
  the deepest on seed 777 goes down 158 blocks (new worlds only).
- **No more giant towers round volcanoes on high ground**: a volcano on a plateau's edge or a coast no longer spreads a flat
  table out over the lowland or the sea below, which broke into rows of towers hundreds of blocks tall (new worlds only).
- **No more round bowls along volcano chains**: an old volcano buried by its younger neighbour no longer has its crater
  scooped into that neighbour's slope (new worlds only).
- **Valleys on Large and Huge worlds**: mountains on Large and Huge worlds are now carved by water into branching
  valleys and spurs like on Small and Medium ones, instead of the old noise (new worlds only; loading takes ~8 s longer).
- **More realistic mountain rain**: rain on mountains now follows Smith & Barstad's linear theory, so it falls on the
  windward slopes and spills a little over the crest. The wettest spots no longer get 30,000 mm a year (Earth's record
  is ~12,000), and climates match the real map a bit better on the Earth planet (new worlds only).
- **No more river rims**: since the concave mountains, almost every river had a one-block step along its edge; river
  banks now meet the water level again (new worlds only).
- **More canyons on plateaus**: rivers crossing high plateaus of layered rock cut canyons in wetter climates too, not
  only in deserts (new worlds only).
- **Fewer, bigger plateau cliffs**: plateau edges no longer step down in a cliff every few dozen blocks; only the hard
  rock layers stand as cliffs, the soft layers between weather to slopes with faint ledges, and a plateau's top layer
  always ends in a cliff (new worlds only).
- **Buttes and mesas**: in front of the cliffs of high, dry plateaus stand flat-topped outliers with sheer rock walls,
  capped by the same rock layer as the plateau, the way Monument Valley's buttes were left behind (new worlds only).
- **No mud rims along jungle rivers**: river banks in rainforests and swamps are mud only at the water's edge; the bank
  a block above the water is grass, instead of a dark strip of mud along every river (new worlds only).
- **Temperature and Rainfall settings** on the planet screen: make the whole planet up to 10 °C colder or warmer (more
  taiga, tundra and glaciers, or more jungle and desert) and give it half to twice the rain (bigger or smaller deserts).
- **Bare ridges over the glaciers**: high ranges are no longer buried under one smooth dome of ice; glaciers fill the
  valleys and hollows and the rocky ridges and peaks stand above them (new worlds only).
- **Jagged crests**: high ridgelines break into many small summits and notches instead of one smooth crest rising
  to a single peak (new worlds only).
- **Rugged old ranges and volcanoes**: mountains of hard rock (old collision belts, volcanic arcs) keep steep ridges and
  ravines even where they are low and worn down, like the Appalachians, instead of smooth green slopes; sandstone
  basins and old granite plains stay gentle (new worlds only).
- **Sharper mountains at World scale 2 and up**: valleys now cut as deep for their width as at scale 1, so big
  mountains get side ridges, separate peaks and real valleys instead of one smooth cone (new worlds only).
- **In-between biomes**: where two climates meet, their vegetation now mixes in a belt instead of changing at a line:
  forest-steppe between forest and grassland, forest-tundra, semi-desert scrub round deserts, wooded savanna, and mixed
  conifer and broadleaf forest. With Biomes O' Plenty they use its in-between biomes (forested field, fir clearing, lush
  desert, rocky shrubland, lush savanna, maple woods...), in vanilla the two neighbours' biomes in patches.
- **More trees with William Wythers' Overhauled Overworld**: many of its trees only grow over a marker block its own
  ground layers put under the soil; we leave those layers out, so savannas were bare grass and some woods were missing.
  The soil now has the markers itself: rooted dirt under savanna and jungle, coarse dirt under groves and snowy taiga,
  granite under birch forests, smooth basalt under mangrove mud. In existing worlds too: newly generated chunks get
  the trees (old-growth birch ~5x the trees, groves ~1.7x, jungle and savanna ~1.3x).
- **Mediterranean climate**: mild wet winters and dry summers (like California or Spain) get their own biomes:
  BOP's Mediterranean forest and shrubland, vanilla's savanna and forest (new worlds only).
- **Concave mountains**: ranges rise from wide, low foothills into steeper rocky upper slopes and sharper summits,
  instead of swelling like domes; peaks keep their height and the ridges and valleys on the slopes stay (new worlds only).

## 0.1.4 (2026-11-18)

- **Tooltips** on every world-creation option: hover over a slider or button to see what it does.
- **Mesas and plateaus by differential erosion**: a few broad plateaus of layered rock rise ~2-3 km, hard beds over soft
  shale. Rivers cut through and the shale wears back fast, so they stand as stepped mesas ~100 blocks over the plain with
  flat tops, forest on wet ones and juniper woodland (wooded badlands) on dry ones (new worlds only).
- **Height map**: a height layer on the planet map (M, then G): sea depth in blues, land from green lowlands to brown
  highlands to snow, lakes blue; the map also shows the height under the cursor on every layer.
- **Plates turn as well as slide**, small ones faster, as on a sphere: a boundary can collide at one end and slide past
  or pull apart at the other, island arcs curve, and pieces that rift away swing open like scissors (new worlds only;
  planet generation takes a little longer).
- **Caldera rims**: no more thin walls of spires round a caldera; the rim is a crest over the caldera's cliff with the
  volcano's flank falling away outside (new worlds only).
- **Natural maar and crater shapes**: maars and volcanoes' summit craters are drawn out and scalloped, with frayed
  edges, instead of perfect circles (new worlds only).
- **Taller ridge mountains**: where continents are still colliding, the range keeps rising while rivers cut it, and the
  thickened crust spreads a few cells inland, so young ranges stand 3-7.7 km high with snow and glaciers instead of
  wearing down to ~1.2 km hills; old ranges still wear down. Valley relief is capped so tall ranges read as massifs
  with ridges, not spires (new worlds only).
- **Deeper valleys**: on Small and Medium planets valleys cut 1.5x as deep into mountain belts and the ridges stand
  1.5x as high over them, so ranges read as peaks and branching valleys instead of rounded swells (new worlds only).
- **Back-arc seas** (like the Sea of Japan): where the crust behind an ocean trench is stretched hard, the volcanic arc
  tears off its continent and drifts out toward the trench, and new sea floor opens behind it, leaving an island chain
  with a young sea between it and the mainland (new worlds only).
- **Land no longer shrinks as the planet ages**: colliding continents used to eat each other for hundreds of steps
  (30% land to 17% over 1200 steps). Volcanic arcs behind ocean trenches now build new crust that rises as island
  chains (Japan, the Aleutians) and welds onto continents in collisions, and colliding continents brake much harder:
  ~31% land at the default 300 steps, ~27% at 1200 (new worlds only).
- **Steps slider up to 1200** (was 600), for older, more worn planets.
- **Tilted fault blocks** (like the Sierra Nevada): where the crust behind a trench starts to stretch, a block tilts up
  with a long back slope toward the trench and a steep scarp over the basins (new worlds only).
- **Dome mountains**: a few oval domes deep inside continents, far from any plate edge (like the Black Hills or
  the Adirondacks): a forested granite core drained by radial valleys, ringed by hogback ridges whose steep faces look
  in toward it (new worlds only).
- **Hotspot volcanoes spaced out**: a plate drifting slowly over a hotspot builds one bigger shield volcano instead
  of a heap of cones 30-60 blocks apart; the next one rises at least 128 blocks on (new worlds only).
- **No crater shafts on slopes**: a volcano on a steep hillside keeps a crater open downhill instead of a round
  pit hundreds of blocks deep into the hill (new worlds only).
- **Rivers rise as creeks**: a river starts as a narrow creek that widens downstream, with uneven banks, instead
  of a full-width round end in a smooth bowl (new worlds only).
- **Rivers reach their lakes**: a river flowing into a lake no longer stops 10-15 blocks short of the water on a
  dry flat (new worlds only).
- **Ragged rift coasts**: where a supercontinent breaks apart, the new coasts get capes, bays and islands like
  its outer coasts, instead of smooth curves (new worlds only).
- **Badlands blend into desert**: no more square patches of desert sand inside the badlands, and their edges no
  longer step along the planet's cells (new worlds only).
- **No pine forests on badlands plains** with William Wythers' Overhauled Overworld: its mesa-top pines grew on any
  badlands between y 100 and 150, which on our terrain is most of them. Nor its sweet berry thickets on the red sand.
- **No mud on windswept hills** with WWOO: its ground repainting (volcanic mud and basalt on windswept hills, crusts,
  snow and scree spreads, river carvers, salt lakes, tepuis) is left out; it was made for its own terrain. Its trees,
  plants and decorations stay.

## 0.1.3 (2026-11-12)

New worlds only; existing worlds keep their terrain.

- **Vanilla Backport support** (NeoForge 1.21.1), and the same biomes from the game itself on Fabric 26.2:
  - pale gardens in about a fifth of dark forests;
  - dappled forest in about a fifth of temperate woods (Vanilla Backport only; 26.2 has none);
  - sulfur caves deep under volcanic arcs and volcanoes, their floors and ceilings crusted with sulfur and
    cinnabar, so sulfur pools and spikes grow;
  - Vanilla Backport's leaf litter, bushes, wildflowers, fallen trees and mobs appear in our biomes too.
- **Valleys in the mountains** (Small and Medium planets): high land is now shaped by water, with ridges, spurs and
  side valleys branching like a tree down to the lowlands, instead of smooth swells with noise on top. World
  creation takes a few seconds longer (Medium: about 8 s for the terrain). Large and Huge keep their mountains.
- **Faster world creation**: the terrain's setup now runs compiled (Medium 4.4 s to 1.6 s).
- **Caves stay deep under rivers, lakes, lava and ice**, and beside them: no more rivers floating over a cavern.
- **Cave entrances only on steep ground** (hillsides, cliffs, mountains); on flat land caves keep a roof of the
  land's own ground, not bare stone.
- **3D map** on the planet screen: drag to turn, right-drag to move, scroll to zoom; heights in the game's own proportions.
- **William Wythers' Overhauled Overworld** works alongside: its ground disks and extra ores are left out (they
  halved generation speed and repainted the slopes, scree and snow our terrain already lays).

## 0.1.2 (2026-11-07)

Worlds made with 0.1.1 keep their look: every terrain change below only applies to worlds created with this version,
so old worlds get no chunk borders. NeoForge 1.21.1 and Fabric 26.2 builds have the same changes.

### Volcanoes
- **Supervolcanoes**: continental hotspots and volcanic arcs on thick crust collapse into huge calderas instead of
  building a cone. Rings of lakes round a resurgent island (like Toba) or dry basins.
- **Ignimbrite plains** round supervolcanoes: the eruption's ash flows filled the valleys to a near-level plain that
  rivers have since cut canyons into. Soil over pale tuff.
- **Fairy chimneys**: tuff columns with dark andesite caps on valley sides cut into those ignimbrite plains.
- **Lava domes**: lumpy, flat-topped mounds in the craters of many arc volcanoes; on erupting ones they plug the vent.
- **Blown volcanoes**: half the scarred arc volcanoes blew out sideways like Mount St Helens, leaving a horseshoe
  crater and a hummocky debris avalanche beyond its mouth.
- **Ash fall**: erupting arc volcanoes leave bare tuff downwind (east under the westerlies, west under the trades).
- **Maars**: explosion craters with tuff rings round young volcanoes in wet country, often holding a lake.
- Magma patches now burn only round the crater; the flanks keep a few vents.
- **Natural volcano shapes**: small bulges on the flanks, cones drawn out along their line of vents, gullies
  (barrancos) down the upper slopes, and a ragged summit edge instead of a clean circle.
- **Tuyas**: volcanoes that erupted under the Ice Age ice sheets are flat-topped table mountains with cliff sides, a
  scree apron and a small cone where they broke through the ice.

### Water, karst and desert
- **Oases** in warm deserts, where a dry valley gathers enough groundwater from its catchment: brim-full pools of
  different sizes and shapes (round pools, long lakes between dunes, broad lakes) in a green oasis biome whose belt
  grows with the water. Vanilla uses sparse jungle there, Biomes O' Plenty its palm-lined tropics.
- **Cenotes of four kinds**: narrow deep wells, sheer-walled cylinders, shallow basins with sloping banks, and
  half-fallen caves with a rubble ramp down to the water. Some keep an islet of fallen roof, shafts are deeper on high
  ground, outlines are irregular, and **vines hang down their walls**. Each cenote has one water level.
- **Travertine terraces**: white calcite pools where hot springs rise on rift faults.
- Desert **dune seas removed** (their block steps striped the sand).

### Ores
- **Ore deposits where the geology put them**: porphyry copper and gold under old volcanoes (with rusty gossan over
  shallow ones), gold and redstone veins round active volcanoes, diamond-bearing kimberlite pipes on old continental
  cores, folded iron, coal and lapis beds, and placer gold in river beds below a deposit. Vanilla's scattered ores
  are thinned to about a third elsewhere.
- A planet map layer shows the deposits, and `/tectonic` names the nearest of each kind.

### Glaciers
- Moraines on glacier edges lie in ragged clumps of mixed rock (cobbled deepslate, stone, andesite, tuff) instead of
  an even dark ring round every snout.

### Planet map
- Drag to pan (wraps east-west), scroll to zoom about the cursor, `C` to come back to yourself.
- Shift-click sets a mark; the hover line shows the distance from it in blocks, the short way round the planet.

### Fixes
- A small plate no longer ploughs a channel of new sea floor through a continent when they collide: the plate that
  holds the land keeps it (simulation only, existing worlds unchanged).
- Crater rims follow the land round them: no more deep shafts with crumbling pillars under glacial horns.
- Erupting hotspot volcanoes no longer dig their flanks below the planet's surface (a 45-block wall round a caldera lake).
- Rivers are no longer drawn across lakes (they stood as straight ridges in deep caldera lakes).
- Lava flows no longer fill river channels, and lake shores no longer cut river banks below the water: two spots
  where water spilled onto dry land.

### Performance
- Chunk generation hands its terrain work to its own thread pool, as vanilla does, instead of holding up every
  chunk's steps: 16-36% faster on the dev server.
