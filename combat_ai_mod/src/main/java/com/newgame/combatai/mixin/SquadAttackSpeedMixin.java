package com.newgame.combatai.mixin;

import com.newgame.combatai.roster.SquadRosterManager;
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
        boolean isStyle03 = orig.getTags().contains(SquadRosterManager.TAG_STYLE_03);
        if (!isStyle03 && orig.level().isClientSide) {
            isStyle03 = SquadClientHooks.isSyncedStyle03(orig.getId());
        }
        if (!isStyle03 && orig.hasCustomName()) {
            isStyle03 = orig.getCustomName().getString().contains("[03]");
        }
        if (isStyle03) {
            boolean unlocked = orig.getTags().contains(SquadRosterManager.TAG_S3_UNLOCKED);
            if (!orig.level().isClientSide) {
                if (!unlocked) return; // Locked S3 behaves like S1 (default attack speed)
                int spdLv = SquadRosterManager.getS3SpeedLv(orig);
                cir.setReturnValue(com.newgame.combatai.roster.OriginClassHelper.getS3AttackSpeed(spdLv));
            } else {
                int spdLv = SquadClientHooks.getSyncedS3SpeedLv(orig.getId());
                if (spdLv < 0) return; // Locked S3
                cir.setReturnValue(com.newgame.combatai.roster.OriginClassHelper.getS3AttackSpeed(spdLv));
            }
            return;
        }
        boolean isStyle02 = orig.getTags().contains(SquadRosterManager.TAG_STYLE_02);
        if (!isStyle02 && orig.level().isClientSide) {
            isStyle02 = SquadClientHooks.isSyncedStyle02(orig.getId());
        }
        if (!isStyle02 && orig.hasCustomName()) {
            isStyle02 = orig.getCustomName().getString().contains("[02]");
        }
        if (!isStyle02) return; // STYLE_01: keep default mobs_epicfied zombie attack speed!
        cir.setReturnValue(1.25f);
    }
}
