package com.realtectonics.mod.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

/**
 * An eruption column's ash: vanilla's big smoke puffs, near-black, 3-7 blocks and swelling as they rise. Each rises fast
 * out of the crater, slows and spreads as it climbs, and lasts 15-25 s, so the column stands 100+ blocks high and
 * billows out at the top. The server only says where; the speed and look are set here.
 */
final class AshCloud extends SingleQuadParticle {
    private final float grow;

    AshCloud(ClientLevel level, double x, double y, double z, TextureAtlasSprite sprite) {
        super(level, x, y, z, sprite);
        hasPhysics = false; // ash rolls over the rim and the land, it never snags on blocks
        lifetime = 300 + random.nextInt(200);
        quadSize = 3 + 4 * random.nextFloat();
        grow = 0.01f + 0.015f * random.nextFloat();
        float shade = 0.08f + 0.14f * random.nextFloat(); // ash and soot: from black to dark grey
        setColor(shade, shade, shade * 0.95f);
        alpha = 0.95f;
        xd = (random.nextFloat() - 0.5f) * 0.06f;
        zd = (random.nextFloat() - 0.5f) * 0.06f;
        yd = 0.35 + 0.35 * random.nextFloat();
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        if (age++ >= lifetime || alpha <= 0) {
            remove();
            return;
        }
        yd *= 0.993;               // the column slows as it climbs and the cloud spreads out at the top
        xd *= 1.004;
        zd *= 1.004;
        quadSize += grow;
        if (age > lifetime - 80) alpha = Math.max(0, alpha - 0.012f);
        move(xd, yd, zd);
    }

    @Override
    protected Layer getLayer() {
        return Layer.TRANSLUCENT;
    }
}
