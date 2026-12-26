package com.realtectonics.sim;

import java.util.function.IntConsumer;
import java.util.stream.IntStream;

/**
 * Format 161: the winds as a fluid. The low air is one layer on the turning globe (the shallow water equations): the
 * world's pressure belts and the warmth of land and sea push it, the planet's spin turns it, the ground drags it and high
 * ground closes its way. Vapour then rides that wind, off the seas and over the land, and falls as rain. Run for January,
 * July and the equinoxes, on a latitude-longitude grid coarser than the planet's cells. The monsoons, the trades bending
 * round continents and the rain belt following the sun come out by themselves.
 * Format 162: high ground poleward shuts the dry polar air out, so the monsoon breaks the sinking subtropical air in
 * front of it (India before the Himalaya); with no such wall the desert stays (the Sahara).
 * On Earth (tools/koppen.py) the climate map agrees on 79% of the land against the zonal rows' 76%, the rain's pattern
 * 0.77 against 0.60.
 */
final class Winds {
    static final int GRID = 256;                 // columns round a Medium planet; 512 gives the same climate
    static final double SPIN = 7.292e-5;         // 1/s
    static final double WAVE = 45;               // m/s: how fast the layer evens out its pressure
    static final double DAY = 86400, STEP = 600; // s
    static final double DAYS = 24;               // the wind settles in, and its last third is averaged
    static final double HPA = 83;                // m2/s2 of pressure push per hPa
    static final double HIGH = 8, LOW = 14, TROUGH = 9; // hPa: the subtropical highs at 31°, the subpolar lows at 62°, the trough where the sun stands
    static final double HEAT = 0.45;             // hPa per °C land is warmer than its latitude: summer lows, winter highs
    static final double SEA_DRAG = 4e-6, LAND_DRAG = 4.7e-5; // 1/s
    static final double SHUT = 1300;             // m: ground this much over 300 m leaves the layer 1/e of its way
    static final double STIR = 6.5e6, STORMS = 0; // m2/s: weather mixing vapour, and what the storm belts at 48° add
    static final double VAPOUR_HEIGHT = 1700;    // m: scale height of vapour
    static final double RAINOUT = 1.9, EVAPORATE = 1.2; // days: saturated air rains out, the sea fills dry air
    static final double UPSLOPE = 0.14;          // share of the vapour lifted up a slope that falls there
    static final double SLOPE_MOST = 0.4, SLOPE_HALF = 0.01; // the planet's own slopes: rain on the windward side e^SLOPE_MOST times as much at most, on the lee as much less; the slope (m/m) that brings tanh(1) of it
    static final double SINK = 1, DRY = 0.94;    // how much of the rain that sinking holds back at its centre; relative humidity the sea fills the air to
    static final double SINK_LAT = 22.3, SINK_WIDTH = 16, SINK_SHIFT = 2; // degrees: the belt of sinking air that holds rain back, following the sun
    static final double EAST_COAST = 0.7;        // share of that lifted on land with an ocean to its east
    static final int EAST_REACH = 16;            // grid cells east it looks for the ocean, ~2,400 km
    static final double SPREAD = 1.5;            // how much winds spreading apart, whose air sinks, hold rain back (per 1/day)
    static final double BREAK = 1, BREAK_DAMP = 0.4, BREAK_LOW = 5.7; // behind a wall the monsoon breaks the sinking: how much of it at most, the relative humidity that takes half of that, and the hPa of low pressure it needs
    static final double WALL = 2500;             // m: mean height poleward (within WALL_REACH) that shuts the dry polar air out half
    static final int WALL_REACH = 14, WALL_SIDE = 7; // grid rows poleward (20°) a wall is felt, grid columns (10°) either side its height is averaged over
    static final int WALL_SOFT = 24;              // smoothing passes over it (~2.4 grid cells)
    static final double DRAW = 7;                // degrees farther poleward the trough stands before such a wall
    static final double TROUGH_LAND = 0.7, TROUGH_MOST = 27; // how far the trough goes to the warmest latitude, and the farthest from the equator that is looked for, degrees
    static final double RECYCLED = 0.47, RECYCLED_MAX = 6; // share of its rain warm land gives back, mm a day at most
    static final double WET = 25;                // days the vapour runs, its last fifth averaged

    final int nx, ny;
    final float[] rain, summer;                  // per planet cell: mm a year, and the warm half's share
    private final double[] wall;                 // 0-1 per grid cell: high ground poleward that shuts dry polar air out, so damp warm air gathers before it (the Himalaya for India)
    private final double dy, dl, radius, belts;  // m a row, radians a column, m, how much stronger a bigger planet's belts push
    private final double[] ground, land, mean, swing; // per grid cell: m, share, °C at sea level, °C half the summer-winter range

    Winds(Planet planet, float[] temperature, float[] amplitude) {
        int w = planet.w, h = planet.h;
        // A planet of Medium-sized continents is a bigger globe: more grid cells of the same size, and belts that push as
        // hard per km although their latitudes lie farther apart
        belts = Math.max(1, w / planet.scaleWidth);
        nx = GRID * (int) belts;
        ny = nx / 2;
        radius = 6.371e6 * belts;
        dl = 2 * Math.PI / nx;
        dy = Math.PI * radius / ny;
        int n = nx * ny;
        ground = new double[n];
        land = new double[n];
        mean = new double[n];
        swing = new double[n];
        rows(y -> {
            int r0 = planetRow(y - 0.5, h), r1 = Math.max(r0 + 1, planetRow(y + 0.5, h));
            for (int x = 0; x < nx; x++) {
                int i = x + y * nx, c0 = (int) ((long) x * w / nx), c1 = Math.max(c0 + 1, (int) ((x + 1L) * w / nx));
                for (int r = r0; r < r1; r++) for (int c = c0; c < c1; c++) {
                    float m = Planet.metres(planet.height[c + r * w] - Planet.SEA_LEVEL), up = Math.max(m, 0);
                    ground[i] += up;
                    land[i] += m > 0 ? 1 : 0;
                    mean[i] += temperature[c + r * w] + Climate.LAPSE_RATE * up;
                    swing[i] += amplitude[c + r * w];
                }
                int cells = (r1 - r0) * (c1 - c0);
                for (double[] f : new double[][]{ground, land, mean, swing}) f[i] /= cells;
            }
        });
        wall = walls();
        double[][][] seasons = {season(-1), season(1), season(0)};
        float[][] slope = slopes(planet);
        rain = new float[w * h];
        summer = new float[w * h];
        IntStream.range(0, h).parallel().forEach(y -> {
            double lat = Climate.latitude(y, h), gy = (90 - lat) * ny / 180 - 0.5;
            for (int x = 0; x < w; x++) {
                double gx = (x + 0.5) * nx / w - 0.5;
                double[] fell = new double[3];
                for (int k = 0; k < 3; k++) {
                    double u = sample(seasons[k][1], gx - 0.5, gy), v = sample(seasons[k][2], gx, gy - 0.5), up = (u * slope[0][x + y * w] + v * slope[1][x + y * w]) / (1 + Math.hypot(u, v));
                    fell[k] = sample(seasons[k][0], gx, gy) * Math.exp(SLOPE_MOST * Math.tanh(up / SLOPE_HALF));
                }
                double all = fell[0] + fell[1] + 2 * fell[2];
                rain[x + y * w] = (float) (all / 4 * 365);
                summer[x + y * w] = all > 0 ? (float) ((fell[lat >= 0 ? 1 : 0] + fell[2]) / all) : 0.5f;
            }
        });
    }

    /** Where high ground stands poleward, 0-1. */
    private double[] walls() {
        double[] across = new double[nx * ny], wall = new double[nx * ny];
        rows(y -> {
            for (int x = 0; x < nx; x++) for (int e = -WALL_SIDE; e <= WALL_SIDE; e++) across[x + y * nx] += ground[col(x + e) + y * nx] / (2 * WALL_SIDE + 1);
        });
        rows(y -> {
            int reach = WALL_REACH * (int) belts, pole = y < ny / 2 ? -1 : 1;
            for (int x = 0; x < nx; x++) {
                double top = 0;
                for (int k = 1; k <= reach && y + pole * k >= 0 && y + pole * k < ny; k++) top = Math.max(top, across[x + (y + pole * k) * nx]);
                double t = Math.pow(top / WALL, 4);
                wall[x + y * nx] = t / (1 + t);
            }
        });
        for (int k = 0; k < WALL_SOFT; k++) { // its edges fade out, or the monsoon ends along straight lines
            double[] q = wall.clone();
            rows(y -> {
                for (int x = 0; x < nx; x++) wall[x + y * nx] = (4 * q[x + y * nx] + q[col(x - 1) + y * nx] + q[col(x + 1) + y * nx] + q[x + Math.max(y - 1, 0) * nx] + q[x + Math.min(y + 1, ny - 1) * nx]) / 8;
            });
        }
        return wall;
    }

    /** How steeply the ground rises eastward and northward at each cell, over three cells: the slopes the grid is too coarse to see. */
    private float[][] slopes(Planet planet) {
        int w = planet.w, h = planet.h;
        float[] up = new float[w * h];
        for (int g = 0; g < up.length; g++) up[g] = Math.max(Planet.metres(planet.height[g] - Planet.SEA_LEVEL), 0);
        float[][] slope = new float[2][w * h];
        double wide = 2 * Math.PI * radius / w;
        IntStream.range(1, h - 1).parallel().forEach(y -> {
            double c = Math.max(0.1, Math.cos(Math.toRadians(Climate.latitude(y, h)))), tall = 2 * radius / h / c; // equal-area rows
            for (int x = 0; x < w; x++) {
                int e = (x + 1) % w, d = (x + w - 1) % w, n = (y - 1) * w, m = y * w, s = (y + 1) * w;
                slope[0][x + m] = (float) ((up[e + n] + 2 * up[e + m] + up[e + s] - up[d + n] - 2 * up[d + m] - up[d + s]) / (8 * wide * c));
                slope[1][x + m] = (float) ((up[d + n] + 2 * up[x + n] + up[e + n] - up[d + s] - 2 * up[x + s] - up[e + s]) / (8 * tall));
            }
        });
        return slope;
    }

    /** Rain, mm a day, and the wind east and north, m/s, with the sun north (1), south (-1) or over the equator (0). */
    private double[][] season(int sun) {
        double[] t = new double[nx * ny];
        for (int i = 0; i < t.length; i++) t[i] = mean[i] + swing[i] * Math.clamp(lat(i / nx) / 12, -1, 1) * sun;
        double[][] wind = blow(sun, t);
        return new double[][]{vapour(sun, t, wind[0], wind[1], wind[2]), wind[0], wind[1]};
    }

    private int col(int x) { return Math.floorMod(x, nx); }
    private double lat(double y) { return 90 - (y + 0.5) * 180 / ny; }
    private double cos(double y) { return Math.max(0.3, Math.cos(Math.toRadians(lat(y)))); } // cells near the poles kept from shrinking to nothing
    private static double bell(double x, double width) { return Math.exp(-x * x / (width * width)); }
    private void rows(IntConsumer row) { IntStream.range(0, ny).parallel().forEach(row); }

    private int planetRow(double y, int h) {
        return Math.clamp((int) ((1 - Math.sin(Math.toRadians(lat(y)))) / 2 * h), 0, h - 1);
    }

    private double sample(double[] f, double x, double y) {
        int i = (int) Math.floor(x), j = (int) Math.floor(y), a = Math.clamp(j, 0, ny - 1) * nx, b = Math.clamp(j + 1, 0, ny - 1) * nx;
        double u = x - i, v = y - j;
        return (f[col(i) + a] * (1 - u) + f[col(i + 1) + a] * u) * (1 - v) + (f[col(i) + b] * (1 - u) + f[col(i + 1) + b] * u) * v;
    }

    /** The pressure the sun and the land's warmth keep up, m2/s2. */
    private double[] pressure(int sun, double[] t) {
        double[] p = new double[nx * ny], trough = new double[nx]; // the latitude the trough lies at: near the warmest, so far inland over summer continents
        for (int x = 0; x < nx; x++) {
            double sum = 0, at = 0;
            for (int y = 0; y < ny; y++) {
                if (Math.abs(lat(y)) > TROUGH_MOST) continue;
                double warm = Math.exp(1.2 * (t[x + y * nx] - 27));
                sum += warm;
                at += warm * lat(y);
            }
            trough[x] = TROUGH_LAND * at / sum + 1.5 * sun;
            int here = Math.clamp((int) ((90 - trough[x]) * ny / 180), 0, ny - 1);
            trough[x] += DRAW * wall[x + here * nx] * sun;
        }
        for (int k = 0; k < 6; k++) {
            double[] q = trough.clone();
            for (int x = 0; x < nx; x++) {
                double m = 0;
                for (int e = -6; e <= 6; e++) m += q[col(x + e)];
                trough[x] = m / 13;
            }
        }
        for (int y = 0; y < ny; y++) {
            double sum = 0, sea = 0, lat = lat(y), abs = Math.abs(lat - 4 * sun); // sea: the latitude's temperature, its seas counting most
            for (int x = 0; x < nx; x++) {
                double share = 1.02 - land[x + y * nx];
                sum += share;
                sea += share * t[x + y * nx];
            }
            for (int x = 0; x < nx; x++) p[x + y * nx] = HPA * (belts * (HIGH * bell(abs - 31, 13) - LOW * bell(abs - 62, 12) - TROUGH * bell(lat - trough[x], 9))
                    - HEAT * (t[x + y * nx] - sea / sum) * Math.min(1, 1.3 - Math.abs(lat) / 90));
        }
        return p;
    }

    /** The wind that settles in, m/s: east through each cell's east face, north through the face south of it; and the pressure behind it. */
    private double[][] blow(int sun, double[] t) {
        int n = nx * ny, steps = (int) (DAYS * DAY / STEP), from = steps * 2 / 3;
        double[] rest = pressure(sun, t), p = rest.clone(), u = new double[n], v = new double[n], next = new double[n], ue = new double[n], vs = new double[n], open = new double[n];
        for (int i = 0; i < n; i++) open[i] = Math.max(0.03, Math.exp(-Math.max(0, ground[i] - 300) / SHUT));
        for (int s = 0; s < steps; s++) {
            rows(y -> {
                double c = cos(y), cn = y == 0 ? 0 : cos(y - 0.5), cs = y == ny - 1 ? 0 : cos(y + 0.5), dx = radius * c * dl;
                for (int x = 0; x < nx; x++) {
                    int i = x + y * nx, west = col(x - 1) + y * nx, east = col(x + 1) + y * nx;
                    double out = (u[i] * Math.min(open[i], open[east]) - u[west] * Math.min(open[i], open[west])) / dx
                            + ((y == 0 ? 0 : v[i - nx] * cn * Math.min(open[i], open[i - nx])) - (y == ny - 1 ? 0 : v[i] * cs * Math.min(open[i], open[i + nx]))) / (dy * c);
                    p[i] = (p[i] - STEP * WAVE * WAVE * out + STEP / DAY * rest[i]) / (1 + STEP / DAY); // back to rest within a day
                }
            });
            if (s % 2 == 0) { east(p, u, v, open, next); north(p, u, v, open, next); } // in turns, so the spin's push stays balanced
            else { north(p, u, v, open, next); east(p, u, v, open, next); }
            if (s >= from) for (int i = 0; i < n; i++) { ue[i] += u[i] / (steps - from); vs[i] += v[i] / (steps - from); }
        }
        return new double[][]{ue, vs, rest};
    }

    private double drag(int a, int b, double[] open) {
        return (SEA_DRAG + (land[a] + land[b]) / 2 * (LAND_DRAG - SEA_DRAG)) * (0.5 + 0.5 / Math.min(open[a], open[b]));
    }

    private void east(double[] p, double[] u, double[] v, double[] open, double[] next) {
        rows(y -> {
            double c = cos(y), dx = radius * c * dl, sin = Math.sin(Math.toRadians(lat(y))), curve = c > 0.3 ? Math.tan(Math.toRadians(lat(y))) / radius : 0;
            for (int x = 0; x < nx; x++) {
                int i = x + y * nx, e = col(x + 1) + y * nx, w = col(x - 1) + y * nx;
                double a = u[i], b = ((y == 0 ? 0 : v[i - nx] + v[e - nx]) + (y == ny - 1 ? 0 : v[i] + v[e])) / 4;
                double ax = a > 0 ? a - u[w] : u[e] - a, ay = b > 0 ? (y == ny - 1 ? 0 : a - u[i + nx]) : (y == 0 ? 0 : u[i - nx] - a);
                next[i] = (a + STEP * ((2 * SPIN * sin + a * curve) * b - (p[e] - p[i] + a * ax) / dx - b * ay / dy)) / (1 + STEP * drag(i, e, open));
            }
        });
        System.arraycopy(next, 0, u, 0, u.length);
    }

    private void north(double[] p, double[] u, double[] v, double[] open, double[] next) {
        rows(y -> {
            if (y == ny - 1) return; // no wind through the pole
            double c = cos(y + 0.5), dx = radius * c * dl, sin = Math.sin(Math.toRadians(lat(y + 0.5))), curve = c > 0.3 ? Math.tan(Math.toRadians(lat(y + 0.5))) / radius : 0;
            for (int x = 0; x < nx; x++) {
                int i = x + y * nx, s = i + nx, w = col(x - 1) + y * nx;
                double a = v[i], b = (u[i] + u[w] + u[s] + u[w + nx]) / 4;
                double ax = b > 0 ? a - v[w] : v[col(x + 1) + y * nx] - a, ay = a > 0 ? a - v[s] : y == 0 ? 0 : v[i - nx] - a;
                next[i] = (a - STEP * ((2 * SPIN * sin + b * curve) * b + (p[i] - p[s] + a * ay) / dy + b * ax / dx)) / (1 + STEP * drag(i, s, open));
            }
        });
        System.arraycopy(next, 0, v, 0, v.length - nx);
    }

    /**
     * Vapour (mm in the column) carried by the wind and mixed by passing weather, and the rain it leaves, mm a day. Each
     * hour it is carried along the rows, then along the columns, each solved whole (implicit), so it stays stable however
     * hard the mixing. What moves is the share of what the air can hold: over high ground only the thin air above it does.
     */
    private double[] vapour(int sun, double[] t, double[] u, double[] v, double[] p) {
        int n = nx * ny, steps = (int) (WET * 24), from = steps * 4 / 5;
        double dt = DAY / 24, half4 = Math.pow(BREAK_DAMP, 4);
        double[] holds = new double[n], q = new double[n], rain = new double[n], lift = new double[n], fall = new double[n], held = new double[n], broken = new double[n], evaporation = new double[n], recycled = new double[n];
        for (int i = 0; i < n; i++) {
            holds[i] = 48 * Math.exp(0.064 * (Math.max(-60, t[i]) - 27) - ground[i] / VAPOUR_HEIGHT);
            q[i] = 0.6 * holds[i];
            recycled[i] = land[i] * RECYCLED / (1 + Math.exp((7.5 - t[i]) / 3)); // frozen ground gives nothing back
        }
        double[] west = new double[n], mid = new double[n], east = new double[n], north = new double[n], centre = new double[n], south = new double[n];
        rows(y -> {
            double lat = lat(y), abs = Math.abs(lat), c = cos(y), dx = radius * c * dl, rx = dt / dx, ry = dt / (dy * c), cn = y == 0 ? 0 : cos(y - 0.5), cs = y == ny - 1 ? 0 : cos(y + 0.5);
            double stir = stir(y) / dx, stirNorth = stir(y - 0.5) / dy, stirSouth = stir(y + 0.5) / dy, sink = bell(Math.abs(lat - SINK_SHIFT * sun) - SINK_LAT, SINK_WIDTH);
            for (int x = 0; x < nx; x++) {
                int i = x + y * nx, w = col(x - 1) + y * nx, e = col(x + 1) + y * nx, a = i - nx, b = i + nx;
                double he = Math.min(holds[i], holds[e]) * rx, hw = Math.min(holds[i], holds[w]) * rx;
                west[i] = -(Math.max(u[w], 0) + stir) * hw / holds[w];
                east[i] = -(Math.max(-u[i], 0) + stir) * he / holds[e];
                mid[i] = 1 + ((Math.max(u[i], 0) + stir) * he + (Math.max(-u[w], 0) + stir) * hw) / holds[i];
                centre[i] = 1;
                if (y > 0) {
                    double f = Math.min(holds[i], holds[a]) * cn * ry;
                    north[i] = -(Math.max(-v[a], 0) + stirNorth) * f / holds[a];
                    centre[i] += (Math.max(v[a], 0) + stirNorth) * f / holds[i];
                }
                if (y < ny - 1) {
                    double f = Math.min(holds[i], holds[b]) * cs * ry;
                    south[i] = -(Math.max(v[i], 0) + stirSouth) * f / holds[b];
                    centre[i] += (Math.max(-v[i], 0) + stirSouth) * f / holds[i];
                }
                double climb = (u[i] + u[w]) / 2 * (ground[e] - ground[w]) / (2 * dx) + (y > 0 && y < ny - 1 ? (v[i] + v[a]) / 2 * (ground[a] - ground[b]) / (2 * dy) : 0);
                double gather = (u[w] - u[i]) / dx + ((y < ny - 1 ? v[i] * cs : 0) - (y > 0 ? v[a] * cn : 0)) / (dy * c); // how fast the winds run together (less: spread apart)
                lift[i] = Math.max(0, climb) / VAPOUR_HEIGHT * UPSLOPE;
                // The highs' air sinks over the subtropics and holds rain back, but round their western side warm sea air streams onto the east coasts
                double sea = 0;
                for (int k = 0; k < EAST_REACH; k++) sea += 1 - land[col(x + k) + y * nx];
                double wet = EAST_COAST * Math.min(1, 1.6 * sea / EAST_REACH) * (0.5 + 0.5 * land[col(x - EAST_REACH / 2) + y * nx]) * Math.clamp((abs - 18) / 10, 0, 1);
                fall[i] = 1 / (RAINOUT * DAY) / (1 + Math.max(0, -gather) * DAY * SPREAD);
                // but where a summer low draws in damp air before a mountain wall it rises instead and the monsoon breaks (India); with no wall poleward the low stays dry (the Sahara)
                held[i] = SINK * sink * (1 - wet);
                broken[i] = BREAK * wall[i] * Math.clamp(-p[i] / HPA / belts / BREAK_LOW, 0, 1);
                evaporation[i] = (1 - land[i]) * (0.4 + Math.hypot((u[i] + u[w]) / 2, (y > 0 ? v[a] + v[i] : v[i]) / 2) / 8) / (EVAPORATE * DAY);
            }
        });
        // The matrices stay the same each hour, so they are factored once. Rows are rings: ring is what closing them adds (Sherman-Morrison).
        double[] row = new double[n], column = new double[n], ring = new double[n], close = new double[ny], gamma = new double[ny], link = new double[ny];
        rows(y -> {
            int o = y * nx, e = o + nx - 1;
            double g = gamma[y] = -mid[o];
            link[y] = west[o] / g;
            mid[o] -= g;
            mid[e] -= west[o] * east[e] / g;
            row[o] = 1 / mid[o];
            for (int i = o + 1; i <= e; i++) row[i] = 1 / (mid[i] - west[i] * east[i - 1] * row[i - 1]);
            ring[o] = g;
            ring[e] = east[e];
            solve(ring, west, row, east, o, e);
            close[y] = 1 / (1 + ring[o] + link[y] * ring[e]);
        });
        for (int i = 0; i < n; i++) column[i] = 1 / (i < nx ? centre[i] : centre[i] - north[i] * south[i - nx] * column[i - nx]);
        for (int s = 0; s < steps; s++) {
            boolean keep = s >= from;
            rows(y -> {
                int o = y * nx, e = o + nx - 1;
                solve(q, west, row, east, o, e);
                double f = (q[o] + link[y] * q[e]) * close[y];
                for (int i = o; i <= e; i++) q[i] -= f * ring[i];
            });
            for (int i = 0; i < n; i++) q[i] = (i < nx ? q[i] : q[i] - north[i] * q[i - nx]) * column[i];
            for (int i = n - nx - 1; i >= 0; i--) q[i] -= south[i] * column[i] * q[i + nx];
            rows(y -> {
                for (int i = y * nx; i < (y + 1) * nx; i++) {
                    double damp = Math.max(0, q[i]) / holds[i], full = Math.min(damp, 1.3), d4 = damp * damp * damp * damp, wetness = d4 / (d4 + half4);
                    double wrung = Math.max(0, q[i]) * (1 - Math.exp(-dt * (full * full * fall[i] * (1 - held[i] * (1 - broken[i] * wetness)) + lift[i] * damp))), day = wrung * DAY / dt;
                    q[i] = Math.max(0, q[i]) - wrung + dt * evaporation[i] * Math.max(0, DRY - damp) * holds[i] / (1 + dt * evaporation[i])
                            + recycled[i] * Math.min(day, RECYCLED_MAX) * dt / DAY * Math.clamp(1.1 - damp, 0, 1);
                    if (keep) rain[i] += day / (steps - from);
                }
            });
        }
        return rain;
    }

    private double stir(double y) { return STIR + STORMS * bell(Math.abs(lat(y)) - 48, 16); }

    /** One row's tridiagonal solve, its pivots known. */
    private static void solve(double[] q, double[] low, double[] pivot, double[] high, int o, int e) {
        q[o] *= pivot[o];
        for (int i = o + 1; i <= e; i++) q[i] = (q[i] - low[i] * q[i - 1]) * pivot[i];
        for (int i = e - 1; i >= o; i--) q[i] -= high[i] * pivot[i] * q[i + 1];
    }
}
