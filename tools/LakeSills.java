import com.realtectonics.sim.*; import java.lang.reflect.*; import java.nio.file.*; import java.util.*; import java.util.stream.*;
/**
 * Bare walls of lake water: planet.bin seed format... At every lake outlet (a lake cell draining to one without a lake)
 * whose river lies 4+ blocks lower, water columns with 4+ blocks of water standing open over a lower neighbour (no rock
 * behind it), and the depths of the lakes there (all lake columns sampled).
 */
public class LakeSills {
    public static void main(String[] a) throws Exception {
        PlanetData d = PlanetData.load(Path.of(a[0]));
        for (int k = 2; k < a.length; k++) {
            d.format = Integer.parseInt(a[k]);
            Terrain t = new Terrain(d, Long.parseLong(a[1]), 1, 1, 2);
            Field f = Terrain.class.getDeclaredField("lakeY"), l = Terrain.class.getDeclaredField("riverLevel");
            f.setAccessible(true); l.setAccessible(true);
            float[] ly = (float[]) f.get(t), level = (float[]) l.get(t);
            List<Integer> outlets = IntStream.range(0, ly.length).filter(g -> !Float.isNaN(ly[g]) && ly[g] > 63 && d.receiver[g] >= 0 && Float.isNaN(ly[d.receiver[g]]) && level[d.receiver[g]] < ly[g] - 4).boxed().toList();
            int n = 96; // blocks round each outlet
            record Spot(int bare, int tallest, int x, int z, int[] depths) {}
            List<Spot> spots = outlets.parallelStream().map(g -> {
                int[] b = t.blockOf(g); var c = new Terrain.Column[n * n]; int bare = 0, tallest = 0; List<Integer> deep = new ArrayList<>();
                for (int i = 0; i < n * n; i++) c[i] = t.column(b[0] + i % n - n / 2, b[1] + i / n - n / 2);
                for (int z = 1; z < n - 1; z++) for (int x = 1; x < n - 1; x++) {
                    var q = c[x + z * n];
                    if (q.water() == Terrain.Column.NO_WATER || q.water() < q.ground() || Math.abs(q.water() - ly[g]) > 1) continue;
                    deep.add(q.water() - q.ground());
                    int open = 0;
                    for (int o : new int[]{-1, 1, -n, n}) { var p = c[x + z * n + o]; open = Math.max(open, q.water() - Math.max(q.ground(), Math.max(p.ground(), Math.max(p.water(), p.ice())))); }
                    if (open >= 4) { bare++; tallest = Math.max(tallest, open); }
                }
                return new Spot(bare, tallest, b[0], b[1], deep.stream().mapToInt(i -> i).toArray());
            }).toList();
            int[] all = spots.stream().flatMapToInt(s -> Arrays.stream(s.depths)).sorted().toArray();
            System.out.printf("%s format %d: %d outlets, %d with a bare wall of water, %d columns, tallest %d; depth median %d, p90 %d, max %d%n", Path.of(a[0]).getFileName(), d.format, outlets.size(),
                    spots.stream().filter(s -> s.bare > 0).count(), spots.stream().mapToInt(Spot::bare).sum(), spots.stream().mapToInt(Spot::tallest).max().orElse(0),
                    all[all.length / 2], all[all.length * 9 / 10], all[all.length - 1]);
            spots.stream().sorted(Comparator.comparingInt(s -> -s.bare)).limit(3).filter(s -> s.bare > 0).forEach(s -> System.out.printf("   %d %d: %d columns, up to %d%n", s.x, s.z, s.bare, s.tallest));
        }
    }
}
