package com.realtectonics.sim;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Everything the game needs from the simulation, per cell, in real units. Saved with the world so it runs once. */
public final class PlanetData {
    public static final int EROSION = 50;
    static final int EARTH_EROSION = 3; // passes on Earth's real relief: enough for rivers to find their beds and lakes to fill, not to wear the ranges down
    public static final double PLATES_SHARE = 0.6; // of the progress bar: plates take ~60% of the time, rivers the rest
    static final int ERODE_EVERY = 10;      // tectonic steps between erosion passes while the plates move
    static final float TECTONIC_EROSION = 1; // times Hydrology.ERODIBILITY; stronger flattens the continents and drains their lakes
    private static final int FORMAT = 171; // 2 volcanoes, 3 rock provinces, 4 volcano bases, 5 glaciers, 6 shelves, 7 deltas, 8 currents, 9 compact shields, 10 curved rivers, 11 landforms, 12 rich biomes, 13 forest variety, 14 gullies, 15 massifs, 16 wild rivers, 17 foothills and folds, 18 climate snow line, 19 talus, 20 perched banks, 21 calderas and cinder cones, 22 simulated calderas, 23 flowing glaciers (no new data), 24 seasons (amplitude, summerRain), 25 gentle lake shores, 26 craters only on their own volcano, 27 smooth glacier ice, 28 blended troughs and lake sills, 29 block-scale rockfall, 30 lakes leave high land standing, stable rockfall, no peaks over calderas or lakes, 31 lake shores ramp up to high land, 32 strike-slip faults (faultSide, faultSlip), 33 gullies cut by water at block scale, 34 folded strata, 35 ridges and trenches (abyss squeezed), 36 varied volcanoes, 37 varied beaches and no gully pits, 38 lake-effect rain, green riverbanks, ice-free active craters, 39 supercontinent cycle (sim only), 40 flowing ice, 41 runoff spreads over even slopes, 42 smooth collapse scars and crater floors, lakes one biome, 43 faster distances, 44 badlands only on high sedimentary rock, 45 snow, lake ice and snowy taiga only where frozen two-thirds of the year, 46 base level: relief never digs below rivers, 47 no gravel on top, 48 open river mouths, 49 no deltas, 50 river channels open into the sea, 51 oxbows only on floodplains, 52 braided rivers keep a channel down the middle, 53 biome ground where gravel was, 54 still one-block river steps, 55 glacier ice follows the slope, 56 over the blurred rock, 57 snow and firn on glaciers above the snow line, 58 magma patches on active volcanoes, 59 noise caves, 60 cave biomes, 61 base level fades from rivers, 62 plate sizes as Earth's (sim only), 63 cones fade across caldera walls, 64 plates, their motion and the drift recording saved (no terrain change), 65-71 reverted (refused), 72 no cave pillars under the open sky, 73 lake outlets open into their rivers, 74 gorges on wet limestone and marble uplands, 75 fault blocks behind trenches that roll back (backArc, backArcDist), 76 horsts and grabens: taller blocks, stepped scarps, flat basin floors, lifted rock layers, 77 tablelands: benches and cliffs, mesas and buttes on uplifted sedimentary rock, 78 fjords: glacial valleys flooded up to 1000 m (sim), troughs up their narrow heads, 79 atolls only on sunken land, calderas no deeper than CALDERA_DEPTH below their rim (sim), 80 calm rock (craton, basin) only as hilly as its valleys are deep, 81 supervolcano calderas (sim) and lava domes, 82 no river drawn across a lake, 83 craters cut from the land round them, 84 erupting summits bury relief only down to the planet's surface, 85 blown volcanoes: horseshoe craters and debris avalanches (sim), hummocks, 86 ash downwind of erupting arc volcanoes, 87 magma round craters, few vents on the flanks, 88 maars round young volcanoes in wet country, 89 ignimbrite plains round supervolcanoes (sim), tuff under the soil, 90 fairy chimneys, gullies and scree on ash and tuff, 91 travertine terraces on graben faults, 92 ore deposits by geology, vanilla ores thinned, 93 ragged moraines of mixed rock on glacier edges, lava tongues and lake shores keep out of rivers, 94 no dune seas, 95 oases where wadis gather groundwater in warm desert, 96 cenotes of four kinds, 97 natural volcano shapes (sim) and tuyas, 98 caves deep under water and opening only on steep ground, 99 newer Minecraft biomes where the game has them: pale gardens, dappled forest, sulfur caves in volcanic arcs (Vanilla Backport, or 26.x's own), 100 valleys cut by water, branching like a tree, 101 badlands blend into desert across their rock's edge, 102 rift coasts as ragged as the others (sim only), 103 rivers run on into their lake's water, 104 rivers rise as narrow, ragged creeks, 105 craters on steep slopes follow the land, open downhill, 106 hotspot volcanoes at least 4 cells apart on their plate (sim only), 107 dome mountains: ovals bowed up in calm continent before the erosion (sim), granite cores, hogback rings, 108 tilted fault blocks (the Sierra Nevada) where crust behind a trench starts to stretch, 109 arcs make crust that rises as island chains, colliding continents brake 15x harder (sim only), 110 back-arc seas: where the crust behind a trench is stretched hard the arc strip tears off as its own plate and rolls back, new sea floor opening behind it (sim only), 111 valleys cut 1.5x as deep into high land, 112 thick crust flows inland, collision belts still rising while the rivers cut them, valley relief at most 60 blocks, 113 maars drawn out and scalloped, their edges frayed, 114 summit craters the same, 115 no valley ridges on caldera rims, 116 plates turn as well as slide (sim only), 117 differential erosion: uplifted sedimentary plateaus of hard and soft beds (sim), flat plateau tops, wooded dry tops, 118 concave mountains, valley floor to summit, 119 crags (tried and removed: the 10-block ledges read as man-made steps; 119 now adds nothing), 120 ecotones (forest-steppe, forest-tundra, semi-desert, wooded savanna, mixed forest) and the Mediterranean climate, 121 valley relief capped per block of cell width (World scale 2+: deeper side valleys and ridges), 122 hard rock keeps steep ridges however low, 123 jagged crests of many summits, 124 glaciers in the valleys, ridges bare above them, 125 tropical river banks mud only at the water's level, 126 buttes and mesas in front of tableland cliffs, 127 tableland cliffs only on hard beds, talus slopes between, 128 canyons into tablelands in wetter country too, 129 river banks level with the water again, 130 orographic rain from Smith & Barstad's linear theory (sim only), 131 valleys on Large and Huge planets (multi-scale: coarse over the planet, fine in regions), 132 no crater on a volcano its neighbour buried, 133 a volcano on a plateau's edge no higher over the lowland than its own rise, 134 trunk glaciers scour hollows below the land past their front: glacial lakes (sim), lake depth a block per 4 m, young volcanoes barely eroded (sim), 135 stalled rifts holding deep lakes (sim only), 136 river banks inside a lake's shallows drown with it, 137 sharp mountain crests (Valleys' creep rounds only lone spikes), basin rock without sandstone bands, 138 broad massifs: cells shed past 45°, valleys 0.7x deep, 139 structures fitted to the ground: ancient cities cleared, trial chambers and strongholds wrapped in rock and under the sea floor, monuments on it, 140 a river's banks held at the water it really has, at sea level where it falls to the sea and below its waterfalls, a waterfall's rim and cut only near its river, 141 waterfalls where hard rock gives way to soft (the lip at the change), plunge pools at their foot, 142 a river falling to the sea across the coastal strip keeps its banks up only near where it falls, 143 big drops fall in tiers, pools between them, 144 caves behind waterfall curtains (carved by the generator), 145 a waterfall's bank rim gives way to its plunge pool, 146 a river's banks held at its real water after the troughs and falls, no levee walls, 147 a lake's shore ring leaves the banks of its outlet river below it, 148 barrier islands rise from the sea floor as sandbars, 149 the deep dark in patches as rare as vanilla's, 150 thin ridges between two rivers worn down to rounded spurs, 151 sim only: the land beside a rising range sags into a trough (Hydrology.foreland), no discs of flat land round volcanoes in the sea, 152 no tilted fault blocks where the trench distance runs out, 153 gentler mountainsides under sharp ridges, 154 climates fade into each other, 155 in larger stands and ordered steps, 156 tall jungle in the wet tropics, open jungle only where the rain thins or the dry season is long, 157 rivers run on through narrow lake arms to the lake, 158 dry uplands grow their own climate's vegetation; older files load without them, 159 wide mountain ranges, 160 winds that mix sideways, 161 fluid winds that carry the rain, 162 monsoons before mountain walls, 163 a lake keeps a rim beside its outlet river's gorge, 164 no valley ridges on the rims of small calderas either, 165 a rock sill under a lake's edge where its river falls away below it, 166 ranges inside continents on the supercontinent's old seams, 167 shores by their rock and sand: rocky points and coves, dunes, grass to the water, 168 canyons twice as deep, the land round them raised, 169 Create's rocks in the strata, 170 geyser basins in supervolcanoes' calderas, 171 sea stacks worn to a taper

    public final int w, h;
    public final float[] metres;        // ground, relative to sea level
    public final float[] lakeMetres;    // lake surface, NaN where there is no lake
    public final float[] flow;          // river discharge, see Hydrology.flow
    public final int[] receiver;        // next cell downstream, -1 at the sea
    public final float[] temperature;   // °C at the cell's own elevation
    public final float[] precipitation; // mm per year
    public final List<Volcano> volcanoes = new ArrayList<>();
    public final List<Dome> domes = new ArrayList<>(); // format 107: dome mountains; none before
    public final byte[] rock;           // Rock ordinal: the geological province
    public final byte[] ice;            // Hydrology.GLACIATED or FJORD, else 0
    public final float[] amplitude;     // °C half the summer-winter range (format 24; 0 before)
    public final float[] summerRain;    // share of the rain falling in the warm half of the year (format 24; 0.5 before)
    public final float[] faultSide;     // cells to the trace of a strike-slip fault, signed by side, up to Planet.FAULT_REACH (format 32)
    public final float[] faultSlip;     // that fault's slip rate in cells per step, spread over its zone; 0 away from faults (format 32)
    public final byte[] plate;          // plate under each cell at the end of the run, unsigned (format 64)
    public float[] plateVx = new float[0], plateVy = new float[0]; // each plate's motion, cells per step (format 64; 0 on Earth)
    public final List<Drift> drift = new ArrayList<>(); // the plates over the run, Drift.FRAMES of them (format 64; none on Earth)
    public final float[] backArc;       // 0-1, how far back-arc extension stretched the crust, Planet.backArc (format 75; 0 before)
    public final float[] backArcDist;   // cells to the nearest active trench behind which it was stretched (format 75)
    public int format = FORMAT;         // of the file this planet came from: older planets keep their old block heights

    private PlanetData(int w, int h) {
        this.w = w;
        this.h = h;
        metres = new float[w * h];
        lakeMetres = new float[w * h];
        flow = new float[w * h];
        receiver = new int[w * h];
        temperature = new float[w * h];
        precipitation = new float[w * h];
        rock = new byte[w * h]; // all MIXED until set
        ice = new byte[w * h];
        amplitude = new float[w * h];
        summerRain = new float[w * h];
        java.util.Arrays.fill(summerRain, 0.5f);
        faultSide = new float[w * h];
        faultSlip = new float[w * h];
        plate = new byte[w * h];
        backArc = new float[w * h];
        backArcDist = new float[w * h];
    }

    public static PlanetData from(Planet planet, Climate climate, Hydrology hy) {
        PlanetData d = new PlanetData(hy.w, hy.h);
        d.volcanoes.addAll(hy.volcanoes);
        d.domes.addAll(hy.domes);
        for (int g = 0; g < d.metres.length; g++) {
            d.metres[g] = Planet.metres(hy.elevation[g]);
            d.lakeMetres[g] = hy.isLake(g) ? Planet.metres(hy.lakeLevel(g)) : Float.NaN;
        }
        System.arraycopy(hy.flow, 0, d.flow, 0, d.flow.length);
        System.arraycopy(hy.receiver, 0, d.receiver, 0, d.receiver.length);
        System.arraycopy(hy.ice, 0, d.ice, 0, d.ice.length);
        // Climate saw the land before the last erosion, glaciers and volcanoes reshaped it: move each cell's temperature
        // to its final height, or a worn-down range keeps its peaks' cold and snowy taiga lands next to desert.
        for (int g = 0; g < d.temperature.length; g++)
            d.temperature[g] = climate.temperature[g] + Climate.LAPSE_RATE
                    * (Math.max(Planet.metres(planet.height[g] - Planet.SEA_LEVEL), 0) - Math.max(d.metres[g], 0));
        climate.lakeEffect(planet, hy::isLake);
        System.arraycopy(climate.precipitation, 0, d.precipitation, 0, d.precipitation.length);
        System.arraycopy(climate.amplitude, 0, d.amplitude, 0, d.amplitude.length);
        System.arraycopy(climate.summerRain, 0, d.summerRain, 0, d.summerRain.length);
        System.arraycopy(Geology.provinces(planet, d.metres, d.flow, d.lakeMetres, d.domes, hy.plateau), 0, d.rock, 0, d.rock.length);
        float[][] faults = planet.faultZones();
        System.arraycopy(faults[0], 0, d.faultSide, 0, d.faultSide.length);
        System.arraycopy(faults[1], 0, d.faultSlip, 0, d.faultSlip.length);
        for (int g = 0; g < d.plate.length; g++) d.plate[g] = (byte) planet.owner[g];
        float[][] stretched = planet.backArc();
        System.arraycopy(stretched[0], 0, d.backArc, 0, d.backArc.length);
        System.arraycopy(stretched[1], 0, d.backArcDist, 0, d.backArcDist.length);
        d.plateVx = new float[planet.plates.length];
        d.plateVy = new float[planet.plates.length];
        for (int p = 0; p < planet.plates.length; p++) {
            d.plateVx[p] = planet.plates[p].vx;
            d.plateVy[p] = planet.plates[p].vy;
        }
        return d;
    }

    /** Runs the whole simulation. Reports progress 0..1; interrupting the thread cancels it between steps. */
    public static PlanetData generate(long seed, PlanetSettings settings, DoubleConsumer progress) {
        return generate(seed, settings, progress, p -> {});
    }

    /** As above, handing the planet to step after each tectonic step (on this thread), to watch the plates drift. */
    public static PlanetData generate(long seed, PlanetSettings settings, DoubleConsumer progress, Consumer<Planet> step) {
        Planet planet = settings.earth() ? Planet.earth(settings.width(), settings.height(), seed)
                : new Planet(settings.width(), settings.height(), settings.plateCount(), settings.oceanFraction(), settings.volcanoes(), settings.scaleWidth(), seed);
        List<Drift> drift = new ArrayList<>();
        if (!planet.earth) {
            int steps = settings.steps();
            int[] done = {0};
            drift.add(Drift.of(planet));
            tectonics(planet, steps, f -> {
                progress.accept(PLATES_SHARE * f);
                if (++done[0] * (Drift.FRAMES - 1) / steps >= drift.size()) drift.add(Drift.of(planet)); // evenly, the last at the end
                step.accept(planet);
            });
        }
        Climate climate = new Climate(planet);
        climate.shift(settings.warmer(), settings.rain()); // the player's Temperature and Rainfall
        Hydrology hy = new Hydrology(planet, climate.precipitation, climate.anomaly, climate.amplitude, planet.earth ? EARTH_EROSION : EROSION, seed,
                done -> progress.accept(PLATES_SHARE + (1 - PLATES_SHARE) * done));
        progress.accept(1);
        PlanetData d = from(planet, climate, hy);
        d.drift.addAll(drift);
        return d;
    }

    /** Plates moving, with rivers wearing the land down as it rises. Reports progress 0..1; interrupting cancels. */
    public static void tectonics(Planet planet, int steps, DoubleConsumer progress) {
        planet.plan(steps);
        for (int i = 0; i < steps; i++) {
            if (Thread.currentThread().isInterrupted()) throw new CancellationException();
            planet.step();
            if ((i + 1) % ERODE_EVERY == 0) Hydrology.erodeCrust(planet, 1, Hydrology.ERODIBILITY * TECTONIC_EROSION);
            progress.accept((i + 1) / (double) steps);
        }
        planet.settleSeams();
    }

    private float[][] floats() {
        return new float[][]{metres, lakeMetres, flow, temperature, precipitation};
    }

    public void save(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(file))))) {
            out.writeInt(FORMAT);
            out.writeInt(w);
            out.writeInt(h);
            for (float[] a : floats()) for (float v : a) out.writeFloat(v);
            for (int v : receiver) out.writeInt(v);
            out.writeInt(volcanoes.size());
            for (Volcano v : volcanoes) {
                out.writeFloat(v.u());
                out.writeFloat(v.v());
                out.writeBoolean(v.hotspot());
                out.writeInt(v.age());
                out.writeFloat(v.size());
                out.writeFloat(v.baseMetres());
            }
            out.write(rock);
            out.write(ice);
            for (float v : amplitude) out.writeFloat(v);
            for (float v : summerRain) out.writeFloat(v);
            for (float v : faultSide) out.writeFloat(v);
            for (float v : faultSlip) out.writeFloat(v);
            out.write(plate);
            out.writeInt(plateVx.length);
            for (int p = 0; p < plateVx.length; p++) {
                out.writeFloat(plateVx[p]);
                out.writeFloat(plateVy[p]);
            }
            out.writeInt(drift.size());
            for (Drift f : drift) {
                out.writeInt(f.w());
                out.writeInt(f.h());
                out.write(f.ground());
                out.write(f.plate());
            }
            for (float v : backArc) out.writeFloat(v);
            for (float v : backArcDist) out.writeFloat(v);
            out.writeInt(domes.size());
            for (Dome m : domes) {
                out.writeFloat(m.u());
                out.writeFloat(m.v());
                out.writeFloat(m.a());
                out.writeFloat(m.b());
                out.writeFloat(m.angle());
                out.writeFloat(m.metres());
            }
        }
    }

    public static PlanetData load(Path file) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file))))) {
            int format = in.readInt();
            if (format < 1 || format > FORMAT) throw new IOException("Unsupported planet file format " + format + ": " + file);
            if (format >= 65 && format <= 71) // made by a build that was reverted: its terrain is gone, so its chunks would no longer match
                throw new IOException("Planet file format " + format + " came from a reverted test build; make a new world: " + file);
            PlanetData d = new PlanetData(in.readInt(), in.readInt());
            d.format = format;
            for (float[] a : d.floats()) for (int i = 0; i < a.length; i++) a[i] = in.readFloat();
            for (int i = 0; i < d.receiver.length; i++) d.receiver[i] = in.readInt();
            if (format >= 2)
                for (int n = in.readInt(); n > 0; n--) {
                    float u = in.readFloat(), v = in.readFloat();
                    boolean hotspot = in.readBoolean();
                    d.volcanoes.add(new Volcano(u, v, hotspot, in.readInt(), in.readFloat(), format >= 4 ? in.readFloat() : Float.NaN,
                            Volcano.spread(hotspot, format >= 9)));
                }
            if (format >= 3) in.readFully(d.rock);
            if (format >= 5) in.readFully(d.ice);
            if (format >= 24) {
                for (int i = 0; i < d.amplitude.length; i++) d.amplitude[i] = in.readFloat();
                for (int i = 0; i < d.summerRain.length; i++) d.summerRain[i] = in.readFloat();
            }
            if (format >= 32) {
                for (int i = 0; i < d.faultSide.length; i++) d.faultSide[i] = in.readFloat();
                for (int i = 0; i < d.faultSlip.length; i++) d.faultSlip[i] = in.readFloat();
            }
            if (format >= 64) {
                in.readFully(d.plate);
                d.plateVx = new float[in.readInt()];
                d.plateVy = new float[d.plateVx.length];
                for (int p = 0; p < d.plateVx.length; p++) {
                    d.plateVx[p] = in.readFloat();
                    d.plateVy[p] = in.readFloat();
                }
                for (int n = in.readInt(); n > 0; n--) {
                    int fw = in.readInt(), fh = in.readInt();
                    byte[] ground = new byte[fw * fh], plate = new byte[fw * fh];
                    in.readFully(ground);
                    in.readFully(plate);
                    d.drift.add(new Drift(fw, fh, ground, plate));
                }
            }
            if (format >= 75) {
                for (int i = 0; i < d.backArc.length; i++) d.backArc[i] = in.readFloat();
                for (int i = 0; i < d.backArcDist.length; i++) d.backArcDist[i] = in.readFloat();
            }
            if (format >= 107)
                for (int n = in.readInt(); n > 0; n--)
                    d.domes.add(new Dome(in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat()));
            return d;
        }
    }
}
