package com.realtectonics.mod;

import com.realtectonics.sim.Survey;
import com.realtectonics.sim.Terrain;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRuleCategory;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleBuilder;
import net.minecraft.world.phys.Vec3;

/**
 * /tectonic: what the planet says about where you stand (Survey), ore deposits included. Anyone may ask unless the
 * server turns `realtectonics:survey_for_all` off: then only operators may, so players explore and prospect for themselves.
 */
final class TectonicCommand {
    private TectonicCommand() {}

    static final GameRule<Boolean> SURVEY_FOR_ALL = GameRuleBuilder.forBoolean(true).category(GameRuleCategory.PLAYER)
            .buildAndRegister(Identifier.fromNamespaceAndPath(RealTectonics.MODID, "survey_for_all"));

    static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> dispatcher.register(Commands.literal("tectonic").executes(ctx -> {
            Terrain t = RealTectonics.terrainOrNull();
            if (t == null) {
                ctx.getSource().sendFailure(Component.literal("This isn't a Tectonic Planet world."));
                return 0;
            }
            if (!ctx.getSource().getLevel().getGameRules().get(SURVEY_FOR_ALL) && !Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(ctx.getSource())) {
                ctx.getSource().sendFailure(Component.literal("Only operators can survey the planet on this server. Explore it yourself!"));
                return 0;
            }
            Vec3 at = ctx.getSource().getPosition();
            for (String line : Survey.at(t, (int) Math.floor(at.x), (int) Math.floor(at.z)))
                ctx.getSource().sendSuccess(() -> Component.literal(line), false);
            return 1;
        }).then(Commands.literal("erupt").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(ctx -> { // the nearest active volcano erupts now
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
        }))));
    }
}
