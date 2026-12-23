package com.realtectonics.mod.mixin;

import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/** Which columns a structure's beard reaches (TectonicChunkGenerator.nearPieces). */
@Mixin(Beardifier.class)
public interface BeardifierAccess {
    @Accessor List<Beardifier.Rigid> getPieces();
    @Accessor List<JigsawJunction> getJunctions();
}
