package com.realtectonics.mod;

import com.realtectonics.sim.Survey;
import com.realtectonics.sim.Terrain;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Point it at ground, water or a far mountain and use it: it says what the landform is, how the planet made it, the rock
 * and any ore likely under it (Survey.explain). No distances or coordinates, so it works whatever /tectonic's gamerule says.
 */
final class GeologistHammer extends Item {
    static final int REACH = 128;   // blocks it sees, less where the player's view is shorter: past it the ray would load chunks
    static final int COOLDOWN = 20; // ticks

    GeologistHammer(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player user, InteractionHand hand) {
        ItemStack stack = user.getItemInHand(hand);
        if (!(user instanceof ServerPlayer player)) return InteractionResultHolder.success(stack);
        Terrain t = RealTectonics.terrainOrNull();
        if (t == null || level.dimension() != Level.OVERWORLD) {
            player.displayClientMessage(Component.literal("There is no simulated geology here."), true);
            return InteractionResultHolder.fail(stack);
        }
        int view = Math.min(player.server.getPlayerList().getViewDistance(), player.requestedViewDistance());
        HitResult hit = player.pick(Math.clamp((view - 1) * 16, 16, REACH), 1, true);
        if (!(hit instanceof BlockHitResult block) || hit.getType() == HitResult.Type.MISS) {
            player.displayClientMessage(Component.literal("Too far away. Point at closer ground."), true);
            return InteractionResultHolder.fail(stack);
        }
        player.getCooldowns().addCooldown(this, COOLDOWN);
        BlockPos at = block.getBlockPos();
        // Off the server's thread: ground no longer cached takes ~0.2 s to work out again.
        CompletableFuture.supplyAsync(() -> Survey.explain(t, at.getX(), at.getY(), at.getZ()), Util.backgroundExecutor())
                .thenAcceptAsync(lines -> tell(player, lines), player.server);
        return InteractionResultHolder.success(stack);
    }

    private static void tell(ServerPlayer player, List<String> lines) {
        for (int i = 0; i < lines.size(); i++)
            player.sendSystemMessage(Component.literal(lines.get(i)).withStyle(i == 0 ? new ChatFormatting[]{ChatFormatting.GOLD, ChatFormatting.BOLD}
                    : new ChatFormatting[]{i == 1 ? ChatFormatting.WHITE : i == 2 ? ChatFormatting.GRAY : ChatFormatting.GREEN}));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.literal("Point at land or water and use it to learn how it formed").withStyle(ChatFormatting.GRAY));
    }
}
