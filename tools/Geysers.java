import com.realtectonics.sim.*;
import java.nio.file.*;
import java.util.*;

/** Format 170's geyser basins: java -cp build/classes/java/main tools/Geysers.java planet.bin seed. Lists each basin by its great spring; water beside lower dry ground must be 0. */
public class Geysers {
    public static void main(String[] a) throws Exception {
        PlanetData d = PlanetData.load(Path.of(a[0]));
        d.format = 170;
        Terrain t = new Terrain(d, Long.parseLong(a[1]), 1, 1, 2);
        int no = Terrain.Column.NO_WATER, basins = 0, spills = 0;
        var ox = Terrain.class.getDeclaredField("originX"); ox.setAccessible(true);
        var oy = Terrain.class.getDeclaredField("originY"); oy.setAccessible(true);
        for (Volcano v : d.volcanoes) {
            if (!v.supervolcano()) continue;
            int r = (int) v.superBlocks() + 16, n = 2 * r, x0 = (int) ((v.u() - (int) ox.get(t)) * 32) - r, z0 = (int) ((v.v() - (int) oy.get(t)) * 32) - r;
            Terrain.Column[] c = t.relaxedColumns(x0, z0, n, n);
            List<int[]> found = new ArrayList<>();
            for (int z = 1; z < n - 1; z++)
                for (int x = 1; x < n - 1; x++) {
                    int i = x + z * n;
                    if (c[i].cover().ordinal() < Terrain.Cover.GEYSERITE.ordinal() || c[i].water() == no) continue;
                    if (c[i].cover() == Terrain.Cover.VENT && c[i].water() - c[i].ground() > 5) {
                        int px = x0 + x, pz = z0 + z;
                        if (found.stream().noneMatch(f -> Math.hypot(f[0] - px, f[1] - pz) < 50)) found.add(new int[]{px, pz, c[i].water()});
                    }
                    for (int k : new int[]{1, -1, n, -n}) if (c[i + k].water() == no && Math.max(c[i + k].ground(), c[i + k].ice()) < c[i].water()) spills++;
                }
            for (int[] f : found) System.out.println("great spring at x " + f[0] + " z " + f[1] + ", water y " + f[2]);
            basins += found.size();
        }
        System.out.println(basins + " basins, spills " + spills);
        System.exit(0);
    }
}
