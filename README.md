# Realistic Tectonics

A Minecraft world generator that doesn't use noise to fake terrain: it simulates a whole planet first, then builds the
blocks from it. Available for **NeoForge 1.21.1** and **Fabric 26.2**.

Plates drift, collide and rift; mountains rise where they meet and wear down under rain and ice; rivers find their way to
the sea and carve their valleys; winds, ocean currents and monsoons decide where it rains, and the climate decides the
biomes. Every mountain range, desert, lake and river in the world is there for a reason. And the volcanoes are still
alive: stay near one and it may erupt.

![The Earth planet on the in-game map](docs/images/earth-map.png)
*The "Tectonic Earth" world type: Earth's real continents and plates, with the simulated rivers, climate and biomes.*

![A random planet](docs/images/random-planet.png)
*A random planet (seed 777): continents from a simulated supercontinent cycle, deserts in the subtropics, ice on the high ground.*

## What is simulated

- **Plate tectonics**: plates that slide and turn, collisions, subduction, rifts, strike-slip faults, mid-ocean ridges
  and trenches, island arcs and back-arc seas, hotspots and volcanic island chains, and the supercontinent cycle.
  Continents that start to tear apart and stall leave long rift valleys with deep lakes, like Baikal.
- **Mountains**: collision ranges keep rising while the rivers cut them, and water carves them into branching valleys,
  spurs and sharp crests with many summits. Hard rock keeps steep ridges, soft rock wears to gentle hills. Big ranges
  stand as broad massifs, made to look good at Minecraft's scale, not as thin spikes.
- **Plateaus and mesas**: uplifted layered rock erodes unevenly, hard beds over soft shale, into stepped plateaus,
  cliffs, canyons, mesas and buttes like Monument Valley; domes with hogback rings; tilted fault blocks like the Sierra Nevada.
- **Erosion and water**: stream-power erosion, river networks with deltas, braided channels and oxbows, deep lakes,
  glaciers that flow as ice, carve fjords and scour hollows that become long glacial lakes (Como, Geneva), oases and
  cenotes, and gullies, rockfall and scree at block scale.
- **Volcanoes**: cones, craters and lava lakes, calderas and crater lakes, supervolcanoes with ignimbrite plains and
  fairy chimneys, maars, cinder cones, blown-out volcanoes with debris avalanches, tuyas, ash fall and hot springs.
- **Climate**: temperature with height and latitude, ocean currents, orographic rain and rain shadows, monsoons, the
  subtropical desert belt, moisture recycling over land, lake-effect rain, mountain ranges that block and deflect the
  winds, and the warmth of high plateaus. It is checked against the real Köppen climate map on the Earth planet (76%
  agreement on the main climate groups).
- **Biomes** follow from that climate, with seasons: rainforest, savanna, desert, steppe, Mediterranean scrub, taiga,
  tundra and the rest, with in-between belts where climates meet (forest-steppe, forest-tundra, semi-desert, wooded
  savanna, mixed forest), green strips along desert rivers, salt flats, beaches, marshes and mountain zones. With Biomes
  O' Plenty installed it uses BOP's biomes too, several per climate.
- **Geology underground**: rock layers by province (granite cores, volcanic arcs, folded belts, layered basins), and ore
  deposits where the geology puts them: copper under old volcanoes, veins round active ones, diamond pipes, iron, coal
  and lapis beds, and gold in rivers.

| | |
|---|---|
| ![Alps](docs/images/alps-3d.jpg) | ![Volcanoes](docs/images/volcanoes-3d.jpg) |
| *A mountain range with snow, glaciers and scree, rendered from the game's own terrain code.* | *Volcanoes with craters, set on the coast where the plates put them.* |
| ![Desert river](docs/images/desert-river-3d.jpg) | |
| *A river through a desert, cutting into folded rock layers.* | |

## Volcanic eruptions

Active volcanoes erupt in real time while you are near them (about once every 20 minutes on average): the ground rumbles
and your view shakes, a blast tears across the crater, a dark ash column with lightning in it rises 100+ blocks, lava
bombs rain onto the flanks, and lava pours over the rim's low points as rivers down every side. When it ends the lava
cools into fresh black basalt flows. Everything is sized to the volcano's crater.

- `/tectonic erupt` sets off the nearest active volcano right away (needs cheats).
- Turn the automatic eruptions off with `/gamerule realtectonicsEruptions false` (NeoForge) or
  `/gamerule realtectonics:eruptions false` (Fabric).

## Installing

1. Install [NeoForge](https://neoforged.net/) for Minecraft 1.21.1 (Java 21), or [Fabric](https://fabricmc.net/) with
   [Fabric API](https://modrinth.com/mod/fabric-api) for Minecraft 26.2 (Java 25).
2. Put the mod's jar for your loader in your `mods` folder.
3. When you create a world, open **More World Options → World Type** and pick **Tectonic Planet** or **Tectonic Earth**.
   The *Customize* button opens the planet settings, with a flat or 3D preview of the planet.

The planet is simulated once when the world is created and saved as `planet.bin` in the world folder.

In game:
- **M** opens the whole planet on a map. **G** cycles its layers: biomes, rocks, plates, rain, temperature, ore
  deposits and height. Right-click a spot to teleport there (needs cheats); **R** replays the plates drifting.
- `/tectonic` tells you about the spot you stand on: its climate and rock, the nearest ore deposits, your plate and the
  nearest boundary, volcano and glacier.

### Running a server

Set `level-type=realtectonics\:planet` (or `realtectonics\:earth`) in `server.properties`. A server has no settings
screen, so put the planet settings in `config/realtectonics-planet.json` before the world is first created.

The easy way: in single-player, open the planet settings (*Customize*), pick everything with the preview, and press
**Server file**. It saves that file in your game's `config` folder (and copies it); put it in the server's `config`
folder and the seed it shows as `level-seed` in `server.properties`, and the server makes that same planet.

Or write it by hand, only the settings you want to change; the rest keep their defaults:

```json
{ "width": 2048, "zoom": 2, "plates": 16, "ocean_fraction": 0.7, "mountain_scale": 1.0, "steps": 300 }
```

The keys: `width` (512, 1024, 2048 or 4096 for Small to Huge), `zoom` (World scale 1, 2 or 4), `plates`, `ocean_fraction`,
`mountain_scale`, `steps`, `volcanoes`, `river_width`, `cliff_height`, `medium_continents`, `warmer` (°C), `rain` (1 is
normal), and for Tectonic Earth `start`. A misspelt key stops the server with a list of the right ones. The world keeps
its settings in `world/realtectonics/settings.json`, so editing the config later never changes an existing world. You can
also make the world in single-player with the settings screen and upload its folder.

On a server, players can't open the planet map (it works in single-player only). To keep `/tectonic`'s survey and ore
finder to admins too, so players explore and prospect for themselves, use `/gamerule realtectonicsSurveyForAll false`
(NeoForge) or `/gamerule realtectonics:survey_for_all false` (Fabric); operators can still use it.

### Geologist's Hammer

Point it at ground, water or a mountain up to 128 blocks away and use it: it tells you what the landform is, how it formed,
its rock, and whether ore is likely below. Recipe: iron ingot and copper ingot side by side, two sticks under the copper.
It gives no coordinates, so it works even where `/tectonic` is kept to operators.

### Settings

| Setting | What it does | Suggested |
|---|---|---|
| Size | Small, Medium, Large or Huge planet | Medium to start; Huge for the most realistic world |
| World scale | Blocks per cell: x1, x2, x4 | x2 on Huge (heights about 10x real); x4 for the most realistic proportions |
| Mountains | How tall the land stands (1.0: a block is 15 m high) | 1.0; 0.5 for gentler, wider-looking mountains |
| Plates | Number of tectonic plates | 14-16 |
| Ocean | Share of the surface under water | 0.70 (Earth is 71%) |
| Steps | How long the plates move: young planets have many small continents, old ones a few big worn ones | 300-400 |
| Volcanoes | How many: 0 none, 1 about as many as Earth | 1.0 |
| Rivers | River width | 2-2.5 |
| Cliff height | Height of plateau and mesa steps | 24 |
| Continents | On Large and Huge: Medium-sized continents (more of them) or the same few grown bigger | your taste |
| Temperature / Rainfall | Make the planet up to 10 °C colder or warmer, with half to twice the rain | 0 °C, 100% |
| Start in | Tectonic Earth only: where you spawn (Europe puts you at Greenwich) | your taste |

**Memory:** Large planets need about 6 GB given to Minecraft, Huge 8 GB or more. The launcher's default 2 GB is not
enough for them.

**Smooth play:** add `-XX:+UseZGC -XX:ConcGCThreads=3` to Minecraft's Java arguments (in your launcher's installation settings). Chunks
generate all the time while you play (more so with Distant Horizons), and Java's default garbage collector then pauses
the game for up to ~35 ms at a time: microstutters. ZGC keeps its pauses under a millisecond.

### Works well with

- **[Distant Horizons](https://modrinth.com/mod/distanthorizons)**: see whole mountain ranges on the horizon.
- **[Biomes O' Plenty](https://modrinth.com/mod/biomes-o-plenty)**: picked up automatically for new worlds.
- **[C2ME](https://modrinth.com/mod/c2me-neoforge)**: about twice the chunk generation speed on a server.
- **[Vanilla Backport](https://modrinth.com/mod/vanillabackport)** (NeoForge 1.21.1): pale gardens, dappled forest and sulfur caves in new worlds.
- **[Immersive Portals](https://modrinth.com/mod/immersiveportals)**: the world wraps east-west seamlessly; walk off one edge, come in at the other.
- **[William Wythers' Overhauled Overworld](https://modrinth.com/datapack/wwoo)**: its trees and plants grow in our terrain.

## Building

The NeoForge version lives on the `main` branch, the Fabric version on the `fabric` branch.

```
./gradlew build          # the jar ends up in build/libs
./gradlew runClient      # a dev client (on main: with Distant Horizons and Biomes O' Plenty)
./gradlew test
```

The simulation in `src/main/java/com/realtectonics/sim` has no Minecraft classes, so it runs on its own in tests and
jshell, and is the same on both branches. `tools/` holds the scripts used to render and check the terrain and to compare
the climate with the real world (see `tools/README.md`), and `docs/FORMATS.md` lists every change to how terrain looks;
old worlds keep the look they were made with. `CHANGELOG.md` lists what each release added.

## License

All rights reserved.
