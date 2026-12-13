package com.realtectonics.mod.client;

import com.realtectonics.mod.RealTectonics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;

/**
 * An eruption column's ash: vanilla's big smoke puffs, near-black, 3-7 blocks and swelling as they rise. Each rises fast
 * out of the crater, slows and spreads as it climbs, and lasts 15-25 s, so the column stands 100+ blocks high and
 * billows out at the top. The server only says where; the speed and look are set here.
 */
@EventBusSubscriber(modid = RealTectonics.MODID, value = Dist.CLIENT)
public final class AshCloud extends TextureSheetParticle {
    private final float grow;

    private AshCloud(ClientLevel level, double x, double y, double z) {
        super(level, x, y, z);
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
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @SubscribeEvent
    static void register(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(RealTectonics.ASH_CLOUD.get(), sprites -> (ParticleProvider<SimpleParticleType>)
                (type, level, x, y, z, vx, vy, vz) -> {
                    AshCloud p = new AshCloud(level, x, y, z);
                    p.pickSprite(sprites);
                    return p;
                });
    }
}
