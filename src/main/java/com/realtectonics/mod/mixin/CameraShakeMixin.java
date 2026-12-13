package com.realtectonics.mod.mixin;

import com.realtectonics.mod.Quake;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** The camera shakes with the ground in an eruption (Quake): yaw and pitch on uneven sines, so it judders instead of swaying. */
@Mixin(Camera.class)
abstract class CameraShakeMixin {
    @ModifyArg(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;setRotation(FF)V"), index = 0, require = 0) // never crash the game over a shake
    private float realtectonics$shakeYaw(float yaw) {
        double t = System.nanoTime() / 1e9;
        return yaw + Quake.now() * (float) (Math.sin(t * 31) + 0.5 * Math.sin(t * 73)) / 1.5f;
    }

    @ModifyArg(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;setRotation(FF)V"), index = 1, require = 0)
    private float realtectonics$shakePitch(float pitch) {
        double t = System.nanoTime() / 1e9;
        return pitch + Quake.now() * (float) (Math.sin(t * 37 + 1) + 0.5 * Math.sin(t * 89 + 2)) / 1.5f;
    }
}
