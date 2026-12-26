package com.newgame.combatai.mixin;

import com.newgame.combatai.squad.SquadClientHooks;
import com.newgame.combatai.squad.SquadCoordinator;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.api.animation.types.DynamicAnimation;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

/**
 * Overrides mobs_epicfied's MixinMobAttackSpeed (default priority 1000 @At("HEAD") -> 0.17f).
 * Higher priority (2000) applies after 1000 and inserts at HEAD ahead of it so EasyNPC squad
 * allies keep 1.8x attack animation speed instead of being slowed down to 0.17x.
 */
@Mixin(value = AttackAnimation.class, priority = 2000, remap = false)
public abstract class SquadAttackSpeedMixin {
    @Inject(method = "getPlaySpeed", at = @At("HEAD"), cancellable = true)
    private void combatAi$boostSquadAllySpeed(
            LivingEntityPatch<?> entitypatch,
            DynamicAnimation animation,
            CallbackInfoReturnable<Float> cir
    ) {
        if (entitypatch == null || entitypatch.getOriginal() == null) return;
        LivingEntity orig = entitypatch.getOriginal();
        boolean isSquad = orig.getTags().contains(SquadCoordinator.TAG_ALLY);
        if (!isSquad && orig.level().isClientSide) {
            isSquad = SquadClientHooks.isSyncedAlly(orig.getId());
        }
        if (!isSquad && orig.hasCustomName()) {
            String name = orig.getCustomName().getString();
            isSquad = name.contains("[HV]") || name.contains("[TT]")
                    || name.contains("[Hộ Vệ]") || name.contains("[Tiền Tuyến]")
                    || name.contains("[Đánh Biên]") || name.contains("[Player]");
        }
        if (!isSquad) return;
        cir.setReturnValue(1.8f);
    }
}
