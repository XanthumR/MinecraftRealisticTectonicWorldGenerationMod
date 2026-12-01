import com.realtectonics.sim.*;
// The Temperature and Rainfall settings (PlanetSettings.warmer, rain): seed 777 Medium made at each "-Dv=warmer:rain;..."
// pair, the land's biome shares printed and a biome map each in out/climate_<warmer>_<rain>.png (one pixel a cell).
long seed = Long.getLong("seed", 777);
for (String pair : System.getProperty("v", "0:1;-5:1;5:1;0:0.5;0:2").split(";")) {
  float warmer = Float.parseFloat(pair.split(":")[0]), rain = Float.parseFloat(pair.split(":")[1]);
  var s = PlanetSettings.DEFAULT.withWarmer(warmer).withRain(rain);
  var d = PlanetData.generate(seed, s, x -> {});
  var t = new Terrain(d, seed, 1, 1, 2);
  int W = d.w, H = d.h, land = 0; var count = new java.util.EnumMap<Biome, Integer>(Biome.class);
  var img = new java.awt.image.BufferedImage(W, H, 1);
  for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
    int[] o = t.blockOf(x + y * W); var c = t.column(o[0] + 16, o[1] + 16);
    img.setRGB(x, y, c.biome().color);
    if (d.metres[x + y * W] <= 0) continue;
    land++; count.merge(c.biome(), 1, Integer::sum);
  }
  javax.imageio.ImageIO.write(img, "png", new java.io.File("out/climate_" + pair.replace(':', '_') + ".png"));
  var sb = new StringBuilder("warmer " + warmer + " rain " + rain + ":");
  int fl = land; count.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(10).forEach(e -> sb.append(String.format(" %s %.0f%%", e.getKey(), 100.0 * e.getValue() / fl)));
  System.out.println(sb);
}
/exit
