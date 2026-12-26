package com.taobitk.efxplayerrevert.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.world.capabilities.item.CapabilityItem;

import java.util.List;

/**
 * Runs BEFORE epicfight-extra's CapabilityItemMixin (priority 500 < 1000),
 * because epicfightx cancels getBasicAutoAttackMotion at @At("HEAD").
 * Restores base Epic Fight bare-hand / default auto-attack motions.
 */
@Mixin(value = CapabilityItem.class, priority = 500, remap = false)
public abstract class CapabilityItemRevertMixin {
    @Shadow
    protected static List<AnimationManager.AnimationAccessor<? extends AttackAnimation>> commonAutoAttackMotion;

    @Inject(method = "getBasicAutoAttackMotion", at = @At("HEAD"), cancellable = true)
    private static void efxRevert$restoreBasicAutoAttackMotion(
            CallbackInfoReturnable<List<AnimationManager.AnimationAccessor<? extends AttackAnimation>>> cir
    ) {
        if (commonAutoAttackMotion != null) {
            cir.setReturnValue(commonAutoAttackMotion);
        }
    }
}
