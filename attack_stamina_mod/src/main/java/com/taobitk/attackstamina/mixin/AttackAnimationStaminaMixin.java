package com.taobitk.attackstamina.mixin;

import com.taobitk.attackstamina.WeaponStaminaHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.api.animation.types.AirSlashAnimation;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.api.animation.types.BasicAttackAnimation;
import yesman.epicfight.api.animation.types.DashAttackAnimation;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;

/**
 * Catches custom-combo basic/dash/air attacks (e.g. EFN Nightfall, DevilMineCraft,
 * EpicFight Resurrection) that play an AttackAnimation directly without going through
 * yesman.epicfight.skill.BasicAttack.executeOnServer.
 */
@Mixin(value = AttackAnimation.class, remap = false)
public abstract class AttackAnimationStaminaMixin {

    @Inject(method = "begin", at = @At("HEAD"))
    private void attackStamina$catchCustomComboSwing(LivingEntityPatch<?> entitypatch, CallbackInfo ci) {
        if (!(entitypatch instanceof ServerPlayerPatch patch)) return;

        Object self = this;
        boolean isAir = (self instanceof AirSlashAnimation);
        boolean shouldDrain = isAir
                || (self instanceof BasicAttackAnimation)
                || (self instanceof DashAttackAnimation);

        if (!shouldDrain) {
            String fqcn = self.getClass().getName();
            if (fqcn.startsWith("com.hm.efn.")
                    || fqcn.startsWith("com.dmc.invincible_dmc.")
                    || fqcn.startsWith("net.corruptdog.cdm.")) {
                String simple = self.getClass().getSimpleName();
                if (!simple.contains("Execution") && !simple.contains("Skill")) {
                    shouldDrain = true;
                }
            }
        }

        if (shouldDrain) {
            WeaponStaminaHelper.drainAttackStamina(patch, isAir);
        }
    }
}
