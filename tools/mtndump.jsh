import com.realtectonics.sim.*;
// The game's ground (relaxedColumn) on an -Dn x -Dn block square round -Dcx -Dcz, as out/<name>.f32 (row-major, little-endian
// block heights), for tools/mtnstats.py. Same -Dplanet -Dseed -Dzoom -Dms -Drw -Dfmt as uview3d.jsh.
var d = PlanetData.load(java.nio.file.Path.of(System.getProperty("planet")));
d.format = Integer.getInteger("fmt", d.format);
var t = new Terrain(d, Long.getLong("seed", 777), Float.parseFloat(System.getProperty("ms", "1")), Integer.getInteger("zoom", 1), Float.parseFloat(System.getProperty("rw", "2")));
int cx = Integer.getInteger("cx"), cz = Integer.getInteger("cz"), n = Integer.getInteger("n", 224);
for (int z = cz - n / 2; z < cz + n / 2 + 256; z += 256) for (int x = cx - n / 2; x < cx + n / 2 + 256; x += 256) t.relaxedColumn(Math.min(x, cx + n / 2 - 1), Math.min(z, cz + n / 2 - 1));
float[] h = new float[n * n];
var pool = java.util.concurrent.Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors());
for (int zz = 0; zz < n; zz++) { int z = zz; pool.submit(() -> { for (int x = 0; x < n; x++) h[x + z * n] = t.relaxedColumn(cx + x - n / 2, cz + z - n / 2).ground(); }); }
pool.shutdown(); pool.awaitTermination(1, java.util.concurrent.TimeUnit.HOURS);
var buf = java.nio.ByteBuffer.allocate(n * n * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN);
for (float f : h) buf.putFloat(f);
java.nio.file.Files.write(java.nio.file.Path.of("out/" + System.getProperty("name", "mtn") + ".f32"), buf.array());
/exit
