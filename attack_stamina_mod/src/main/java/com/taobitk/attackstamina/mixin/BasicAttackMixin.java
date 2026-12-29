package com.taobitk.attackstamina.mixin;

import com.taobitk.attackstamina.ExhaustionAccessor;
import com.taobitk.attackstamina.WeaponStaminaHelper;
import com.taobitk.attackstamina.AttackStaminaConfig;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yesman.epicfight.skill.BasicAttack;
import yesman.epicfight.skill.SkillContainer;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;

@Mixin(value = BasicAttack.class, remap = false)
public abstract class BasicAttackMixin {

    /**
     * Never lock the player out of basic/air/dash attacks when stamina is empty.
     */
    @Inject(method = "checkConsumption", at = @At("HEAD"), cancellable = true)
    private void attackStamina$allowAttackWhenEmpty(SkillContainer container, boolean dash, boolean air, CallbackInfoReturnable<Boolean> cir) {
        if (AttackStaminaConfig.ENABLE_ATTACK_STAMINA.get()) {
            cir.setReturnValue(true);
        }
    }

    /**
     * Drain stamina based on ground (1.0) vs air/jump (1.5) * 4-tier weapon/animation multiplier.
     * Triggers exhaustion (-20% attack speed, -30% damage) if stamina runs out.
     */
    @Inject(method = "executeOnServer", at = @At("TAIL"))
    private void attackStamina$drainAttackStamina(SkillContainer container, FriendlyByteBuf args, CallbackInfo ci) {
        WeaponStaminaHelper.drainAttackStamina(container.getServerExecutor(), false);
    }
}
