package com.realtectonics.mod;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * The ground shakes: the server tells a player's game how hard (degrees of camera swing) and for how long. The client's
 * camera reads `strength()` each frame (client/Shake); kept here, free of client classes, so dedicated servers load it.
 */
public record Quake(float strength, int ticks) implements CustomPacketPayload {
    public static final Type<Quake> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(RealTectonics.MODID, "quake"));
    static final StreamCodec<RegistryFriendlyByteBuf, Quake> CODEC =
            StreamCodec.composite(ByteBufCodecs.FLOAT, Quake::strength, ByteBufCodecs.VAR_INT, Quake::ticks, Quake::new);

    private static volatile float peak;  // degrees
    private static volatile long until;  // System.nanoTime() the shaking ends

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToClient(TYPE, CODEC, Quake::handle);
    }

    private static void handle(Quake q, IPayloadContext context) {
        long now = System.nanoTime();
        if (q.strength >= now() || now > until) peak = q.strength;
        until = Math.max(until, now + q.ticks * 50_000_000L);
    }

    /** Degrees the camera swings now: the last quake's, dying away over its last second. */
    public static float now() {
        long left = until - System.nanoTime();
        return left <= 0 ? 0 : peak * Math.min(1, left / 1e9f);
    }
}
