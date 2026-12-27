import com.realtectonics.sim.*; import java.lang.reflect.*; import java.nio.file.*; import java.util.*;
/**
 * Thin walls on caldera rims: planet.bin seed format... For every caldera, 64 rays out from the middle; a ray has a blade
 * where the ground stands BLADE blocks or more over the land 20 blocks further in and further out (no rockfall), the sea
 * counted as high: a headland between two fjords is no wall. Prints
 * the calderas with blades and the totals per format.
 */
public class Calderas {
    static final int BLADE = 20, STEP = 20, RAYS = 64;
    static Object get(Object o, String name) throws Exception { Field f = o.getClass().getDeclaredField(name); f.setAccessible(true); return f.get(o); }
    public static void main(String[] a) throws Exception {
        PlanetData d = PlanetData.load(Path.of(a[0]));
        for (int k = 2; k < a.length; k++) {
            d.format = Integer.parseInt(a[k]);
            Terrain t = new Terrain(d, Long.parseLong(a[1]), 1, 1, 2);
            Set<Object> cones = Collections.newSetFromMap(new IdentityHashMap<>());
            Method near = Terrain.class.getDeclaredMethod("conesNear", double.class, double.class);
            near.setAccessible(true);
            for (int z = -d.h * 16 + 16; z < d.h * 16; z += 64) for (int x = 0; x < d.w * 32; x += 64) cones.addAll((Collection<?>) near.invoke(t, (double) x, (double) z));
            int calderas = 0, walled = 0, rays = 0;
            StringBuilder worst = new StringBuilder();
            for (Object c : cones) {
                if (!(boolean) get(c, "collapsed")) continue;
                Volcano v = (Volcano) get(c, "v");
                Method sb = Volcano.class.getDeclaredMethod("superBlocks"), su = Volcano.class.getDeclaredMethod("supervolcano");
                sb.setAccessible(true); su.setAccessible(true);
                boolean big = (boolean) su.invoke(v);
                double x = (double) get(c, "x"), z = (double) get(c, "z"), r = big ? ((Number) sb.invoke(v)).doubleValue() : 0.3 * (float) get(c, "radius");
                calderas++;
                int blades = 0, tallest = 0;
                for (int i = 0; i < RAYS; i++) {
                    double cos = Math.cos(2 * Math.PI * i / RAYS), sin = Math.sin(2 * Math.PI * i / RAYS);
                    int from = (int) (0.6 * r), n = (int) (1.3 * r + 80) + STEP - from; int[] g = new int[n / 4 + 1];
                    for (int j = 0; j < g.length; j++) { var q = t.column((int) (x + cos * (from + 4 * j)), (int) (z + sin * (from + 4 * j))); g[j] = q.water() == 62 && q.ground() < 62 ? 9999 : q.ground(); }
                    int best = 0;
                    for (int j = STEP / 4; j + STEP / 4 < g.length; j++) if (g[j] != 9999) best = Math.max(best, g[j] - Math.max(g[j - STEP / 4], g[j + STEP / 4]));
                    if (best >= BLADE) { blades++; tallest = Math.max(tallest, best); }
                }
                rays += blades;
                if (blades >= 3) { walled++; worst.append(String.format("   %d %d %s radius %.0f: %d rays, up to %d blocks%n", (int) x, (int) z, big ? "super" : "caldera", r, blades, tallest)); }
            }
            System.out.printf("%s format %d: %d calderas, %d with walls (3+ rays), %d wall rays%n%s", a[0], d.format, calderas, walled, rays, worst);
        }
    }
}
