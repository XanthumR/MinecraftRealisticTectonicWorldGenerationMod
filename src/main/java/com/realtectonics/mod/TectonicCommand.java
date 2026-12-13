package com.realtectonics.mod;

import com.realtectonics.sim.Survey;
import com.realtectonics.sim.Terrain;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** /tectonic: what the planet says about where you stand (Survey). Anyone may ask; it changes nothing. */
final class TectonicCommand {
    private TectonicCommand() {}

    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("tectonic").executes(ctx -> {
            Terrain t = RealTectonics.terrainOrNull();
            if (t == null) {
                ctx.getSource().sendFailure(Component.literal("This isn't a Tectonic Planet world."));
                return 0;
            }
            Vec3 at = ctx.getSource().getPosition();
            for (String line : Survey.at(t, (int) Math.floor(at.x), (int) Math.floor(at.z)))
                ctx.getSource().sendSuccess(() -> Component.literal(line), false);
            return 1;
        }).then(Commands.literal("erupt").requires(s -> s.hasPermission(2)).executes(ctx -> { // the nearest active volcano erupts now
            Terrain t = RealTectonics.terrainOrNull();
            Vec3 at = ctx.getSource().getPosition();
            int[] v = t == null ? null : Eruptions.nearestVent(t, at.x, at.z);
            if (v == null) {
                ctx.getSource().sendFailure(Component.literal("No active volcano on this planet."));
                return 0;
            }
            if (!Eruptions.start(ctx.getSource().getLevel(), v[0], v[1])) {
                ctx.getSource().sendFailure(Component.literal(String.format("The nearest active volcano is at %d, %d (%d blocks away). Go closer and try again.", v[0], v[1], v[2])));
                return 0;
            }
            ctx.getSource().sendSuccess(() -> Component.literal(String.format("The volcano at %d, %d (%d blocks away) is erupting!", v[0], v[1], v[2])), true);
            return 1;
        })));
    }
}
