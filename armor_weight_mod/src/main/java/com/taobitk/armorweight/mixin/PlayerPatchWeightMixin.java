package com.taobitk.armorweight.mixin;

import com.taobitk.armorweight.ArmorWeightConfig;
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
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;

import java.util.UUID;

@Mixin(value = PlayerPatch.class, remap = false)
public abstract class PlayerPatchWeightMixin {
    @Unique
    private static final UUID WEIGHT_MOVE_SPEED_UUID = UUID.fromString("c4a10001-7777-4444-8888-000000000001");

    @Unique
    private float armorWeight$lastWeight = -1.0f;
    @Unique
    private float armorWeight$staminaBeforeTick = -1.0f;

    @Shadow
    protected int staminaRegenAwaitTicks;

    @Shadow
    public abstract float getStamina();

    @Shadow
    public abstract void setStamina(float amount);

    @Inject(method = "getModifiedStaminaConsume", at = @At("HEAD"), cancellable = true)
    private void armorWeight$removeStaminaConsumePenalty(float amount, CallbackInfoReturnable<Float> cir) {
        if (ArmorWeightConfig.REMOVE_STAMINA_CONSUME_PENALTY.get()) {
            cir.setReturnValue(amount);
        }
    }

    @Inject(method = "serverTick", at = @At("HEAD"))
    private void armorWeight$applyMoveSpeedPenalty(LivingEvent.LivingTickEvent event, CallbackInfo ci) {
        if (!(event.getEntity() instanceof Player player)) return;
        this.armorWeight$staminaBeforeTick = this.getStamina();

        float weight = ((PlayerPatch<?>) (Object) this).getWeight();
        if (Math.abs(weight - this.armorWeight$lastWeight) < 0.05f) return;
        this.armorWeight$lastWeight = weight;

        AttributeInstance moveAttr = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (moveAttr != null) {
            moveAttr.removeModifier(WEIGHT_MOVE_SPEED_UUID);
            double movePenalty = ArmorWeightConfig.getMoveSpeedPenalty(weight);
            if (movePenalty > 0.0) {
                moveAttr.addTransientModifier(new AttributeModifier(
                        WEIGHT_MOVE_SPEED_UUID,
                        "Armor Weight Move Speed Penalty",
                        -movePenalty,
                        AttributeModifier.Operation.MULTIPLY_TOTAL
                ));
            }
        }
    }

    @Inject(method = "serverTick", at = @At("TAIL"))
    private void armorWeight$scaleRegenGain(LivingEvent.LivingTickEvent event, CallbackInfo ci) {
        if (!(event.getEntity() instanceof Player)) return;
        float before = this.armorWeight$staminaBeforeTick;
        if (before < 0.0f) return;

        float after = this.getStamina();
        if (after > before) {
            float weight = ((PlayerPatch<?>) (Object) this).getWeight();
            double penalty = ArmorWeightConfig.getStaminaRegenPenalty(weight);
            if (penalty > 0.0) {
                float scaledGain = (float) ((after - before) * (1.0 - penalty));
                this.setStamina(before + scaledGain);
            }
        }
    }

    @Inject(method = "resetActionTick", at = @At("TAIL"))
    private void armorWeight$addRegenDelay(CallbackInfo ci) {
        int extraTicks = ArmorWeightConfig.getExtraRegenDelayTicks(((PlayerPatch<?>) (Object) this).getWeight());
        if (extraTicks > 0) {
            this.staminaRegenAwaitTicks += extraTicks;
        }
    }
}
