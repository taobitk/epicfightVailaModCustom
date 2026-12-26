package com.taobitk.skillrework.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import reascer.wom.skill.WOMSkillDataKeys;
import reascer.wom.skill.passive.PainAnticipationSkill;
import yesman.epicfight.skill.SkillContainer;
import yesman.epicfight.world.entity.eventlistener.ActionEvent;
import yesman.epicfight.world.entity.eventlistener.PlayerEventListener;

import java.util.UUID;

/**
 * Reworks wom:pain_anticipation:
 *   - No longer resets timer when performing actions (attacking/dodging/parrying).
 *   - Instead resets timer only when taking real unparried damage (> 0).
 */
@Mixin(value = PainAnticipationSkill.class, remap = false)
public abstract class PainAnticipationSkillMixin {
    @Unique
    private static final UUID SKILL_REWORK$HURT_RESET_UUID = UUID.fromString("c4a30001-1111-4444-8888-000000000004");

    @Shadow
    protected int maxtimer;

    @Inject(method = "lambda$onInitiate$1", at = @At("HEAD"), cancellable = true)
    private void skillRework$ignoreActionReset(SkillContainer container, ActionEvent event, CallbackInfo ci) {
        ci.cancel();
    }

    @Inject(method = "onInitiate", at = @At("TAIL"))
    private void skillRework$resetOnlyOnRealDamage(SkillContainer container, CallbackInfo ci) {
        container.getExecutor().getEventListener().addEventListener(
                PlayerEventListener.EventType.TAKE_DAMAGE_EVENT_HURT,
                SKILL_REWORK$HURT_RESET_UUID,
                event -> {
                    if (event.getDamage() > 0.0f) {
                        container.getDataManager().setDataSync(WOMSkillDataKeys.TIMER.get(), this.maxtimer);
                    }
                }
        );
    }

    @Inject(method = "onRemoved", at = @At("TAIL"))
    private void skillRework$removeRealDamageReset(SkillContainer container, CallbackInfo ci) {
        container.getExecutor().getEventListener().removeListener(
                PlayerEventListener.EventType.TAKE_DAMAGE_EVENT_HURT,
                SKILL_REWORK$HURT_RESET_UUID
        );
    }
}
