package com.realtectonics.mod.mixin;

import com.realtectonics.mod.TectonicChunkGenerator;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.SurfaceRelativeThresholdFilter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** WWOO's jungle and savanna trees at our heights (format 156, `TectonicChunkGenerator.treeHeight`). */
@Mixin(SurfaceRelativeThresholdFilter.class)
abstract class TreeHeightMixin {
    @Redirect(method = "shouldPlace", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/placement/PlacementContext;getHeight(Lnet/minecraft/world/level/levelgen/Heightmap$Types;II)I"),
            require = 0) // a few trees fewer, never a crash, if another mod changes the same call
    private int realtectonics$treeHeight(PlacementContext context, Heightmap.Types type, int x, int z, PlacementContext c, RandomSource random, BlockPos pos) {
        int height = context.getHeight(type, x, z);
        return pos.getY() == 0 ? TectonicChunkGenerator.treeHeight(context.getLevel(), context.generator(), x, z, height) : height;
    }
}
