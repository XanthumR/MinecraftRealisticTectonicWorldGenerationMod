package com.realtectonics.sim;

import java.util.Arrays;

/**
 * The planet map seen from the side (the 3D view on the planet screen): each cell's colour raised to the height the
 * game builds it, in the game's own proportions (a cell is blocksPerCell blocks across). Drawn as a voxel-space
 * heightfield: per image column, cells front to back, each filling the pixels above what nearer land already covers.
 * Voxels: each cell a column of cubes (flat top, lit like the game's blocks), heights in whole cubes.
 * ponytail: one height per cell (sim metres, not the blocks' relief); fine for a rough look, use Terrain.column for detail.
 */
public final class Relief {
    public static final int SKY = 0x101820;

    /** Each cell's height above sea level in cells, as the game builds it; the sea flat at sea level. */
    public static float[] heights(PlanetData d, float mountainScale, int blocksPerCell) {
        float[] out = new float[d.w * d.h];
        for (int g = 0; g < out.length; g++)
            out[g] = d.metres[g] <= 0 ? 0 : (Terrain.peakY(d.metres[g], mountainScale) - Terrain.SEA_Y) / (float) blocksPerCell;
        return out;
    }

    /**
     * rgb (w x h cells) on an outW x outH image, looking at cell (cu, cv): yaw 0 faces north (as the flat map), pitch is
     * the view's angle above the horizon (PI/2 straight down), radius the cells across half the image. Wraps east-west.
     */
    public static int[] render(int[] rgb, float[] height, int w, int h, double cu, double cv, double yaw, double pitch, double radius, int outW, int outH) {
        int[] out = new int[outW * outH];
        Arrays.fill(out, SKY);
        float top = 0;
        for (float x : height) top = Math.max(top, x);
        double s = outW / (2 * radius), sinP = Math.sin(pitch), cosP = Math.cos(pitch), cosY = Math.cos(yaw), sinY = Math.sin(yaw);
        double db = 1 / (s * sinP), near = -outH / 2.0 / (s * sinP) - top * cosP / sinP, far = outH / 2.0 / (s * sinP); // one pixel of flat land a step
        int sub = (int) Math.clamp(s / MIN_PIXELS, 1, MAX_SUB); // cubes per cell across: smaller cubes the closer the view, none under MIN_PIXELS
        boolean grid = s / sub >= MIN_PIXELS; // a faint line round each cube's top, as in the game
        // Sub-cube heights, each worked out once a frame: neighbouring pixel columns cross the same cubes. Bounded by the
        // view's corners in sub-cells; a view too wide for it (never with sub-cubes on screen) works each out as it meets it.
        double minU = Double.MAX_VALUE, maxU = -Double.MAX_VALUE, minV = Double.MAX_VALUE, maxV = -Double.MAX_VALUE;
        for (double ca : new double[]{-outW / 2.0 / s, outW / 2.0 / s})
            for (double cb : new double[]{near, far}) {
                double u = cu + ca * cosY + cb * sinY, v = cv + ca * sinY - cb * cosY;
                minU = Math.min(minU, u); maxU = Math.max(maxU, u); minV = Math.min(minV, v); maxV = Math.max(maxV, v);
            }
        int cu0 = (int) Math.floor(minU * sub) - 1, cv0 = (int) Math.floor(minV * sub) - 1;
        int cw = (int) Math.ceil(maxU * sub) + 2 - cu0, ch = (int) Math.ceil(maxV * sub) + 2 - cv0;
        float[] cache = sub > 1 && (long) cw * ch <= CACHE_MAX ? cache(cw * ch) : null;
        for (int px = 0; px < outW; px++) {
            double a = (px + 0.5 - outW / 2.0) / s;
            int covered = outH; // the highest row nearer land has filled
            int lastU = Integer.MIN_VALUE, lastV = Integer.MIN_VALUE;
            double lastZ = 0;
            int c0 = 0;
            for (double b = near; b < far && covered > 0; b += db) {
                double u = cu + a * cosY + b * sinY, v = cv + a * sinY - b * cosY;
                if (v < 0 || v >= h) { lastU = Integer.MIN_VALUE; continue; } // past the poles
                int iu = (int) Math.floor(u * sub), iv = (int) (v * sub); // the cube, in sub-cells
                boolean entered = iu != lastU || iv != lastV;
                double z = lastZ;
                if (entered) { // a new cube, worked out once: its cell's colour, and with sub-cubes the height blended from the four nearest cells
                    int g = Math.floorMod(Math.floorDiv(iu, sub), w) + iv / sub * w;
                    c0 = rgb[g];
                    if (sub == 1) z = Math.round(height[g] / VOXEL) * VOXEL; // whole cells: nothing finer to show
                    else if (cache != null && !Float.isNaN(cache[(iu - cu0) + (iv - cv0) * cw])) z = cache[(iu - cu0) + (iv - cv0) * cw];
                    else {
                        double fu = (iu + 0.5) / sub - 0.5, fv = Math.clamp((iv + 0.5) / sub - 0.5, 0, h - 1.001);
                        int ju = (int) Math.floor(fu), jv = (int) fv, g0 = Math.floorMod(ju, w) + jv * w, g1 = Math.floorMod(ju + 1, w) + jv * w;
                        double tx = fu - ju, ty = fv - jv, step = VOXEL / sub;
                        z = Math.round(((height[g0] * (1 - tx) + height[g1] * tx) * (1 - ty) + (height[g0 + w] * (1 - tx) + height[g1 + w] * tx) * ty) / step) * step;
                        if (cache != null) cache[(iu - cu0) + (iv - cv0) * cw] = (float) z;
                    }
                }
                int base = (int) (outH / 2.0 - b * sinP * s) + 1, sy = Math.max(0, (int) (outH / 2.0 - (b * sinP + z * cosP) * s));
                boolean wall = entered && lastU != Integer.MIN_VALUE && z > lastZ; // into a taller cube: its near face
                boolean acrossU = iu != lastU;
                lastU = iu;
                lastV = iv;
                lastZ = z;
                if (sy >= covered) continue;
                double shade = wall ? (acrossU ? WALL_X : WALL_Z) : 1;
                if (!wall && grid) { // the edges of each cube's top
                    double fu = u * sub - iu, fv = v * sub - iv, edge = 1.5 * sub / s;
                    if (fu < edge || fu > 1 - edge || fv < edge || fv > 1 - edge) shade = EDGE;
                }
                int c = shade(c0, shade);
                for (int y = sy, end = Math.min(covered, base); y < end; y++) out[px + y * outW] = c; // down to its own foot: no smear past the poles
                covered = sy;
            }
        }
        return out;
    }

    static final double VOXEL = 1;                       // cube height in cells: cubes as tall as they are wide
    static final double WALL_X = 0.6, WALL_Z = 0.78;     // side faces' light, east-west and north-south facing (the game's own shading)
    static final double EDGE = 0.86;                      // the line round a cube's top
    static final double MIN_PIXELS = 6;                   // smallest cube drawn, in pixels across; cells split into more cubes as the view closes in
    static final int MAX_SUB = 4;                         // cubes per cell across at most: the cells' blend holds no finer detail

    static final int CACHE_MAX = 1 << 22;                 // sub-cubes the per-frame height cache holds at most (16 MB)
    private static float[] cacheBuffer = new float[0];  // ponytail: one renderer at a time (the planet screen's); kept between frames

    /** The height cache cleared to NaN (not worked out yet), grown when a view needs more. */
    private static float[] cache(int n) {
        if (cacheBuffer.length < n) cacheBuffer = new float[Math.max(n, cacheBuffer.length * 2)];
        Arrays.fill(cacheBuffer, 0, n, Float.NaN);
        return cacheBuffer;
    }

    private static int shade(int c, double f) {
        return (int) ((c >> 16 & 255) * f) << 16 | (int) ((c >> 8 & 255) * f) << 8 | (int) ((c & 255) * f);
    }
}
