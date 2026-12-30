package com.newgame.combatai.mixin;

import com.newgame.combatai.mobai.MobAiBlacklist;
import com.newgame.combatai.mobai.MobAiConfig;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * AI-14: Applies configured arrowError (default 0.0) and scales arrow velocity for long-range shots (> 15 blocks)
 * so hostile skeletons can actually hit targets from 50-64 blocks.
 */
@Mixin(AbstractSkeleton.class)
public abstract class SkeletonAccuracyMixin {
    @ModifyArg(
            method = "performRangedAttack",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/projectile/AbstractArrow;shoot(DDDFF)V"),
            index = 3
    )
    private float combatAi$scaleLongRangeVelocity(float originalVelocity) {
        AbstractSkeleton self = (AbstractSkeleton) (Object) this;
        if (MobAiBlacklist.isExcluded(self)) return originalVelocity;
        LivingEntity target = self.getTarget();
        if (target == null) return originalVelocity;
        double dist = self.distanceTo(target);
        if (dist <= 15.0) return originalVelocity;
        return (float) Math.min(3.4, originalVelocity + (dist - 15.0) * 0.036);
    }

    @ModifyArg(
            method = "performRangedAttack",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/projectile/AbstractArrow;shoot(DDDFF)V"),
            index = 4
    )
    private float combatAi$setSkeletonInaccuracy(float original) {
        AbstractSkeleton self = (AbstractSkeleton) (Object) this;
        if (MobAiBlacklist.isExcluded(self)) return original;
        return (float) MobAiConfig.SKELETON_ARROW_ERROR;
    }
}
