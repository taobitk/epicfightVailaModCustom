package com.newgame.combatai.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

/**
 * Prevents Aquatic-Combat's WaterPitch.player() from calling Class.getMethods() via reflection
 * on EpicFight entity patches whose subclasses reference client-only types (e.g. indestructible's
 * AdvancedCustomHumanoidMobPatch referencing ClientBossInfo), which crashes dedicated servers.
 */
@Pseudo
@Mixin(targets = "dev.youssef.aquaticpitch.WaterPitch", remap = false)
public abstract class AquaticPitchGuardMixin {
    @Inject(method = "player", at = @At("HEAD"), cancellable = true, require = 0)
    private static void combatAi$fastGetOriginal(Object target, CallbackInfoReturnable<Object> cir) {
        if (target instanceof LivingEntityPatch<?> patch) {
            cir.setReturnValue(patch.getOriginal());
        }
    }
}
