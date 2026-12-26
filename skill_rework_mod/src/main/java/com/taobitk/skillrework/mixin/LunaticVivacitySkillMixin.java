package com.taobitk.skillrework.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import reascer.wom.skill.WOMSkillDataKeys;
import reascer.wom.skill.identity.LunaticVivacitySkill;
import yesman.epicfight.api.utils.math.ValueModifier;
import yesman.epicfight.skill.Skill;
import yesman.epicfight.skill.SkillBuilder;
import yesman.epicfight.skill.SkillContainer;
import yesman.epicfight.world.entity.eventlistener.PlayerEventListener;
import yesman.epicfight.world.entity.eventlistener.SkillConsumeEvent;

import java.util.UUID;

/**
 * Reworks wom:lunatic_vivacity to pure buffs (no penalty phase):
 *   - Phase A (ACTIVE == true):  -50% stamina consumption
 *   - Phase B (ACTIVE == false): +15% attack damage
 */
@Mixin(value = LunaticVivacitySkill.class, remap = false)
public abstract class LunaticVivacitySkillMixin extends Skill {
    @Unique
    private static final UUID SKILL_REWORK$DMG_UUID = UUID.fromString("c4a30001-1111-4444-8888-000000000002");

    public LunaticVivacitySkillMixin(SkillBuilder<? extends Skill> builder) {
        super(builder);
    }

    @Inject(method = "lambda$onInitiate$0", at = @At("HEAD"), cancellable = true)
    private static void skillRework$buffOnlyConsume(SkillContainer container, SkillConsumeEvent event, CallbackInfo ci) {
        ci.cancel();
        if (event.getResourceType() != Resource.STAMINA) return;
        Integer timer = container.getDataManager().getDataValue(WOMSkillDataKeys.TIMER.get());
        if (timer != null && timer > 0) {
            event.setAmount(event.getAmount() * 0.5f);
        }
    }

    @Inject(method = "onInitiate", at = @At("TAIL"))
    private void skillRework$addDamagePhase(SkillContainer container, CallbackInfo ci) {
        container.getExecutor().getEventListener().addEventListener(
                PlayerEventListener.EventType.MODIFY_DAMAGE_EVENT,
                SKILL_REWORK$DMG_UUID,
                event -> {
                    Integer timer = container.getDataManager().getDataValue(WOMSkillDataKeys.TIMER.get());
                    if (timer == null || timer <= 0) {
                        event.attachValueModifier(ValueModifier.multiplier(1.15f));
                    }
                }
        );
    }

    @Inject(method = "onRemoved", at = @At("TAIL"))
    private void skillRework$removeDamagePhase(SkillContainer container, CallbackInfo ci) {
        container.getExecutor().getEventListener().removeListener(
                PlayerEventListener.EventType.MODIFY_DAMAGE_EVENT,
                SKILL_REWORK$DMG_UUID
        );
    }
}
