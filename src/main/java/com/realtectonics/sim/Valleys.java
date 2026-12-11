package com.realtectonics.sim;

/**
 * Format 100: valleys. The planet erodes on 32-block cells, and between them the mountains were only the cells'
 * smooth surface plus ridged noise (the massifs), whose troughs are closed basins, not valleys: the game's ranges had
 * a tenth of the Alps' relief within 10 km and a far steeper spectrum (tools/realdem.py). Here the high land's relief
 * comes from water instead, on points 4 blocks apart (Terrain.VALLEY_STEP; Small and Medium planets only), as a range where uplift and river erosion balance
 * (Cordonnier et al. 2016): the land drains, through any hollow, to the lakes, sea and low ground round it (priority
 * flood, carving through sills; Rho8's random pick among the ways down), and each point stands above the point it drains to by a slope that shrinks with the
 * water gathered there (steady-state stream power, m/n = 1/2): steep where little gathers, the ridges, gentle down the
 * valleys, which branch like a tree. The drainage is worked out again on that land a few times. Only the relief within
 * each cell is kept (the cell's mean is the planet's own), as tall as the massifs were. Only tiles holding high land
 * are kept. Built once per world from the planet (Terrain.valleyLand samples it); read back bilinearly.
 *
 * Format 131, Large and Huge planets (a 4-block grid over the whole planet would take 4-16 times Medium's time and
 * memory): multi-scale, after Schott et al. 2024 ("Terrain amplification using multi-scale erosion"). The whole planet
 * erodes as above on a coarser grid (8 blocks on Large, 16 on Huge: Medium's point count), which lays out the big
 * valleys; then each REGION the game asks for erodes again on the 4-block grid, starting from the coarse land, and
 * only what the coarse grid can't hold is kept from it (high-passed), so the big valleys stay the coarse level's and
 * the fine one adds the side valleys and spurs. Regions overlap by 2 MARGIN and are cross-faded there, so no seams.
 */
final class Valleys {
    static final int TILE = 64;              // points per tile side (a power of two)
    static final int ROUNDS = 2;             // drainage worked out on the land the last one made (4 look the same; 1 leaves blobs)
    static final float FALL = 16;            // blocks a point stands over the one it drains to where only its own rain runs off (the ridges), at full relief; less with more water, as 1/sqrt(points gathered)
    static final float RELIEF = 120;         // blocks of relief that count as full (Terrain.MASSIF_RELIEF)
    static final int SMOOTH = 2;             // rounds of averaging with the 8 points round: soil creeps, and the grid's own steps go
    static final int MEAN_REACH = 2;         // cells either side whose mean height is the planet's (valleys up to that size are kept)
    static final int REGION = 256, MARGIN = 128; // format 131: fine points per region side, and the margin each erodes beyond it, cross-faded with its neighbours (64: neighbours differed by 4+ blocks on 8% of the band they share, 128: 1.3%)
    static final int REGIONS_KEPT = 48;      // format 131: regions cached (1 MB each, ~0.3 s to make)
    /** Format 131: set on a thread making a planet-wide look (the map, underground biomes) so it skips the fine regions, or it would build all ~2,000 of a Large planet's (the preview stuck at 100%). */
    static final ThreadLocal<Boolean> COARSE_ONLY = ThreadLocal.withInitial(() -> false);

    /** What the land is at unzoomed (x, z): out[0] the planet's smooth surface, [1] blocks of relief it may have, [2] 0 free, 1 fixed (lake), 2 off the high land, [3] blocks of unevenness water finds its way by, [4] the relief whose steepness its ridges have (format 122; [1] before). */
    interface Land {
        void sample(double x, double z, float[] out);
    }

    private final int step, pw, ph, tw, th, xBase, zBase;
    private final int[] slotOf;              // tile -> slot, -1 where no high land
    private final float[] delta;             // per slot's points: blocks over the planet's smooth surface
    private final Land land;
    final int fine, smooth, zoom;    // format 131: unzoomed blocks between the fine level's points (0: none)
    private final boolean ridges;    // format 137: creep leaves crests sharp (creep())
    private final java.util.concurrent.ConcurrentHashMap<Long, java.util.concurrent.CompletableFuture<float[]>> regions = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.concurrent.ConcurrentLinkedQueue<Long> regionOrder = new java.util.concurrent.ConcurrentLinkedQueue<>();

    /** fine: format 131's regional level, its points that many unzoomed blocks apart (0: none). ridges: format 137's sharp crests (creep). */
    Valleys(Land land, int cellsW, int cellsH, int blocksPerCell, int originX, int originY, int step, int fine, int zoom, int smooth, boolean ridges, java.util.function.IntPredicate highCell) {
        this.step = step;
        this.ridges = ridges;
        this.land = land;
        this.fine = fine;
        this.smooth = smooth;
        this.zoom = zoom;
        pw = cellsW * blocksPerCell / step;
        ph = cellsH * blocksPerCell / step;
        tw = pw / TILE;
        th = (ph + TILE - 1) / TILE;
        xBase = -originX * blocksPerCell;
        zBase = -originY * blocksPerCell;
        slotOf = new int[tw * th];
        int slots = 0, cellsPerTile = TILE * step / blocksPerCell, per = blocksPerCell / step; // points per cell side
        for (int t = 0; t < tw * th; t++) { // a tile holds high land if a cell within 3 of it does (the coastlines' warp reaches 1.8)
            boolean high = false;
            for (int cy = (t / tw) * cellsPerTile - 3; !high && cy < (t / tw + 1) * cellsPerTile + 3; cy++)
                for (int cx = (t % tw) * cellsPerTile - 3; !high && cx < (t % tw + 1) * cellsPerTile + 3; cx++)
                    high = cy >= 0 && cy < cellsH && highCell.test(Math.floorMod(cx, cellsW) + cy * cellsW);
            slotOf[t] = high ? slots++ : -1;
        }
        int[] tileOfSlot = new int[slots];
        for (int t = 0; t < tw * th; t++) if (slotOf[t] >= 0) tileOfSlot[slotOf[t]] = t;
        int n = slots * TILE * TILE;
        // Memory: ~27 bytes a point (12 million on seed 777, Medium), so a 2 GB game still loads: half floats where a
        // sixteenth of a block is plenty, the flood's level array reused for the water gathered and the smoothing, and the
        // heights turned into the relief in place.
        float[] base = new float[n];
        short[] relief = new short[n], rough = new short[n], steep = new short[n];
        byte[] kind = new byte[n];
        java.util.stream.IntStream.range(0, slots).parallel().forEach(s -> {
            float[] out = new float[5];
            int t = tileOfSlot[s];
            for (int k = 0; k < TILE * TILE; k++) {
                int px = (t % tw) * TILE + k % TILE, pz = (t / tw) * TILE + k / TILE, i = s * TILE * TILE + k;
                if (pz >= ph) { kind[i] = 2; continue; }
                land.sample(xBase + px * (double) step, zBase + pz * (double) step, out);
                base[i] = out[0];
                relief[i] = Float.floatToFloat16(out[1]);
                kind[i] = (byte) out[2];
                rough[i] = Float.floatToFloat16(out[3]);
                steep[i] = Float.floatToFloat16(out[4]);
            }
        });
        for (int i = 0; i < n; i++) // a free point beside land outside is an outlet: water leaves the high land there
            for (int d = 0; kind[i] == 0 && d < 8; d++) {
                int j = neighbour(i, d, tileOfSlot);
                if (j < 0 || kind[j] == 2) kind[i] = 1;
            }
        int[] receiver = new int[n], order = new int[n];
        byte[] dir = new byte[n];
        float[] level = new float[n], area = level, hgt = base.clone(); // the flood's levels, then the water gathered
        byte[] state = new byte[n];              // 1 reached, 2 taken off the heap
        Heap heap = new Heap(level);
        float run = FALL * zoom; // per point, at any spacing: a slope over sqrt(the area in blocks) is the same per point however far apart they are
        for (int round = 0; round < ROUNDS; round++) {
            // Priority flood from the outlets: every point drains somewhere, and the order points are reached in lists
            // each before all it drains (downstream first). Carved, not filled: a filled hollow is a flat, and water
            // crosses a flat in dead straight lines; the unevenness lets it wander as it does on real ground.
            java.util.Arrays.fill(state, (byte) 0);
            for (int i = 0; i < n; i++)
                if (kind[i] == 1) { state[i] = 1; level[i] = hgt[i]; receiver[i] = -1; heap.push(i); }
            int count = 0;
            while (heap.size > 0) {
                int p = heap.pop();
                state[p] = 2;
                order[count++] = p;
                if (receiver[p] >= 0) drain(p, round, level, state, receiver, dir, tileOfSlot);
                for (int d = 0; d < 8; d++) {
                    int q = neighbour(p, d, tileOfSlot);
                    if (q < 0 || state[q] != 0 || kind[q] != 0) continue;
                    state[q] = 1;
                    receiver[q] = p;
                    dir[q] = (byte) d;
                    level[q] = hgt[q] + Float.float16ToFloat(rough[q]);
                    heap.push(q);
                }
            }
            java.util.Arrays.fill(area, 1);
            for (int k = count - 1; k >= 0; k--) {
                int p = order[k];
                if (receiver[p] >= 0) area[receiver[p]] += area[p];
            }
            for (int k = 0; k < count; k++) { // steady state: each point stands above its receiver by its slope
                int p = order[k], r = receiver[p];
                hgt[p] = r < 0 ? base[p] : hgt[r] + run * Float.float16ToFloat(steep[p]) / RELIEF * (dir[p] < 4 ? 1 : 1.4142f) / (float) Math.sqrt(area[p]);
            }
        }
        // Keep only the relief within each cell: the cell's mean height is the planet's.
        int cw = pw / per, ch = (ph + per - 1) / per;
        float[] sum = new float[cw * ch], cnt = new float[cw * ch];
        for (int i = 0; i < n; i++) {
            if (kind[i] == 2) continue;
            int c = cellOf(i, tileOfSlot, per, cw);
            sum[c] += hgt[i] - base[i];
            cnt[c]++;
        }
        float[] wide = new float[cw * ch];
        for (int c = 0; c < sum.length; c++) {
            float sw = 0, nw = 0;
            for (int dz = -MEAN_REACH; dz <= MEAN_REACH; dz++)
                for (int dx = -MEAN_REACH; dx <= MEAN_REACH; dx++) {
                    int e = Math.floorMod(c % cw + dx, cw) + Math.clamp(c / cw + dz, 0, ch - 1) * cw;
                    sw += sum[e];
                    nw += cnt[e];
                }
            wide[c] = nw > 0 ? sw / nw : 0;
        }
        java.util.stream.IntStream.range(0, n).parallel().forEach(i -> {
            if (kind[i] == 2) { hgt[i] = 0; return; }
            int t = tileOfSlot[i / (TILE * TILE)], k = i % (TILE * TILE);
            float fx = ((t % tw) * TILE + k % TILE + 0.5f) / per - 0.5f, fz = ((t / tw) * TILE + k / TILE + 0.5f) / per - 0.5f;
            int cx = (int) Math.floor(fx), cz = (int) Math.floor(fz);
            float ax = fx - cx, az = fz - cz, mean = 0; // cubic B-spline through the cells: no creases at their centres
            for (int b = -1; b <= 2; b++)
                for (int a = -1; a <= 2; a++) mean += spline(a - ax) * spline(b - az) * cellMean(wide, cx + a, cz + b, cw, ch);
            float r = Float.float16ToFloat(relief[i]);
            hgt[i] = Math.clamp(hgt[i] - base[i] - mean, -r, r);
        });
        delta = hgt;
        float[] old = level;
        for (int pass = 0; pass < smooth; pass++) { // SMOOTH; once from format 121 at World scale 2+, where the points already stand 8+ blocks apart and read back bilinearly
            System.arraycopy(delta, 0, old, 0, n);
            java.util.stream.IntStream.range(0, n).parallel().forEach(i -> {
                if (kind[i] == 2) return;
                float total = 2 * old[i], weight = 2, top = -Float.MAX_VALUE, second = -Float.MAX_VALUE;
                for (int d = 0; d < 8; d++) {
                    int j = neighbour(i, d, tileOfSlot);
                    if (j < 0) continue;
                    float w = d < 4 ? 1 : 0.5f;
                    total += w * old[j];
                    weight += w;
                    if (old[j] > top) { second = top; top = old[j]; } else if (old[j] > second) second = old[j];
                }
                delta[i] = creep(old[i], total / weight, second);
            });
        }
    }

    /**
     * A point's height after a round of creep: the mean round it. Format 137: a point stands lowered no further than its
     * second-highest neighbour, so a crest (two neighbours along it as high) stays a sharp edge while a lone spike still
     * comes down; hollows fill as before. Soil creep rounds hilltops over a few hundred metres, and a point here is
     * 1.2-4.9 km of real ground on every planet size and World scale, so real crests at this spacing are edges: averaging
     * them made every range a smooth dome (crest sharpness 0.53 against 1.6-2.4 for the Himalaya, Alps and Smokies at
     * the same block width, at x1 and x4 alike); no creep at all stood every point up as a needle at World scale 4.
     * Only on the level holding the whole relief (Medium's one, Large and Huge's coarse one), not format 131's regions.
     */
    private float creep(float self, float mean, float second) {
        return ridges ? Math.max(mean, Math.min(self, second)) : mean;
    }

    /** Cubic B-spline weight at distance t (|t| < 2): smooth to the second derivative, so the mean leaves no edges. */
    private static float spline(float t) {
        t = Math.abs(t);
        return t < 1 ? (4 - 6 * t * t + 3 * t * t * t) / 6 : t < 2 ? (2 - t) * (2 - t) * (2 - t) / 6 : 0;
    }

    /**
     * Point p drains to one of the points already taken off the heap beside it (each lies downstream of p), picked at
     * random in proportion to how steeply the land falls to it, as Hydrology's Rho8: water on an even slope wanders and
     * gathers into branching valleys instead of running down dead straight parallel grooves. Where the land falls to
     * none (a hollow being carved through) the point that reached it stays.
     */
    private void drain(int p, int round, float[] level, byte[] state, int[] receiver, byte[] dir, int[] tileOfSlot) {
        float total = 0;
        for (int d = 0; d < 8; d++) total += fall(p, d, level, state, tileOfSlot);
        if (total <= 0) return;
        int t = tileOfSlot[p / (TILE * TILE)], k = p % (TILE * TILE);
        int h = ((t % tw) * TILE + k % TILE) * 0x27d4eb2d ^ ((t / tw) * TILE + k / TILE) * 0x165667b1 ^ round * 0x9e3779b9;
        h ^= h >>> 15; h *= 0x2c1b3c6d; h ^= h >>> 12; h *= 0x297a2d39; h ^= h >>> 15;
        float pick = (h >>> 8) / 16777216f * total;
        for (int d = 0; d < 8; d++) {
            float f = fall(p, d, level, state, tileOfSlot);
            if (f <= 0) continue;
            receiver[p] = neighbour(p, d, tileOfSlot); // the last way down, should rounding run past it
            dir[p] = (byte) d;
            if ((pick -= f) < 0) return;
        }
    }

    /** How steeply the land falls from p to its neighbour in direction d, if that one is already off the heap; else 0. */
    private float fall(int p, int d, float[] level, byte[] state, int[] tileOfSlot) {
        int j = neighbour(p, d, tileOfSlot);
        return j >= 0 && state[j] == 2 && level[j] < level[p] ? (level[p] - level[j]) / (d < 4 ? 1 : 1.4142f) : 0;
    }

    private int cellOf(int i, int[] tileOfSlot, int per, int cw) {
        int t = tileOfSlot[i / (TILE * TILE)], k = i % (TILE * TILE);
        return ((t % tw) * TILE + k % TILE) / per + ((t / tw) * TILE + k / TILE) / per * cw;
    }

    private static float cellMean(float[] mean, int cx, int cz, int cw, int ch) {
        return mean[Math.floorMod(cx, cw) + Math.clamp(cz, 0, ch - 1) * cw];
    }

    /** Blocks over the planet's smooth surface at unzoomed (x, z): the relief water made; 0 off the high land. */
    float at(double x, double z) {
        if (fine == 0 || COARSE_ONLY.get()) return coarse(x, z);
        double fx = (x - xBase) / fine, fz = (z - zBase) / fine;
        int kx = Math.floorDiv((int) Math.floor(fx), REGION), kz = Math.floorDiv((int) Math.floor(fz), REGION), across = pw * step / fine / REGION;
        float sum = 0;
        for (int rz = kz - 1; rz <= kz + 1; rz++) {
            float wz = share(fz, rz);
            if (wz <= 0) continue;
            for (int rx = kx - 1; rx <= kx + 1; rx++) {
                float wx = share(fx, rx);
                if (wx <= 0) continue;
                int qx = Math.floorMod(rx, across), qz = rz;
                float[] r = Terrain.cached(regions, regionOrder, REGIONS_KEPT, qx, qz, () -> region(qx, qz));
                sum += wx * wz * bilinear(r, fx - (rx * REGION - MARGIN), fz - (rz * REGION - MARGIN));
            }
        }
        return sum;
    }

    /** Region k's share at fine coordinate p: 1 inside, cross-faded with its neighbour over the 2 MARGIN they share. */
    private static float share(double p, int k) {
        double a = Math.clamp((p - (k * REGION - MARGIN)) / (2.0 * MARGIN), 0, 1), b = Math.clamp(((k + 1) * REGION + MARGIN - p) / (2.0 * MARGIN), 0, 1);
        return (float) (a * a * (3 - 2 * a) * b * b * (3 - 2 * b));
    }

    private static float bilinear(float[] r, double lx, double lz) {
        int m = REGION + 2 * MARGIN;
        lx = Math.clamp(lx, 0, m - 1.001);
        lz = Math.clamp(lz, 0, m - 1.001);
        int x0 = (int) lx, z0 = (int) lz;
        float ax = (float) (lx - x0), az = (float) (lz - z0);
        int i = x0 + z0 * m;
        return (r[i] * (1 - ax) + r[i + 1] * ax) * (1 - az) + (r[i + m] * (1 - ax) + r[i + m + 1] * ax) * az;
    }

    /**
     * Format 131: region (rx, rz) eroded on the fine grid, REGION points plus MARGIN round, row by row. The land starts as
     * the coarse level (anchor) and drains to lakes, the edge of the high land and the region's own edge, which keep it;
     * each other point stands over the one it drains to as in the constructor. Of what that adds, only the part finer
     * than the coarse spacing is kept (less its own blur over it: the fine steady state alone stood its ridges far off the
     * coarse ones, and fixing the coarse valley floors as outlets left them as one-point towers), at a zero mean per
     * cell, and the sum stays within the land's relief.
     */
    private float[] region(int rx, int rz) {
        int m = REGION + 2 * MARGIN, n = m * m, x0 = rx * REGION - MARGIN, z0 = rz * REGION - MARGIN, fpw = pw * step / fine, fph = ph * step / fine, ratio = step / fine;
        float[] base = new float[n], anchor = new float[n], relief = new float[n], rough = new float[n], steep = new float[n], hgt = new float[n], level = new float[n];
        byte[] kind = new byte[n], dir = new byte[n], state = new byte[n];
        float[] out = new float[5];
        for (int k = 0; k < n; k++) {
            int px = Math.floorMod(x0 + k % m, fpw), pz = z0 + k / m;
            if (pz < 0 || pz >= fph) { kind[k] = 2; continue; }
            double x = xBase + px * (double) fine, z = zBase + pz * (double) fine;
            land.sample(x, z, out);
            base[k] = out[0];
            relief[k] = out[1];
            kind[k] = (byte) out[2];
            rough[k] = out[3];
            steep[k] = out[4];
            anchor[k] = base[k] + coarse(x, z);
        }
        for (int k = 0; k < n; k++) { // the region's own edge and points beside land outside are outlets too
            int kx = k % m, kz = k / m;
            if (kind[k] != 0) continue;
            if (kx == 0 || kz == 0 || kx == m - 1 || kz == m - 1) kind[k] = 1;
            else for (int d = 0; d < 8; d++) if (kind[k + DX[d] + DZ[d] * m] == 2) { kind[k] = 1; break; }
        }
        System.arraycopy(anchor, 0, hgt, 0, n);
        int[] receiver = new int[n], order = new int[n];
        float[] area = new float[n];
        Heap heap = new Heap(level);
        float run = FALL * zoom;
        for (int round = 0; round < ROUNDS; round++) {
            java.util.Arrays.fill(state, (byte) 0);
            for (int k = 0; k < n; k++)
                if (kind[k] == 1) { state[k] = 1; level[k] = hgt[k]; receiver[k] = -1; heap.push(k); }
            int count = 0;
            while (heap.size > 0) {
                int p = heap.pop();
                state[p] = 2;
                order[count++] = p;
                if (receiver[p] >= 0) { // Rho8, as drain(): a random way down in proportion to the fall
                    float total = 0;
                    for (int d = 0; d < 8; d++) total += localFall(p, d, m, level, state);
                    if (total > 0) {
                        int h = Math.floorMod(x0 + p % m, fpw) * 0x27d4eb2d ^ (z0 + p / m) * 0x165667b1 ^ (round + 7) * 0x9e3779b9;
                        h ^= h >>> 15; h *= 0x2c1b3c6d; h ^= h >>> 12; h *= 0x297a2d39; h ^= h >>> 15;
                        float pick = (h >>> 8) / 16777216f * total;
                        for (int d = 0; d < 8; d++) {
                            float f = localFall(p, d, m, level, state);
                            if (f <= 0) continue;
                            receiver[p] = p + DX[d] + DZ[d] * m;
                            dir[p] = (byte) d;
                            if ((pick -= f) < 0) break;
                        }
                    }
                }
                int px = p % m, pz = p / m;
                for (int d = 0; d < 8; d++) {
                    int qx = px + DX[d], qz = pz + DZ[d], q = qx + qz * m;
                    if (qx < 0 || qz < 0 || qx >= m || qz >= m || state[q] != 0 || kind[q] != 0) continue;
                    state[q] = 1;
                    receiver[q] = p;
                    dir[q] = (byte) d;
                    level[q] = hgt[q] + rough[q];
                    heap.push(q);
                }
            }
            java.util.Arrays.fill(area, 1);
            for (int k = count - 1; k >= 0; k--) if (receiver[order[k]] >= 0) area[receiver[order[k]]] += area[order[k]];
            for (int k = 0; k < count; k++) {
                int p = order[k], r = receiver[p];
                hgt[p] = r < 0 ? anchor[p] : hgt[r] + run * steep[p] / RELIEF * (dir[p] < 4 ? 1 : 1.4142f) / (float) Math.sqrt(area[p]);
            }
        }
        // What the fine level adds, less its own blur over the coarse spacing (three box passes of radius ratio): only what
        // the coarse grid can't hold.
        float[] add = new float[n], low = new float[n], tmp = new float[n];
        for (int k = 0; k < n; k++) low[k] = add[k] = kind[k] == 2 ? 0 : hgt[k] - anchor[k];
        for (int pass = 0; pass < 3; pass++) {
            for (int z = 0; z < m; z++) for (int x = 0; x < m; x++) { float t = 0; int c = 0; for (int e = Math.max(0, x - ratio); e <= Math.min(m - 1, x + ratio); e++, c++) t += low[e + z * m]; tmp[x + z * m] = t / c; }
            for (int z = 0; z < m; z++) for (int x = 0; x < m; x++) { float t = 0; int c = 0; for (int e = Math.max(0, z - ratio); e <= Math.min(m - 1, z + ratio); e++, c++) t += tmp[x + e * m]; low[x + z * m] = t / c; }
        }
        for (int k = 0; k < n; k++) add[k] -= low[k];
        int per = Terrain.BLOCKS_PER_CELL / fine, cm = m / per;
        float[] sum = new float[cm * cm], cnt = new float[cm * cm], wide = new float[cm * cm];
        for (int k = 0; k < n; k++) if (kind[k] != 2) { int c = (k % m) / per + (k / m) / per * cm; sum[c] += add[k]; cnt[c]++; }
        for (int c = 0; c < cm * cm; c++) {
            float sw = 0, nw = 0;
            for (int dz = -MEAN_REACH; dz <= MEAN_REACH; dz++)
                for (int dx = -MEAN_REACH; dx <= MEAN_REACH; dx++) {
                    int e = Math.clamp(c % cm + dx, 0, cm - 1) + Math.clamp(c / cm + dz, 0, cm - 1) * cm;
                    sw += sum[e];
                    nw += cnt[e];
                }
            wide[c] = nw > 0 ? sw / nw : 0;
        }
        float[] result = new float[n];
        for (int k = 0; k < n; k++) {
            if (kind[k] == 2) { result[k] = anchor[k] - base[k]; continue; }
            float fx = (k % m + 0.5f) / per - 0.5f, fz = (k / m + 0.5f) / per - 0.5f, mean = 0;
            int cx = (int) Math.floor(fx), cz = (int) Math.floor(fz);
            float ax = fx - cx, az = fz - cz;
            for (int b = -1; b <= 2; b++)
                for (int a = -1; a <= 2; a++) mean += spline(a - ax) * spline(b - az) * wide[Math.clamp(cx + a, 0, cm - 1) + Math.clamp(cz + b, 0, cm - 1) * cm];
            result[k] = Math.clamp(anchor[k] - base[k] + add[k] - mean, -relief[k], relief[k]);
        }
        for (int pass = 0; pass < smooth; pass++) {
            System.arraycopy(result, 0, level, 0, n);
            for (int k = 0; k < n; k++) {
                int kx = k % m, kz = k / m;
                if (kind[k] == 2 || kx == 0 || kz == 0 || kx == m - 1 || kz == m - 1) continue;
                float total = 2 * level[k], weight = 2; // plain creep: this level holds only what the coarse can't (high-passed), whose tops kept sharp stood every small bump up as a cone (format 137 on a Large x2 world)
                for (int d = 0; d < 8; d++) { float w = d < 4 ? 1 : 0.5f; total += w * level[k + DX[d] + DZ[d] * m]; weight += w; }
                result[k] = total / weight;
            }
        }
        return result;
    }

    private static float localFall(int p, int d, int m, float[] level, byte[] state) {
        int px = p % m + DX[d], pz = p / m + DZ[d];
        if (px < 0 || pz < 0 || px >= m || pz >= m) return 0;
        int j = px + pz * m;
        return state[j] == 2 && level[j] < level[p] ? (level[p] - level[j]) / (d < 4 ? 1 : 1.4142f) : 0;
    }

    /** The coarse level alone, bilinear. */
    float coarse(double x, double z) {
        double fx = (x - xBase) / step, fz = (z - zBase) / step;
        int px = (int) Math.floor(fx), pz = (int) Math.floor(fz);
        float ax = (float) (fx - px), az = (float) (fz - pz);
        return (value(px, pz) * (1 - ax) + value(px + 1, pz) * ax) * (1 - az) + (value(px, pz + 1) * (1 - ax) + value(px + 1, pz + 1) * ax) * az;
    }

    private float value(int px, int pz) {
        if (pz < 0 || pz >= ph) return 0;
        px = Math.floorMod(px, pw);
        int s = slotOf[px / TILE + pz / TILE * tw];
        return s < 0 ? 0 : delta[s * TILE * TILE + (pz % TILE) * TILE + px % TILE];
    }

    private static final int[] DX = {1, -1, 0, 0, 1, -1, 1, -1}, DZ = {0, 0, 1, -1, 1, 1, -1, -1};

    /** The point beside point i in direction d, or -1 past the poles or in a tile without high land. */
    private int neighbour(int i, int d, int[] tileOfSlot) {
        int k = i % (TILE * TILE), kx = k % TILE, kz = k / TILE;
        if (kx > 0 && kx < TILE - 1 && kz > 0 && kz < TILE - 1) return i + DX[d] + DZ[d] * TILE; // inside the tile
        int t = tileOfSlot[i / (TILE * TILE)];
        int px = Math.floorMod((t % tw) * TILE + k % TILE + DX[d], pw), pz = (t / tw) * TILE + k / TILE + DZ[d];
        if (pz < 0 || pz >= ph) return -1;
        int s = slotOf[px / TILE + pz / TILE * tw];
        return s < 0 ? -1 : s * TILE * TILE + (pz % TILE) * TILE + px % TILE;
    }

    /** Binary min-heap of points keyed by their flood level. */
    private static final class Heap {
        int[] a = new int[4096];                 // grows: only the flood's edge is ever on it
        final float[] key;
        int size;

        Heap(float[] key) {
            this.key = key;
        }

        void push(int p) {
            if (size == a.length) a = java.util.Arrays.copyOf(a, 2 * size);
            int i = size++;
            while (i > 0 && key[a[(i - 1) / 2]] > key[p]) { a[i] = a[(i - 1) / 2]; i = (i - 1) / 2; }
            a[i] = p;
        }

        int pop() {
            int top = a[0], last = a[--size], i = 0;
            while (2 * i + 1 < size) {
                int c = 2 * i + 1;
                if (c + 1 < size && key[a[c + 1]] < key[a[c]]) c++;
                if (key[a[c]] >= key[last]) break;
                a[i] = a[c];
                i = c;
            }
            a[i] = last;
            return top;
        }
    }
}
