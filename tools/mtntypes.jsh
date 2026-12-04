import com.realtectonics.sim.*;
// One spot of each mountain type on a planet, its ground dumped as out/type_<name>.f32 (-Dn x -Dn blocks, relaxedColumn)
// for tools/mtncompare.py to set beside its real twin. -Dplanet -Dseed -Dzoom (-Dms -Drw as uview3d.jsh), -Dtypes=a,b only those, -Dtag appended to the file names. Types: young
// (highest collision-belt cell), arc (the arc volcano standing highest over the ground 150 blocks round), old (a collision belt cell at 800-1,500 m with the most
// relief round it, 10+ cells from any belt over 2,500 m), fault (the tallest tilted fault block, Terrain.tiltBlock),
// dome (the tallest dome), plateau (dry basin rock 5x5 cells round, 900-2,200 m, under 500 mm, with the most relief: a stepped plateau's edge).
var d = PlanetData.load(java.nio.file.Path.of(System.getProperty("planet"))); d.format = Integer.getInteger("fmt", d.format); // -Dfmt: build as that format
var t = new Terrain(d, Long.getLong("seed", 777), Float.parseFloat(System.getProperty("ms", "1")), Integer.getInteger("zoom", 1), Float.parseFloat(System.getProperty("rw", "2")));
int W = d.w, H = d.h, n = Integer.getInteger("n", 224);
java.util.function.IntUnaryOperator relief = c -> { float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
  for (int dy = -2; dy <= 2; dy++) for (int dx = -2; dx <= 2; dx++) { int y = c / W + dy; if (y < 0 || y >= H) continue; float m = d.metres[Math.floorMod(c % W + dx, W) + y * W]; lo = Math.min(lo, m); hi = Math.max(hi, m); }
  return (int) (hi - lo); };
int young = -1, old = -1, fault = -1, plateau = -1; float best;
best = 0; for (int c = 0; c < W * H; c++) if (d.rock[c] == Rock.OROGEN.ordinal() && d.metres[c] > best) { best = d.metres[c]; young = c; }
var tall = new java.util.ArrayList<Integer>(); for (int c = 0; c < W * H; c++) if (d.rock[c] == Rock.OROGEN.ordinal() && d.metres[c] > 2500) tall.add(c);
best = 0; for (int c = 0; c < W * H; c++) { if (d.rock[c] != Rock.OROGEN.ordinal() || d.metres[c] < 800 || d.metres[c] > 1500 || relief.applyAsInt(c) <= best) continue;
  boolean near = false; for (int e : tall) { int dx = Math.abs(e % W - c % W); dx = Math.min(dx, W - dx); if (dx < 10 && Math.abs(e / W - c / W) < 10) { near = true; break; } }
  if (!near) { best = relief.applyAsInt(c); old = c; } }
var tilt = Terrain.class.getDeclaredMethod("tiltBlock", double.class, double.class, double.class, double.class, float.class); tilt.setAccessible(true);
var wu = Terrain.class.getDeclaredMethod("warpU", double.class, double.class); wu.setAccessible(true); var wv = Terrain.class.getDeclaredMethod("warpV", double.class, double.class); wv.setAccessible(true);
best = 0; for (int c = 0; c < W * H; c++) { if (d.metres[c] <= 0 || d.backArc[c] > 0.05f) continue; int[] o = t.blockOf(c); double x = (o[0] + 16 * t.zoom) / (double) t.zoom, z = (o[1] + 16 * t.zoom) / (double) t.zoom; // unzoomed, as Terrain's own
  float up = (float) tilt.invoke(t, x, z, wu.invoke(t, x, z), wv.invoke(t, x, z), (float) (Terrain.SEA_Y + 40)); if (up > best) { best = up; fault = c; } }
System.out.println("tallest tilted block " + best + " blocks");
java.util.function.IntPredicate allBasin = c -> { for (int dy = -2; dy <= 2; dy++) for (int dx = -2; dx <= 2; dx++) { int y = c / W + dy; if (y < 0 || y >= H) return false; int k = Math.floorMod(c % W + dx, W) + y * W; if (d.rock[k] != Rock.BASIN.ordinal() || d.metres[k] <= 0) return false; } return true; };
best = 0; for (int c = 0; c < W * H; c++) if (d.metres[c] >= 900 && d.metres[c] <= 2200 && d.precipitation[c] < 500 && relief.applyAsInt(c) > best && allBasin.test(c)) { best = relief.applyAsInt(c); plateau = c; } // dry basin rock all round: format 117's stepped plateaus
int bpc = Terrain.BLOCKS_PER_CELL * t.zoom; // the arc volcano standing highest over its surroundings, as the terrain built it
java.util.function.ToIntFunction<Volcano> vx = v -> t.blockOf((int) Math.floor(v.u()) % W)[0] + (int) ((v.u() - Math.floor(v.u())) * bpc), vz = v -> t.blockOf((int) Math.floor(v.v()) * W)[1] + (int) ((v.v() - Math.floor(v.v())) * bpc);
Volcano arcV = d.volcanoes.stream().filter(v -> !v.hotspot() && !v.gone()).max(java.util.Comparator.comparingDouble(v -> { int x = vx.applyAsInt(v), z = vz.applyAsInt(v); return t.column(x, z).ground() - (t.column(x + 150, z).ground() + t.column(x - 150, z).ground() + t.column(x, z + 150).ground() + t.column(x, z - 150).ground()) / 4.0; })).orElse(null);
Dome dome = d.domes.stream().max(java.util.Comparator.comparingDouble(Dome::metres)).orElse(null);
int arc = arcV == null ? -1 : Math.round(arcV.u()) % W + Math.round(arcV.v()) * W, dm = dome == null ? -1 : Math.round(dome.u()) % W + Math.round(dome.v()) * W;
String[] names = {"young", "arc", "old", "fault", "dome", "plateau"}; int[] cells = {young, arc, old, fault, dm, plateau};
for (int k = 0; k < names.length; k++) {
  if (cells[k] < 0) { System.out.println(names[k] + ": none on this planet"); continue; }
  if (!java.util.Arrays.asList(System.getProperty("types", String.join(",", names)).split(",")).contains(names[k])) continue; // -Dtypes=old,young: only those
  int[] o = t.blockOf(cells[k]); int cx = k == 1 ? vx.applyAsInt(arcV) : o[0] + 16 * t.zoom, cz = k == 1 ? vz.applyAsInt(arcV) : o[1] + 16 * t.zoom;
  for (int z = cz - n / 2; z < cz + n / 2 + 256; z += 256) for (int x = cx - n / 2; x < cx + n / 2 + 256; x += 256) t.relaxedColumn(Math.min(x, cx + n / 2 - 1), Math.min(z, cz + n / 2 - 1));
  float[] h = new float[n * n];
  var pool = java.util.concurrent.Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors());
  for (int zz = 0; zz < n; zz++) { int z = zz; pool.submit(() -> { for (int x = 0; x < n; x++) h[x + z * n] = t.relaxedColumn(cx + x - n / 2, cz + z - n / 2).ground(); }); }
  pool.shutdown(); pool.awaitTermination(1, java.util.concurrent.TimeUnit.HOURS);
  var buf = java.nio.ByteBuffer.allocate(n * n * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN); for (float f : h) buf.putFloat(f);
  java.nio.file.Files.write(java.nio.file.Path.of("out/type_" + names[k] + System.getProperty("tag", "") + ".f32"), buf.array());
  System.out.println(names[k] + " at x " + cx + " z " + cz + ", cell " + (int) d.metres[cells[k]] + " m");
}
/exit
