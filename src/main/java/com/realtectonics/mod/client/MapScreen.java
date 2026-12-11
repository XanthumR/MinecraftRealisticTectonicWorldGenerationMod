package com.realtectonics.mod.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.realtectonics.mod.MapTeleport;
import com.realtectonics.mod.RealTectonics;
import com.realtectonics.sim.Drift;
import com.realtectonics.sim.MapLayers;
import com.realtectonics.sim.PlanetData;
import com.realtectonics.sim.Terrain;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** The whole planet on one screen (M), with you on it. Scroll to zoom, drag to look around, shift-click to measure from a spot, C back to you, right-click to teleport, G for the next layer, R to replay the plates drifting. */
@EventBusSubscriber(modid = RealTectonics.MODID, value = Dist.CLIENT)
public final class MapScreen extends Screen {
    static final KeyMapping KEY = new KeyMapping("key.realtectonics.map", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_M, "key.categories.misc");
    private static final int MAX_ZOOM = 16;
    private static final String[] LAYERS = {"biome", "geology", "plates", "rain", "temperature", "ore deposits", "height"};
    private static final double REPLAY_SECONDS = 8; // the whole run, start to end
    private static final int ARROW_PIXELS = 40;    // arrow length of a plate moving one cell a step

    // The maps only change with the world, so their textures outlive the screen, one per LAYERS.
    private static Terrain texturesFor;
    private static final ResourceLocation[] textures = new ResourceLocation[LAYERS.length];
    private static int layer;
    private static float[][] centres; // of the plates, for their arrows

    private int zoom = 1;
    private double centreU = Double.NaN, centreV; // the cell in the middle of the view; NaN: wherever you are
    private int[] mark; // block x, z distances are measured from (shift-click), or null
    private View view; // as drawn last frame, so clicks land where the map showed
    private long replayStart = -1; // System.nanoTime() the replay began, or -1
    private int[][] replayColors;  // each Drift frame coloured, made on the first replay
    private ResourceLocation replayTexture;
    private int replayShown = -1;  // the blend step on the replay texture now

    /** The map rectangle on screen, and which cells of the planet it shows. */
    private record View(int x0, int y0, int mapW, int mapH, int left, int top, float scale, int w, double playerU, double playerV, int blocksPerCell,
                        double centreU, double centreV) {
        /** Screen x, y of block (bx, bz), on the copy of the planet nearest the player. */
        double[] screenOf(int[] b, LocalPlayer player) {
            double u = playerU + (b[0] - player.getX()) / blocksPerCell, v = playerV + (b[1] - player.getZ()) / blocksPerCell;
            return new double[]{x0 + ((u - left) % w + w) % w * scale, y0 + (v - top) * scale};
        }

        /** Blocks between two points across the ground, the short way round the planet. */
        long distance(int[] a, int[] b) {
            double span = (double) w * blocksPerCell, dx = ((b[0] - a[0]) % span + span * 1.5) % span - span / 2;
            return Math.round(Math.hypot(dx, b[1] - a[1]));
        }

        boolean onMap(double mx, double my) {
            return mx >= x0 && my >= y0 && mx < x0 + mapW && my < y0 + mapH;
        }

        /** Block x, z under a screen point, on the copy of the planet nearest the player; null off the map. */
        int[] blockAt(double mx, double my, LocalPlayer player) {
            if (!onMap(mx, my)) return null;
            double u = left + (mx - x0) / scale, v = top + (my - y0) / scale;
            double du = ((u - playerU) % w + w * 1.5) % w - w / 2.0; // the short way round the planet
            return new int[]{(int) Math.floor(player.getX() + du * blocksPerCell),
                    (int) Math.floor(player.getZ() + (v - playerV) * blocksPerCell)};
        }
    }

    @SubscribeEvent
    static void registerKey(RegisterKeyMappingsEvent event) {
        event.register(KEY);
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        while (KEY.consumeClick())
            if (mc.screen == null && mc.player != null) mc.setScreen(new MapScreen());
    }

    /** Uploads an RGB-per-pixel map as a texture, replacing (and freeing) the previous one. */
    static ResourceLocation upload(String name, int[] rgb, int w, int h, ResourceLocation previous) {
        NativeImage image = new NativeImage(w, h, false);
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int c = rgb[x + y * w];
                image.setPixelRGBA(x, y, 0xFF000000 | (c & 255) << 16 | (c & 0xFF00) | c >> 16 & 255); // NativeImage wants ABGR
            }
        Minecraft mc = Minecraft.getInstance();
        if (previous != null) mc.getTextureManager().release(previous);
        return mc.getTextureManager().register(name, new DynamicTexture(image));
    }

    private MapScreen() {
        super(Component.translatable("key.realtectonics.map"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (KEY.matches(keyCode, scanCode)) {
            onClose();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_G) {
            Terrain t = RealTectonics.terrainOrNull();
            layer = next(layer, t);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_C) {
            centreU = Double.NaN;
            mark = null;
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_R) {
            replayStart = replayStart < 0 ? System.nanoTime() : -1;
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int[] spot = button == 0 && hasShiftDown() && view != null && minecraft.player != null ? view.blockAt(mouseX, mouseY, minecraft.player) : null;
        if (spot != null) {
            mark = spot;
            return true;
        }
        int[] target = button == 1 && view != null && minecraft.player != null ? view.blockAt(mouseX, mouseY, minecraft.player) : null;
        if (target == null) return super.mouseClicked(mouseX, mouseY, button);
        PacketDistributor.sendToServer(new MapTeleport(target[0], target[1])); // the server checks permission and finds the surface
        onClose();
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button != 0 || view == null || zoom == 1) return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
        centreU -= dragX / view.scale; // the map follows the mouse
        centreV -= dragY / view.scale;
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int was = zoom;
        zoom = Math.clamp(scrollY > 0 ? zoom * 2L : zoom / 2, 1, MAX_ZOOM);
        if (view != null && view.onMap(mouseX, mouseY)) { // the spot under the cursor stays under it
            double u = view.left + (mouseX - view.x0) / view.scale, v = view.top + (mouseY - view.y0) / view.scale;
            centreU = u + (view.centreU - u) * was / zoom;
            centreV = v + (view.centreV - v) * was / zoom;
        }
        return true;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        Terrain t = RealTectonics.terrainOrNull();
        LocalPlayer player = minecraft.player;
        if (player == null || t == null || !minecraft.hasSingleplayerServer()) {
            // ponytail: multiplayer clients don't have the planet; send biomeColors() from the server if it's wanted there
            g.drawCenteredString(font, "The planet map works in single-player Tectonic Planet worlds.", width / 2, height / 2, 0xFFFFFF);
            return;
        }
        int w = t.data.w, h = t.data.h;
        if (texturesFor != t) { // a different world: drop the old maps
            for (int i = 0; i < textures.length; i++) {
                if (textures[i] != null) minecraft.getTextureManager().release(textures[i]);
                textures[i] = null;
            }
            texturesFor = t;
            centres = null;
        }
        if (textures[layer] == null) {
            int[] rgb = switch (layer) {
                case 2 -> MapLayers.plates(t.data);
                case 3 -> MapLayers.rain(t.data);
                case 4 -> MapLayers.temperature(t.data);
                case 6 -> MapLayers.height(t.data);
                case 5 -> t.depositCells() == null ? t.mapColors(false) : t.depositColors(); // format 92
                default -> t.mapColors(layer == 1);
            };
            textures[layer] = upload("realtectonics_planet_map_" + layer, rgb, w, h, null);
        }
        ResourceLocation texture = textures[layer];
        if (replayStart >= 0 && replay(g, t.data)) return;

        int mapW = Math.min(width - 20, (height - 56) * 2), mapH = mapW / 2, x0 = (width - mapW) / 2, y0 = 22;
        double[] p = t.mapPosition(player.getX(), player.getZ());
        int viewW = w / zoom, viewH = h / zoom;
        if (Double.isNaN(centreU)) { centreU = p[0]; centreV = p[1]; }
        centreU = Math.floorMod(Math.round(centreU), w) + centreU - Math.round(centreU); // the planet wraps east-west...
        centreV = Math.clamp(centreV, viewH / 2.0, h - viewH / 2.0);                      // ...but not past the poles
        int left = zoom == 1 ? 0 : Math.floorMod((int) Math.round(centreU - viewW / 2.0), w);
        int top = zoom == 1 ? 0 : (int) Math.round(centreV - viewH / 2.0);
        float scale = mapW / (float) viewW;
        view = new View(x0, y0, mapW, mapH, left, top, scale, w, p[0], p[1], t.blocksPerCell, left + viewW / 2.0, top + viewH / 2.0); // the middle as drawn
        // The planet wraps east-west, so a view across the 180° seam is drawn in two pieces.
        int firstW = Math.min(viewW, w - left), firstPx = Math.round(firstW * scale);
        g.blit(texture, x0, y0, firstPx, mapH, left, top, firstW, viewH, w, h);
        if (firstW < viewW) g.blit(texture, x0 + firstPx, y0, mapW - firstPx, mapH, 0, top, viewW - firstW, viewH, w, h);

        // You: a red dot, with a white tick pointing where you face.
        double du = ((p[0] - left) % w + w) % w;
        int px = x0 + (int) (du * scale), py = y0 + (int) ((p[1] - top) * scale);
        if (du < viewW && p[1] >= top && p[1] < top + viewH) { // off the view once you look elsewhere
        double yaw = Math.toRadians(player.getYRot()), dx = -Math.sin(yaw), dz = Math.cos(yaw);
        for (int i = 4; i <= 9; i++) {
            int tx = px + (int) Math.round(dx * i), ty = py + (int) Math.round(dz * i);
            g.fill(tx - 1, ty - 1, tx + 1, ty + 1, 0xFFFFFFFF);
        }
        g.fill(px - 3, py - 3, px + 4, py + 4, 0xFFFFFFFF);
        g.fill(px - 2, py - 2, px + 3, py + 3, 0xFFE02020);
        }
        if (layer == 2) { // each plate's motion: an arrow from its middle, a dot at the head
            float[][] centres = MapLayers.plateCentres(t.data);
            for (int i = 0; i < centres.length; i++) {
                if (Float.isNaN(centres[i][0]) || centres[i][1] < top || centres[i][1] >= top + viewH) continue;
                double cu = ((centres[i][0] - left) % w + w) % w;
                if (cu >= viewW) continue;
                int ax = x0 + (int) (cu * scale), ay = y0 + (int) ((centres[i][1] - top) * scale), len = Math.round(ARROW_PIXELS * (float) Math.hypot(t.data.plateVx[i], t.data.plateVy[i]));
                double ux = t.data.plateVx[i], uy = t.data.plateVy[i], n = Math.max(1e-9, Math.hypot(ux, uy));
                for (int k = 0; k <= len; k++) {
                    int tx = ax + (int) Math.round(ux / n * k), ty = ay + (int) Math.round(uy / n * k);
                    g.fill(tx - 1, ty - 1, tx + 1, ty + 1, 0xFF101010);
                }
                g.fill(ax - 2, ay - 2, ax + 2, ay + 2, 0xFF101010);
                int hx = ax + (int) Math.round(ux / n * len), hy = ay + (int) Math.round(uy / n * len);
                g.fill(hx - 3, hy - 3, hx + 3, hy + 3, 0xFFFFE040);
            }
        }

        double lat = t.latitude(player.getZ()), lon = t.longitude(player.getX());
        g.drawCenteredString(font, title, width / 2, 8, 0xFFFFFF);
        int bx = (int) player.getX(), bz = (int) player.getZ(), cell = Math.floorMod((int) p[0], w) + Math.clamp((int) p[1], 0, h - 1) * w;
        String here = switch (layer) {
            case 1 -> t.column(bx, bz).rock().toString();
            case 2 -> "plate " + (t.data.plate[cell] & 255);
            case 3 -> Math.round(t.data.precipitation[cell]) + " mm/yr";
            case 4 -> String.format("%.1f °C", t.data.temperature[cell]);
            case 6 -> { int y = t.column(bx, bz).ground(); yield String.format("y %d (%,.0f m)", y, t.toMetres(y)); }
            case 5 -> t.depositCells() == null || t.depositCells()[cell] < 0 ? "no deposit" : com.realtectonics.sim.Deposits.Kind.values()[t.depositCells()[cell]].name().toLowerCase(java.util.Locale.ROOT);
            default -> t.biomeAt(bx, bz).toString();
        };
        g.drawCenteredString(font, String.format("%.2f°%s %.2f°%s  |  %s  |  zoom x%d (scroll, drag, C: you)  |  G: %s map  |  R: replay drift  |  M to close",
                Math.abs(lat), lat >= 0 ? "N" : "S", Math.abs(lon), lon >= 0 ? "E" : "W", here, zoom,
                LAYERS[next(layer, t)]), width / 2, y0 + mapH + 6, 0xFFFFFF);
        int[] hover = view.blockAt(mouseX, mouseY, player);
        if (mark != null) { // the measuring line: dots from the mark to the cursor, a square on the mark
            double[] m = view.screenOf(mark, player);
            int steps = hover == null ? 0 : (int) (Math.hypot(mouseX - m[0], mouseY - m[1]) / 4);
            for (int i = 0; i <= steps; i++) {
                int lx = (int) (m[0] + (mouseX - m[0]) * i / Math.max(1, steps)), ly = (int) (m[1] + (mouseY - m[1]) * i / Math.max(1, steps));
                if (view.onMap(lx, ly)) g.fill(lx - 1, ly - 1, lx + 1, ly + 1, 0xFFFFFFFF);
            }
            if (view.onMap(m[0], m[1])) g.fill((int) m[0] - 3, (int) m[1] - 3, (int) m[0] + 3, (int) m[1] + 3, 0xFFFFE040);
        }
        if (hover != null) {
            int hy = t.coarseColumn(hover[0], hover[1]).ground(); // the ground under the cursor without Large/Huge's fine valley regions: column() built one per new spot, ~0.9 s a frame while the mouse moved
            g.drawCenteredString(font, String.format("x %d, z %d, y %d (%,.0f m)%s  |  right-click to teleport, shift-click to measure", hover[0], hover[1], hy, t.toMetres(hy),
                    mark == null ? "" : String.format("  |  %,d blocks from the mark", view.distance(mark, hover))), width / 2, y0 + mapH + 18, 0xAAAAAA);
        }
    }

    /** The layer after l that this world has: no plates saved before format 64, no deposits before 92. */
    private static int next(int l, Terrain t) {
        do l = (l + 1) % LAYERS.length;
        while (l == 2 && t != null && t.data.format < 64 || l == 5 && t != null && !t.deposits);
        return l;
    }

    /** The plates drifting, frame by frame and blended between, over the whole map; false once it has run its course. */
    private boolean replay(GuiGraphics g, PlanetData d) {
        int mapW = Math.min(width - 20, (height - 56) * 2), mapH = mapW / 2, x0 = (width - mapW) / 2, y0 = 22;
        if (d.drift.isEmpty()) {
            if ((System.nanoTime() - replayStart) / 1e9 > 2) {
                replayStart = -1;
                return false;
            }
            g.drawCenteredString(font, "This world has no drift recorded (made before it was saved, or Earth).", width / 2, y0 + mapH / 2, 0xFFFFFF);
            return true;
        }
        double at = (System.nanoTime() - replayStart) / 1e9 / REPLAY_SECONDS;
        if (at > 1.15) { // hold the last frame a moment, then back to the map
            replayStart = -1;
            return false;
        }
        if (replayColors == null) replayColors = d.drift.stream().map(Drift::colors).toArray(int[][]::new);
        Drift first = d.drift.getFirst();
        double f = Math.min(1, at) * (replayColors.length - 1);
        int k = Math.min((int) f, replayColors.length - 2), step = (int) Math.round(f * 8); // 8 blends between frames
        if (step != replayShown) {
            float b = (float) (f - k);
            int[] a = replayColors[k], c = replayColors[k + 1], rgb = new int[a.length];
            for (int i = 0; i < a.length; i++) {
                int r = Math.round((a[i] >> 16 & 255) * (1 - b) + (c[i] >> 16 & 255) * b), gr = Math.round((a[i] >> 8 & 255) * (1 - b) + (c[i] >> 8 & 255) * b);
                rgb[i] = r << 16 | gr << 8 | Math.round((a[i] & 255) * (1 - b) + (c[i] & 255) * b);
            }
            replayTexture = upload("realtectonics_planet_replay", rgb, first.w(), first.h(), replayTexture);
            replayShown = step;
        }
        g.blit(replayTexture, x0, y0, mapW, mapH, 0, 0, first.w(), first.h(), first.w(), first.h());
        g.drawCenteredString(font, title, width / 2, 8, 0xFFFFFF);
        g.drawCenteredString(font, String.format("The plates drifting: %d%% of the run  |  R to stop", Math.round(Math.min(1, at) * 100)), width / 2, y0 + mapH + 6, 0xFFFFFF);
        return true;
    }

    @Override
    public void removed() {
        if (replayTexture != null) minecraft.getTextureManager().release(replayTexture);
    }
}
