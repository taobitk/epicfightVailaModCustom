package com.taobitk.skillrework.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import reascer.wom.skill.passive.AdrenalineSkill;

/** Triggers wom:adrenaline at 50% HP instead of 20% HP. */
@Mixin(value = AdrenalineSkill.class, remap = false)
public abstract class AdrenalineSkillMixin {
    @Shadow
    public float lifeThreshhold;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void skillRework$raiseThreshold(CallbackInfo ci) {
        this.lifeThreshhold = 0.5f;
    }
}
