// The geologist's hammer (Terrain.landform) over seed 777: how often each landform is told, where to see one, and answers that contradict the column (must be 0).
// jshell -R-Xmx6g [-R-Dplanet=planet.bin] --class-path build/classes/java/main tools/hammer.jsh
import com.realtectonics.sim.*;
var d = System.getProperty("planet") == null ? PlanetData.generate(777, PlanetSettings.DEFAULT, p -> {}) : PlanetData.load(java.nio.file.Path.of(System.getProperty("planet")));
var t = new Terrain(d, 777, 1, 1, 2);
var WET = EnumSet.of(Landform.FJORD, Landform.LAKE, Landform.GLACIAL_LAKE, Landform.BASIN_LAKE, Landform.RIVER, Landform.MEANDER, Landform.BRAIDED_RIVER, Landform.SHELF, Landform.DEEP_SEA);
var DRY = EnumSet.range(Landform.SCREE, Landform.PLAIN); DRY.remove(Landform.MORAINE);
var count = new TreeMap<Landform, Integer>(); var at = new HashMap<Landform, String>(); var bad = new ArrayList<String>();
var spots = new ArrayList<int[]>(); var rnd = new Random(1);
for (int g = 0; spots.size() < 60; ) { g = rnd.nextInt(d.w * d.h); if (d.metres[g] > -400 && Math.abs(g / d.w - d.h / 2) < d.h * 0.45) spots.add(t.blockOf(g)); }
var vs = new ArrayList<>(d.volcanoes); Collections.shuffle(vs, rnd);
for (var v : vs.subList(0, 20)) spots.add(t.blockOf((int) v.u() + (int) v.v() * d.w));
for (var m : d.domes) spots.add(t.blockOf((int) m.u() + (int) m.v() * d.w));
// and where the rarer ones should be: 6 cells each of lakes in ice valleys, lakes and land in stretched crust, fast faults, big river mouths, volcanic arcs, dry mountain feet
java.util.function.IntPredicate land = g -> d.metres[g] > 30, lake = g -> !Float.isNaN(d.lakeMetres[g]);
var want = List.<java.util.function.IntPredicate>of(g -> lake.test(g) && d.ice[g] == 1, g -> lake.test(g) && d.backArc[g] > 0.3, g -> land.test(g) && d.backArc[g] > 0.5,
    g -> land.test(g) && Math.abs(d.faultSide[g]) < 0.5 && d.faultSlip[g] > 0.1, g -> land.test(g) == false && d.metres[g] >= 0 && d.flow[g] > 700 && d.receiver[g] >= 0 && d.metres[d.receiver[g]] < 0 && d.metres[d.receiver[g]] > -100,
    g -> land.test(g) && d.rock[g] == Rock.ARC.ordinal(), g -> land.test(g) && d.flow[g] > 60 && d.precipitation[g] < 350 && d.metres[g] < 700 && d.metres[g] > 100);
for (var p : want) { var in = java.util.stream.IntStream.range(d.w * 8, d.w * (d.h - 8)).filter(p).boxed().collect(java.util.stream.Collectors.toList()); Collections.shuffle(in, rnd); System.out.print(in.size() + " "); for (int g : in.subList(0, Math.min(6, in.size()))) spots.add(t.blockOf(g)); }
System.out.println("cells of each kind");
for (int[] s : spots) for (int i = 0; i < 2; i++) s[i] = Math.floorDiv(s[i], 256) * 256 + 128; // inside one rockfall tile each: 4x faster
long t0 = System.nanoTime();
for (int[] s : spots) for (int dz = -112; dz <= 112; dz += 16) for (int dx = -112; dx <= 112; dx += 16) {
    int x = s[0] + dx, z = s[1] + dz; var c = t.relaxedColumn(x, z); var f = t.landform(x, z);
    count.merge(f, 1, Integer::sum); at.putIfAbsent(f, x + " " + z + " (y " + c.ground() + ")");
    boolean wet = c.water() != Terrain.Column.NO_WATER;
    if (WET.contains(f) && !wet || DRY.contains(f) && wet || f == Landform.GLACIER && c.ice() == Terrain.Column.NO_WATER || f == Landform.LAVA_LAKE && c.lava() == Terrain.Column.NO_WATER) bad.add(f + " " + x + " " + z + " " + c);
}
int all = count.values().stream().mapToInt(i -> i).sum();
System.out.printf("%d spots, %.0f ms a 225-spot area%n", all, (System.nanoTime() - t0) / 1e6 / spots.size());
for (var f : Landform.values()) System.out.printf("%-18s %6.2f%%  %s%n", f, 100.0 * count.getOrDefault(f, 0) / all, at.getOrDefault(f, "none"));
System.out.println("contradictions " + bad.size()); bad.stream().limit(8).forEach(System.out::println);
int[] v0 = spots.get(3); long a = System.nanoTime(); Survey.explain(t, v0[0] + 5000, 60, v0[1]); System.out.printf("one cold look %.0f ms%n", (System.nanoTime() - a) / 1e6);
a = System.nanoTime(); Survey.explain(t, v0[0] + 5000, 60, v0[1]).forEach(System.out::println); System.out.printf("warm %.2f ms%n", (System.nanoTime() - a) / 1e6);
/exit
