import com.realtectonics.sim.*;
// jshell -R-Xmx3g -R-Dplanet=planet.bin -R-Dseed=777 -R-Drw=2 --class-path build/classes/java/main tools/spurs.jsh
// Format 150 at every river junction: columns worn down, water edges over dry ground (new must be 0), 8+ block steps, before and after.
var d = PlanetData.load(java.nio.file.Path.of(System.getProperty("planet"))); long seed = Long.getLong("seed"); float rw = Float.parseFloat(System.getProperty("rw"));
var up = new int[d.w * d.h]; for (int g = 0; g < up.length; g++) if (d.receiver[g] >= 0 && d.metres[g] > 30 && d.flow[g] > 80) up[d.receiver[g]]++;
var js = new ArrayList<Integer>(); for (int g = 0; g < up.length; g++) if (up[g] >= 2 && d.metres[g] > 30) js.add(g); Collections.shuffle(js, new Random(2)); var some = js.subList(0, Math.min(250, js.size())); System.out.println(js.size() + " junctions");
d.format = 149; var a = new Terrain(d, seed, 1, 1, rw); d.format = 150; var b = new Terrain(d, seed, 1, 1, rw);
int n = 128, N = Terrain.Column.NO_WATER; long[] r = new long[12]; var at = new ArrayList<String>(); long ta = 0, tb = 0;
for (int g : some) { int[] p = b.blockOf(g); int X = p[0] - 64, Z = p[1] - 64; var A = new Terrain.Column[n * n]; var B = new Terrain.Column[n * n];
  long s = System.nanoTime(); java.util.stream.IntStream.range(0, n * n).parallel().forEach(i -> A[i] = a.column(X + i % n, Z + i / n)); long m = System.nanoTime(); java.util.stream.IntStream.range(0, n * n).parallel().forEach(i -> B[i] = b.column(X + i % n, Z + i / n)); ta += m - s; tb += System.nanoTime() - m;
  for (int j = 1; j < n - 1; j++) for (int i = 1; i < n - 1; i++) { int o = i + j * n; int df = A[o].ground() - B[o].ground(); r[0]++; if (df != 0) { r[1]++; r[2] = Math.max(r[2], df); if (df < 0) r[3]++; } if (A[o].water() != B[o].water()) r[4]++;
    for (int k : new int[]{1, -1, n, -n}) for (int f = 0; f < 2; f++) { var C = f == 0 ? A : B; var c = C[o]; var q = C[o + k];
      if (c.water() != N && c.water() >= 63 && q.water() == N && c.water() - Math.max(q.ground(), q.ice()) > 0) { r[5 + f]++; if (f == 1 && c.water() - Math.max(q.ground(), q.ice()) > 0 && !(A[o].water() - Math.max(A[o + k].ground(), A[o + k].ice()) > 0)) { r[9]++; if (at.size() < 5) at.add((X + i) + " " + (Z + j)); } }
      if (Math.abs(c.ground() - q.ground()) >= 8 && c.water() == N && q.water() == N) r[7 + f]++; } } }
System.out.printf("cols %d changed %d (%.2f%%), deepest %d, raised %d, water changed %d; dry spill edges %d -> %d (new %d %s); dry steps of 8+ %d -> %d; time %.1f -> %.1f s%n", r[0], r[1], 100.0 * r[1] / r[0], r[2], r[3], r[4], r[5], r[6], r[9], at, r[7], r[8], ta / 1e9, tb / 1e9);
/exit
