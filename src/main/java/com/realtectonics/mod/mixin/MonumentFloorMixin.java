package com.realtectonics.mod.mixin;

import com.realtectonics.mod.TectonicChunkGenerator;
import net.minecraft.core.Direction;
import net.minecraft.world.level.levelgen.structure.structures.OceanMonumentPieces;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** An ocean monument built on our sea floor instead of at y 39 (format 139, `TectonicChunkGenerator.monumentBase`). */
@Mixin(OceanMonumentPieces.MonumentBuilding.class)
abstract class MonumentFloorMixin {
    @ModifyArg(method = "<init>(Lnet/minecraft/util/RandomSource;IILnet/minecraft/core/Direction;)V",
            at = @At(value = "INVOKE", target = "makeBoundingBox(IIILnet/minecraft/core/Direction;III)Lnet/minecraft/world/level/levelgen/structure/BoundingBox;"),
            index = 1)
    private static int realtectonics$onTheFloor(int x, int y, int z, Direction facing, int width, int height, int depth) {
        return TectonicChunkGenerator.monumentBase(x, z);
    }
}
