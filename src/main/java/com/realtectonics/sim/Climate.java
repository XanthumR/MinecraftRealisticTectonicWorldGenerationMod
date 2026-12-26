package com.realtectonics.sim;

/**
 * Annual-mean climate from latitude and terrain. Temperature falls with latitude and altitude.
 * Ocean gyres warm or chill the sea along each coast and the prevailing winds carry that inland. The rain is the
 * fluid winds' (Winds); the big lakes add theirs once they are known.
 */
public final class Climate {
    static final float LAPSE_RATE = 6.5f / 1000; // °C per metre
    static final float EVAPORATION = 0.1f;       // per cell: how fast air over the sea saturates
    static final float RAINOUT = 0.015f;         // per cell: background rain from moist air, reaches ~1000 km inland
    static final float OROGRAPHIC = 0.00012f;    // per metre climbed: rain forced out of rising air
    static final float TERRAIN_SMOOTHING = 0.3f; // air rises over a slope spread across ~3 cells, not at a coastal cliff
    static final float TRADES = 7, WESTERLIES = 10; // m/s, the prevailing winds' speed
    static final float EDDY = 2e5f;             // m2/s, format 160: how fast passing weather stirs air sideways across the wind (measured near the ground ~1e5-1e6; Köppen 76.0% at 0, 76.1% here, 74.9% at 1e6)
    static final float CIRCUMFERENCE = 4e7f;    // m round the planet at the equator
    static final float REFERENCE_WIDTH = 1024;   // cells round the planet the per-cell rates here were set for (Medium)
    static final float MM_PER_UNIT = 130000;     // calibration: wet equatorial coasts get ~2000 mm
    static final float BOUNDARY_CURRENT = 4;     // cells: warm western boundary currents hug their coast (Gulf Stream)
    static final float EASTERN_CURRENT = 8;      // cells: eastern ones spread wider (California, Humboldt, North Atlantic Drift)
    static final float CURRENT_ANOMALY = 5;      // °C most currents warm or chill the sea
    static final float DRIFT_ANOMALY = 8;        // °C the subpolar drift warms high-latitude west coasts: Bergen is ~8° above its latitude
    static final float CONTINENTAL = 8;          // °C colder deep inside high-latitude continents (Siberia, Canada)
    static final float SEA_COUPLING = 0.3f;      // per cell: air over the sea takes on the sea's warmth
    static final float LAND_COUPLING = 0.05f;    // per cell: inland, air forgets the ocean over ~20 cells
    static final float SEA_SWING = 4, LAND_SWING = 27; // °C, half the summer-winter range at high latitude over sea and deep inland (Yakutsk ~30)
    static final double SUBSIDENCE = 0.9;        // how much drier the sinking air of the subtropics makes it, at the belt's centre (best fit to Köppen, tools/koppen.py)
    static final double SUBSIDENCE_LAT = 26, SUBSIDENCE_WIDTH = 12; // degrees: centre and half-width of the desert belt (best fit to Köppen, tools/tune.sh)
    static final float LAKE_RAIN_MAX = 1000;     // mm a year lakes can add: the snow belts east of the Great Lakes get ~5 m of snow, ~0.5 m of water
    static final float LAKE_EVAPORATION = 0.5f;  // of the sea's: a lake is shallow, and frozen part of the year where it is cold

    static final float MASS_ELEVATION = 0.3f;    // share of the lapse cooling a broad plateau's heated ground wins back (Tibet ~8 °C of ~29)
    static final float MASS_REACH = 3;           // degrees: how broad high ground must be to heat the air over it

    public final int w, h;

    public final float[] temperature;   // °C
    public final float[] precipitation; // mm per year
    public final float[] anomaly;       // °C the oceans and continentality add to a cell's latitude-and-altitude temperature
    public final float[] amplitude;     // °C, half the range between summer and winter: the sea keeps it small, continents large
    public final float[] summerRain;    // share of the year's rain falling in the warm half: monsoons high, Mediterranean coasts low
    final float[] seaAnomaly;           // °C ocean currents add to the sea surface
    private final float evaporation, rainout, seaCoupling, landCoupling, smoothing, mmPerUnit, boundaryCurrent, easternCurrent; // the rates for this planet's cell size
    private final int passes, reach;    // box blur passes and radius (cells) that spread as far as 4 passes of radius 1 do on the reference planet
    private final float cellMetres;     // m a cell spans east-west

    public Climate(Planet planet) {
        w = planet.w;
        h = planet.h;
        // The rates above are per cell of a 1024-wide planet; cells of other planets are other sizes, so each is turned
        // into the same rate per kilometre, and a cell's rain is spread over its own width. Otherwise a Large planet's
        // air loses its water twice as fast per km and its continents dry out from the coast (Siberia 69% -> 26%).
        // A planet of Medium-sized continents is a bigger planet of Medium-sized cells: its rates stay per cell.
        float s = REFERENCE_WIDTH / planet.scaleWidth;
        evaporation = per(EVAPORATION, s);
        rainout = per(RAINOUT, s);
        seaCoupling = per(SEA_COUPLING, s);
        landCoupling = per(LAND_COUPLING, s);
        smoothing = per(TERRAIN_SMOOTHING, s);
        mmPerUnit = MM_PER_UNIT / s;
        boundaryCurrent = BOUNDARY_CURRENT / s;
        easternCurrent = EASTERN_CURRENT / s;
        cellMetres = CIRCUMFERENCE / planet.scaleWidth;
        reach = Math.max(1, Math.round(1 / s)); // a pass of radius r spreads with variance r(r + 1)/3: match 4 of radius 1 at s = 1
        passes = Math.max(1, Math.round(8 / (s * s * reach * (reach + 1))));
        temperature = new float[w * h];
        anomaly = new float[w * h];
        amplitude = new float[w * h];
        seaAnomaly = currents(planet);
        for (int dir : new int[]{1, -1}) { // format 160: all rows blow on together, a cell at a time, and mix sideways
            float[][] eddies = eddies(dir);
            float[] marine = new float[h], continental = new float[h], land = new float[h], share = new float[h], inland = new float[h], seaSwing = new float[h], landSwing = new float[h];
            for (int y = 0; y < h; y++) {
                double lat = latitude(y, h), abs = Math.abs(lat);
                // Three-cell circulation: trade winds and polar easterlies blow west, mid-latitude westerlies blow
                // east. Between them are calm, shifting zones, so blend the two over ~10° instead of flipping.
                float westerly = smoothstep(25, 35, abs) * (1 - smoothstep(55, 65, abs));
                share[y] = dir > 0 ? westerly : 1 - westerly;
                // Seasons: the swing grows toward the poles and far inland, where no sea stores the summer's heat.
                seaSwing[y] = 1 + (SEA_SWING - 1) * smoothstep(10, 45, abs);
                landSwing[y] = 2 + (LAND_SWING - 2) * smoothstep(0, 65, abs);
                inland[y] = -CONTINENTAL * smoothstep(30, 60, abs); // far from any ocean, high-latitude winters win
            }
            for (int i = 0; i < 2 * w; i++) { // the first lap only spins up the air, so the wrap seam is steady
                for (int y = 0; y < h; y++) {
                    int g = Math.floorMod(dir * i, w) + y * w;
                    boolean sea = planet.height[g] < Planet.SEA_LEVEL;
                    // Air carries the sea's warmth or chill inland, and gains the continent's own as it goes.
                    float couple = sea ? seaCoupling : landCoupling;
                    marine[y] += ((sea ? seaAnomaly[g] : 0) - marine[y]) * couple;
                    continental[y] += ((sea ? 0 : inland[y]) - continental[y]) * couple;
                    land[y] += ((sea ? 0 : 1) - land[y]) * couple; // how far this air has come over land
                    if (i < w) continue;
                    anomaly[g] += share[y] * (marine[y] + continental[y]);
                    amplitude[g] += share[y] * (seaSwing[y] + (landSwing[y] - seaSwing[y]) * land[y]);
                }
                for (float[] air : new float[][]{marine, continental, land}) mix(air, eddies);
            }
        }
        blurNorthSouth(anomaly);
        blurNorthSouth(amplitude);
        massElevation(planet);
        for (int g = 0; g < w * h; g++)
            temperature[g] = seaLevelTemperature(latitude(g / w, h)) + anomaly[g] - LAPSE_RATE * Math.max(Planet.metres(planet.height[g] - Planet.SEA_LEVEL), 0);
        Winds winds = new Winds(planet, temperature, amplitude);
        precipitation = winds.rain;
        summerRain = winds.summer;
    }

    /**
     * The player's climate settings: the whole planet warmer by so many °C, its rain so many times as much. Before the
     * erosion and glaciers (Hydrology reads anomaly and precipitation), so rivers and ice follow; ponytail: the winds
     * aren't re-run, so a warmer planet doesn't also rain more, as real ones do.
     */
    public void shift(float warmer, float rain) {
        if (warmer == 0 && rain == 1) return;
        for (int g = 0; g < temperature.length; g++) {
            temperature[g] += warmer;
            anomaly[g] += warmer;
            precipitation[g] *= rain;
        }
    }

    /**
     * Format 160: the air of neighbouring rows mixes as it blows one cell on. The passing highs and lows stir it sideways
     * like a diffusion of EDDY m2/s, so a rain shadow fans out and fades downwind and a lake's rain spreads. Before, each
     * row kept its own air for good: a range's desert ended in straight east-west lines at the range's ends, and one lake
     * drew a green stripe across it.
     */
    private void mix(float[] air, float[][] eddies) {
        float[] rate = eddies[0], pivot = eddies[1]; // implicit (a tridiagonal solve): stable however fast it mixes, so one pass at every planet size
        for (int y = 1; y < h; y++) air[y] += air[y - 1] * rate[y - 1] / pivot[y - 1];
        air[h - 1] /= pivot[h - 1];
        for (int y = h - 2; y >= 0; y--) air[y] = (air[y] + rate[y] * air[y + 1]) / pivot[y];
    }

    /** mix's numbers for the winds blowing dir: per row, how much it mixes with the next in the time the air takes to cross a cell, and the solve's pivots. */
    private float[][] eddies(int dir) {
        float[] rate = new float[h], pivot = new float[h];
        for (int y = 0; y < h; y++) {
            double cos = y == h - 1 ? 0 : Math.cos(Math.toRadians(latitudeAt(y + 1, h))), row = cellMetres * 2 / Math.PI / Math.max(cos, 0.01); // equal-area rows: taller toward the poles, where cells are narrower
            rate[y] = (float) (EDDY * cellMetres * cos / ((dir > 0 ? WESTERLIES : TRADES) * row * row));
            pivot[y] = 1 + rate[y] + (y == 0 ? 0 : rate[y - 1] - rate[y - 1] * rate[y - 1] / pivot[y - 1]);
        }
        return new float[][]{rate, pivot};
    }

    /**
     * Lake-effect rain, from format 38: big lakes give off water too, and the same winds carry it to their far shores
     * and beyond (the snow belts east of the Great Lakes, the wet shores of Lake Victoria). Lakes are only known once
     * the rivers have run, so this is a second pass that only adds rain; it feeds the biomes, not the rivers.
     */
    public void lakeEffect(Planet planet, java.util.function.IntPredicate lake) {
        float[] extra = new float[w * h];
        float[] westerly = new float[h], band = new float[h];
        for (int y = 0; y < h; y++) {
            double abs = Math.abs(latitude(y, h));
            westerly[y] = smoothstep(25, 35, abs) * (1 - smoothstep(55, 65, abs));
            band[y] = band(latitude(y, h));
        }
        for (int dir : new int[]{1, -1}) {
            float[][] eddies = eddies(dir);
            float[] moisture = new float[h], felt = new float[h];
            for (int i = 0; i < 2 * w; i++) {
                for (int y = 0; y < h; y++) {
                    int g = Math.floorMod(dir * i, w) + y * w;
                    float ground = Math.max(Planet.metres(planet.height[g] - Planet.SEA_LEVEL), 0);
                    if (lake.test(g)) moisture[y] += (capacity(temperature[g]) - moisture[y]) * evaporation * LAKE_EVAPORATION * warmShare(temperature[g], amplitude[g]);
                    if (planet.height[g] < Planet.SEA_LEVEL) moisture[y] = 0; // over the sea the sea's own moisture already counts
                    float rise = (ground - felt[y]) * smoothing;
                    felt[y] += rise;
                    float rain = Math.min(moisture[y], moisture[y] * (band[y] * rainout + Math.max(0, rise) * OROGRAPHIC));
                    moisture[y] -= rain;
                    if (i >= w) extra[g] += (dir > 0 ? westerly[y] : 1 - westerly[y]) * rain * mmPerUnit;
                }
                mix(moisture, eddies);
            }
        }
        blurNorthSouth(extra);
        for (int g = 0; g < w * h; g++) precipitation[g] += Math.min(extra[g], LAKE_RAIN_MAX); // ponytail: a cap where a big lake's air climbs a range at once
    }

    /** A rate per reference cell as the same rate over s reference cells. */
    private static float per(float rate, float s) {
        return 1 - (float) Math.pow(1 - rate, s);
    }

    /** Share of the year above freezing, when open water can evaporate. */
    private static float warmShare(float t, float a) {
        return 1 - frozenShare(t, a);
    }

    /**
     * How readily moist air rains at a latitude: air rises (wet) at the equator and near 60°, and sinks near 30° and at
     * the poles. Where the Hadley cell's air comes down, around 20-35°, it warms and dries as it sinks: the great desert
     * belt (Sahara, Arabia, Kalahari, Australia), deepened by SUBSIDENCE.
     */
    static float band(double lat) {
        double sink = (Math.abs(lat) - SUBSIDENCE_LAT) / SUBSIDENCE_WIDTH;
        return (float) ((0.6 + 0.4 * Math.cos(Math.toRadians(lat * 6))) * (1 - SUBSIDENCE * Math.exp(-sink * sink)));
    }

    /**
     * The mass elevation effect: the sunlit ground of a broad high plateau heats the air over it, so it is far warmer
     * than free air at its height (Lhasa, 3650 m, averages 8 °C; Tibet runs 4-11 °C warm). A lone peak has no such
     * ground round it and stays cold. Adds MASS_ELEVATION of the lapse cooling back, by the ground's height averaged
     * over MASS_REACH degrees, and never more than the cell's own height.
     */
    private void massElevation(Planet planet) {
        float[] ground = new float[w * h], across = new float[w * h];
        for (int g = 0; g < w * h; g++) ground[g] = Math.max(Planet.metres(planet.height[g] - Planet.SEA_LEVEL), 0);
        int rx = Math.max(1, Math.round(MASS_REACH / 360 * w)), ry = Math.max(1, Math.round(MASS_REACH / 180 * h));
        for (int y = 0; y < h; y++) { // running sums along each row, wrapping
            float sum = 0;
            for (int k = -rx; k <= rx; k++) sum += ground[Math.floorMod(k, w) + y * w];
            for (int x = 0; x < w; x++) {
                across[x + y * w] = sum / (2 * rx + 1);
                sum += ground[Math.floorMod(x + rx + 1, w) + y * w] - ground[Math.floorMod(x - rx, w) + y * w];
            }
        }
        for (int x = 0; x < w; x++) { // then down each column, clamped at the poles
            float sum = 0;
            int n = 0;
            for (int y = 0; y <= Math.min(ry, h - 1); y++, n++) sum += across[x + y * w];
            for (int y = 0; y < h; y++) {
                int g = x + y * w;
                anomaly[g] += MASS_ELEVATION * LAPSE_RATE * Math.min(sum / n, ground[g]);
                if (y + ry + 1 < h) { sum += across[x + (y + ry + 1) * w]; n++; }
                if (y - ry >= 0) { sum -= across[x + (y - ry) * w]; n--; }
            }
        }
    }

    /** Mean over the year of the warmth above 0 °C, for annual mean t and half-range a: degree-years of melt and evaporation. */
    public static float warmMean(float t, float a) {
        if (a <= 0 || t >= a) return Math.max(t, 0);
        if (t <= -a) return 0;
        double edge = Math.acos(-t / a); // the warm part of the year runs from -edge to +edge around midsummer
        return (float) ((t * edge + a * Math.sin(edge)) / Math.PI);
    }

    /** Share of the year below freezing, for annual mean t and half-range a. */
    public static float frozenShare(float t, float a) {
        if (a <= 0) return t < 0 ? 1 : 0;
        return (float) (1 - Math.acos(Math.clamp(-t / a, -1, 1)) / Math.PI);
    }

    /** Box blurs along each column (rows clamped at the poles), running sums, so the cost doesn't grow with reach. */
    private void blurNorthSouth(float[] f) {
        float[] src = new float[w * h], sum = new float[w];
        for (int pass = 0; pass < passes; pass++) { // a running sum per column, moved down a row at a time: memory in order
            System.arraycopy(f, 0, src, 0, w * h);
            java.util.Arrays.fill(sum, 0);
            for (int k = -reach; k <= reach; k++) addRow(sum, src, Math.clamp(k, 0, h - 1), 1);
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) f[x + y * w] = sum[x] / (2 * reach + 1);
                addRow(sum, src, Math.min(y + reach + 1, h - 1), 1);
                addRow(sum, src, Math.max(y - reach, 0), -1);
            }
        }
    }

    private void addRow(float[] sum, float[] f, int y, int sign) {
        for (int x = 0; x < w; x++) sum[x] += sign * f[x + y * w];
    }

    /**
     * Sea-surface warmth from the wind-driven gyres. A western boundary current runs poleward warm in the subtropics
     * (Gulf Stream, Kuroshio) and equatorward cold in subpolar seas (Labrador, Oyashio). On the eastern side of an
     * ocean, cold water wells up in the tropics and subtropics (Humboldt, Benguela), while the drift of the subpolar
     * gyre brings warm water to high-latitude west coasts (Norway, British Columbia).
     */
    private float[] currents(Planet planet) {
        float[] sst = new float[w * h];
        int[] fromWest = new int[w], fromEast = new int[w]; // cells to land on that side, along the row
        for (int y = 0; y < h; y++) {
            double abs = Math.abs(latitude(y, h));
            float western = CURRENT_ANOMALY * (smoothstep(10, 20, abs) * (1 - smoothstep(40, 50, abs)) - smoothstep(45, 55, abs) * (1 - smoothstep(70, 80, abs)));
            float eastern = DRIFT_ANOMALY * smoothstep(42, 50, abs) * (1 - smoothstep(70, 80, abs)) - CURRENT_ANOMALY * (1 - smoothstep(30, 40, abs));
            for (int dir : new int[]{1, -1}) {
                int[] dist = dir > 0 ? fromWest : fromEast;
                int d = w;
                for (int i = 0; i < 2 * w; i++) { // two laps, so the wrap seam sees the land beyond it
                    int x = Math.floorMod(dir * i, w);
                    d = planet.height[x + y * w] >= Planet.SEA_LEVEL ? 0 : Math.min(d + 1, w);
                    if (i >= w) dist[x] = d;
                }
            }
            for (int x = 0; x < w; x++)
                sst[x + y * w] = western * (float) Math.exp(-fromWest[x] / boundaryCurrent) + eastern * (float) Math.exp(-fromEast[x] / easternCurrent);
        }
        return sst;
    }

    /**
     * Degrees, +90 at the top row (north pole), -90 at the bottom. Rows are equal-area (Lambert):
     * every row is the same width, so polar rows cover few degrees and the ice caps keep Earth's share of land.
     */
    public static double latitude(int y, int h) {
        return latitudeAt(y + 0.5, h);
    }

    /** Latitude at a fractional row position: 0 is the north edge of the map, h the south edge. */
    public static double latitudeAt(double row, int h) {
        return Math.toDegrees(Math.asin(Math.clamp(1 - 2 * row / h, -1, 1)));
    }

    /** Annual mean °C at sea level: 27 at the equator, -25 at the poles. */
    static float seaLevelTemperature(double latitude) {
        return (float) (-25 + 52 * Math.cos(Math.toRadians(latitude)));
    }

    private static float smoothstep(float a, float b, double x) {
        float t = (float) Math.clamp((x - a) / (b - a), 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** Warm air holds more water, 1 at 25 °C. Gentler than Clausius-Clapeyron's 7%/°C, as real rainfall is. */
    static float capacity(float t) {
        return (float) Math.exp(0.045 * (t - 25));
    }
}
