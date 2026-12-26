package com.taobitk.skillrework.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import reascer.wom.skill.WOMSkillDataKeys;
import reascer.wom.skill.passive.LatentRetributionSkill;
import yesman.epicfight.skill.SkillContainer;
import yesman.epicfight.world.entity.eventlistener.ActionEvent;

/**
 * Reworks wom:latent_retribution to a fixed 8s (160 tick) recharge cycle
 * without resetting when the player moves or attacks.
 */
@Mixin(value = LatentRetributionSkill.class, remap = false)
public abstract class LatentRetributionSkillMixin {
    @Shadow
    protected int maxtimer;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void skillRework$set8sCycle(CallbackInfo ci) {
        this.maxtimer = 160; // 8 seconds
    }

    @Inject(method = "lambda$onInitiate$2", at = @At("HEAD"), cancellable = true)
    private void skillRework$noResetWhileCharging(SkillContainer container, ActionEvent event, CallbackInfo ci) {
        Integer timer = container.getDataManager().getDataValue(WOMSkillDataKeys.TIMER.get());
        if (timer != null && timer > 0) {
            ci.cancel();
        }
    }
}
