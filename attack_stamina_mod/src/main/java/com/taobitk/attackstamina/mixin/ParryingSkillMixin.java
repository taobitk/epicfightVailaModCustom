package com.taobitk.attackstamina.mixin;

import com.taobitk.attackstamina.AttackStaminaConfig;
import com.taobitk.attackstamina.GuardStaminaRefundHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.skill.SkillContainer;
import yesman.epicfight.skill.SkillDataKeys;
import yesman.epicfight.skill.guard.GuardSkill;
import yesman.epicfight.skill.guard.ParryingSkill;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.entity.eventlistener.TakeDamageEvent;

/**
 * Rewards a successful Perfect Parry with immediate stamina recovery (+2.5 default)
 * and clears any active exhaustion penalty.
 */
@Mixin(value = ParryingSkill.class, remap = false)
public abstract class ParryingSkillMixin extends GuardSkill {

    @Shadow
    private int PARRY_WINDOW;

    protected ParryingSkillMixin(Builder builder) {
        super(builder);
    }

    @Shadow
    protected abstract boolean isBlockableSource(DamageSource damageSource, boolean advanced);

    @Inject(method = "guard", at = @At("HEAD"))
    private void attackStamina$rewardPerfectParry(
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
        if (!this.isHoldingWeaponAvailable(serverPatch, itemCap, BlockType.ADVANCED_GUARD)) return;

        DamageSource source = event.getDamageSource();
        Entity offender = getOffender(source);
        if (offender == null) return;
        if (!this.isBlockableSource(source, true)) return;

        ServerPlayer serverPlayer = serverPatch.getOriginal();
        Integer lastActive = container.getDataManager().getDataValue(SkillDataKeys.LAST_ACTIVE.get());
        if (lastActive == null) return;

        if (serverPlayer.tickCount - lastActive < this.PARRY_WINDOW) {
            GuardStaminaRefundHelper.refundOncePerTick(serverPatch, reward);
        }
    }
}
