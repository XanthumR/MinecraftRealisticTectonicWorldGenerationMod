// Which rivers entering a lake reach its water without a dry gap (format 157): java -cp build/classes/java/main tools/RiverMouths.java planet.bin seed zoom format...
// Floods from the river's water at its last cell before the lake over wet columns; joined if it meets water well inside the lake. Also counts water edges over lower dry ground there.
import com.realtectonics.sim.*; import java.util.*; import java.util.stream.*;
class RiverMouths {
    static Object get(Terrain t, String n) throws Exception { var f = Terrain.class.getDeclaredField(n); f.setAccessible(true); return f.get(t); }
    public static void main(String[] a) throws Exception {
        var d = PlanetData.load(java.nio.file.Path.of(a[0])); int zoom = Integer.parseInt(a[2]), w = d.w, N = 256 * zoom;
        for (int k = 3; k < a.length; k++) {
            d.format = Integer.parseInt(a[k]); var t = new Terrain(d, Long.parseLong(a[1]), 1, zoom, 2);
            float[] ly = (float[]) get(t, "lakeY"), lk = (float[]) get(t, "lakes"); int n = 0, cut = 0, spill = 0; var where = new ArrayList<String>();
            for (int c = 0; c < d.metres.length; c++) {
                int r = d.receiver[c]; if (r < 0 || d.metres[c] < 0 || d.flow[c] <= 60 || d.ice[c] != 0 || !Float.isNaN(ly[c]) || Float.isNaN(ly[r])) continue;
                int q = r, steps = 0; while (lk[q] <= 0.6f && steps++ < 4 && d.receiver[q] >= 0 && !Float.isNaN(ly[d.receiver[q]])) q = d.receiver[q];
                if (lk[q] <= 0.6f) continue; // a lake too small to have a middle
                int[] from = t.blockOf(c), to = t.blockOf(q); if (Math.abs(from[0] - to[0]) > N || Math.abs(from[1] - to[1]) > N) continue; // across the seam
                int x0 = (from[0] + to[0]) / 2 - N / 2, z0 = (from[1] + to[1]) / 2 - N / 2; int[] g = new int[N * N], wa = new int[N * N];
                IntStream.range(0, N * N).parallel().forEach(i -> { var col = t.column(x0 + i % N, z0 + i / N); g[i] = Math.max(col.ground(), col.ice()); wa[i] = col.water() >= col.ground() ? col.water() : Integer.MIN_VALUE; });
                boolean[] seen = new boolean[N * N]; var todo = new ArrayDeque<Integer>(); int R = 20 * zoom, fx = from[0] - x0, fz = from[1] - z0;
                for (int z = -R; z <= R; z++) for (int x = -R; x <= R; x++) { int i = (fz + z) * N + fx + x; if (fz + z >= 0 && fz + z < N && fx + x >= 0 && fx + x < N && wa[i] > Integer.MIN_VALUE) { seen[i] = true; todo.add(i); } }
                if (todo.isEmpty()) continue;
                n++; boolean met = false; int tx = to[0] - x0, tz = to[1] - z0;
                while (!todo.isEmpty()) { int i = todo.poll(), x = i % N, z = i / N; if (Math.abs(x - tx) <= 8 * zoom && Math.abs(z - tz) <= 8 * zoom) { met = true; break; }
                    for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) { int X = x + o[0], Z = z + o[1], j = Z * N + X; if (X >= 0 && Z >= 0 && X < N && Z < N && !seen[j] && wa[j] > Integer.MIN_VALUE) { seen[j] = true; todo.add(j); } } }
                for (int i = 0; i < N * N; i++) if (wa[i] >= Terrain.SEA_Y) for (int j : new int[]{i % N > 0 ? i - 1 : i, i % N < N - 1 ? i + 1 : i, i >= N ? i - N : i, i < N * N - N ? i + N : i}) if (wa[j] == Integer.MIN_VALUE && g[j] < wa[i] - 1) spill++;
                if (!met) { cut++; where.add(to[0] + " " + to[1] + " flow " + (int) d.flow[c]); }
            }
            System.out.println("format " + d.format + ": rivers entering lakes " + n + ", cut off from the lake's water " + cut + ", water over lower dry ground beside " + spill + " edges; cut off at " + where);
        }
    }
}
