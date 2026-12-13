package com.realtectonics.mod.client;

import com.realtectonics.mod.Quake;
import com.realtectonics.mod.RealTectonics;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ViewportEvent;

/** The camera shakes with the ground in an eruption: yaw, pitch and roll on uneven sines, so it judders instead of swaying. */
@EventBusSubscriber(modid = RealTectonics.MODID, value = Dist.CLIENT)
public final class Shake {
    private Shake() {}

    @SubscribeEvent
    static void onCamera(ViewportEvent.ComputeCameraAngles event) {
        float s = Quake.now();
        if (s <= 0) return;
        double t = System.nanoTime() / 1e9;
        event.setYaw(event.getYaw() + s * (float) (Math.sin(t * 31) + 0.5 * Math.sin(t * 73)) / 1.5f);
        event.setPitch(event.getPitch() + s * (float) (Math.sin(t * 37 + 1) + 0.5 * Math.sin(t * 89 + 2)) / 1.5f);
        event.setRoll(event.getRoll() + 0.6f * s * (float) Math.sin(t * 23 + 3));
    }
}
