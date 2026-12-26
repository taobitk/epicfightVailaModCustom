package com.taobitk.attackstamina.mixin;

import com.taobitk.attackstamina.AttackStaminaConfig;
import com.taobitk.attackstamina.GuardStaminaRefundHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.api.utils.AttackResult;
import yesman.epicfight.skill.SkillContainer;
import yesman.epicfight.skill.guard.GuardSkill;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.entity.eventlistener.TakeDamageEvent;

/**
 * Restores stamina (default 1.25) and clears exhaustion on ANY successful guard/block,
 * not only perfect parries.
 */
@Mixin(value = GuardSkill.class, remap = false)
public abstract class GuardSkillMixin {

    @Shadow
    protected abstract boolean isBlockableSource(DamageSource damageSource, boolean advanced);

    @Shadow
    protected abstract boolean isHoldingWeaponAvailable(PlayerPatch<?> playerPatch, CapabilityItem itemCap, GuardSkill.BlockType blockType);

    @Shadow
    protected static Entity getOffender(DamageSource damageSource) {
        return null;
    }

    @Inject(method = "guard", at = @At("RETURN"))
    private void attackStamina$rewardAnyGuard(
            SkillContainer container,
            CapabilityItem itemCap,
            TakeDamageEvent.Attack event,
            float knockback,
            float impact,
            boolean advanced,
            CallbackInfo ci
    ) {
        float reward = AttackStaminaConfig.PARRY_STAMINA_REWARD.get().floatValue();
        if (reward <= 0.0f) return;

        PlayerPatch<?> playerPatch = event.getPlayerPatch();
        if (!(playerPatch instanceof ServerPlayerPatch serverPatch)) return;
        if (!this.isHoldingWeaponAvailable(serverPatch, itemCap, GuardSkill.BlockType.GUARD)) return;

        DamageSource source = event.getDamageSource();
        if (getOffender(source) == null) return;
        if (!this.isBlockableSource(source, advanced)) return;

        if (event.isCanceled() || event.getResult() == AttackResult.ResultType.BLOCKED) {
            GuardStaminaRefundHelper.refundOncePerTick(serverPatch, reward);
        }
    }
}
