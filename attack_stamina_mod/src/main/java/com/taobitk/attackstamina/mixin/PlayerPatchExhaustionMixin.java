package com.taobitk.attackstamina.mixin;

import com.taobitk.attackstamina.AttackStaminaConfig;
import com.taobitk.attackstamina.ExhaustionAccessor;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;

import java.util.UUID;

@Mixin(value = PlayerPatch.class, remap = false)
public abstract class PlayerPatchExhaustionMixin implements ExhaustionAccessor {
    @Unique
    private static final UUID EXHAUSTED_ATK_SPEED_UUID = UUID.fromString("c4a10001-7777-4444-8888-000000000003");
    @Unique
    private static final UUID EXHAUSTED_ATK_DMG_UUID = UUID.fromString("c4a10001-7777-4444-8888-000000000004");

    @Unique
    private int attackStamina$exhaustedTicks = 0;
    @Unique
    private boolean attackStamina$exhaustedActive = false;

    @Shadow
    protected int staminaRegenAwaitTicks;

    @Shadow
    public abstract float getStamina();

    @Shadow
    public abstract float getMaxStamina();

    @Shadow
    public abstract void setStamina(float amount);

    @Override
    public void attackStamina$triggerExhaustion(int ticks) {
        this.attackStamina$exhaustedTicks = Math.max(this.attackStamina$exhaustedTicks, ticks);
    }

    @Override
    public void attackStamina$clearExhaustion() {
        this.attackStamina$exhaustedTicks = 0;
    }

    @Inject(method = "serverTick", at = @At("HEAD"))
    private void attackStamina$tickExhaustion(LivingEvent.LivingTickEvent event, CallbackInfo ci) {
        if (!(event.getEntity() instanceof Player player)) return;

        boolean shouldExhaust = this.attackStamina$exhaustedTicks > 0;
        if (this.attackStamina$exhaustedTicks > 0) {
            this.attackStamina$exhaustedTicks--;
        }
        if (shouldExhaust != this.attackStamina$exhaustedActive) {
            this.attackStamina$exhaustedActive = shouldExhaust;
            AttributeInstance spdAttr = player.getAttribute(Attributes.ATTACK_SPEED);
            AttributeInstance dmgAttr = player.getAttribute(Attributes.ATTACK_DAMAGE);
            if (spdAttr != null) {
                spdAttr.removeModifier(EXHAUSTED_ATK_SPEED_UUID);
                if (shouldExhaust) {
                    spdAttr.addTransientModifier(new AttributeModifier(
                            EXHAUSTED_ATK_SPEED_UUID,
                            "Attack Stamina Exhausted Speed",
                            -AttackStaminaConfig.EXHAUSTED_SPEED_PENALTY.get(),
                            AttributeModifier.Operation.MULTIPLY_TOTAL
                    ));
                }
            }
            if (dmgAttr != null) {
                dmgAttr.removeModifier(EXHAUSTED_ATK_DMG_UUID);
                if (shouldExhaust) {
                    dmgAttr.addTransientModifier(new AttributeModifier(
                            EXHAUSTED_ATK_DMG_UUID,
                            "Attack Stamina Exhausted Damage",
                            -AttackStaminaConfig.EXHAUSTED_DAMAGE_PENALTY.get(),
                            AttributeModifier.Operation.MULTIPLY_TOTAL
                    ));
                }
            }
        }
    }

    /**
     * Option 3: Keep a gentle 15% trickle stamina regen active while staminaRegenAwaitTicks > 0
     * so combat never feels completely frozen while dashing/trading, without removing exhaustion.
     */
    @Inject(method = "serverTick", at = @At("TAIL"))
    private void attackStamina$combatTrickleRegen(LivingEvent.LivingTickEvent event, CallbackInfo ci) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (player.isCreative() || player.isSpectator()) return;
        if (this.staminaRegenAwaitTicks <= 0) return;

        double ratio = AttackStaminaConfig.COMBAT_REGEN_RATIO.get();
        if (ratio <= 0.0) return;

        float current = this.getStamina();
        float max = this.getMaxStamina();
        if (current < max) {
            float trickle = (float) (max * 0.01f * ratio);
            this.setStamina(Math.min(max, current + trickle));
        }
    }
}
