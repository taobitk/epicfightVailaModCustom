package com.newgame.combatai.mixin;

import com.newgame.combatai.mobai.SiegeClusterCoordinator;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Untracks temporary zombie cobblestone whenever that position is broken or replaced by any source
 * (player, explosion, piston, Enderman, command, BlockDigGoal, or KubeJS removeBlock), so a newly
 * placed cobblestone at the same BlockPos is never deleted by an old decay timer.
 */
@Mixin(Level.class)
public abstract class TempBlockGuardMixin {
    @Inject(
            method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
            at = @At("HEAD")
    )
    private void combatAi$untrackTempBlockOnReplace(BlockPos pos, BlockState newState, int flags, int recursionLeft,
                                                    CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof ServerLevel sl
                && SiegeClusterCoordinator.hasTempBlocks(sl)
                && !SiegeClusterCoordinator.isSuppressingUntrack()
                && !newState.is(Blocks.COBBLESTONE)) {
            SiegeClusterCoordinator.untrackTempBlock(sl, pos);
        }
    }
}
