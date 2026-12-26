package com.taobitk.skillrework.mixin;

import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import reascer.wom.skill.WOMSkillDataKeys;
import reascer.wom.skill.identity.VoodooMagicSkill;
import yesman.epicfight.skill.SkillContainer;
import yesman.epicfight.world.entity.eventlistener.PlayerEventListener;
import yesman.epicfight.world.entity.eventlistener.SkillConsumeEvent;

import java.util.UUID;

/**
 * Reworks wom:voodoo_magic for Tier 4:
 *   - Removes the stamina-regen nullification penalty.
 *   - Taking real (unparried) damage activates a +20% Attack Damage buff for 60s (1200 ticks).
 */
@Mixin(value = VoodooMagicSkill.class, remap = false)
public abstract class VoodooMagicSkillMixin {
    @Unique
    private static final UUID SKILL_REWORK$HURT_BUFF_UUID = UUID.fromString("c4a30001-1111-4444-8888-000000000006");
    @Unique
    private static final UUID SKILL_REWORK$DMG_MOD_UUID = UUID.fromString("c4a30001-1111-4444-8888-000000000066");
    @Unique
    private static final int SKILL_REWORK$BUFF_TICKS = 1200; // 60 seconds

    @Inject(method = "lambda$onInitiate$0", at = @At("HEAD"), cancellable = true)
    private void skillRework$skipOldConsumeSwap(SkillContainer container, SkillConsumeEvent event, CallbackInfo ci) {
        ci.cancel();
    }

    @Inject(method = "onInitiate", at = @At("TAIL"))
    private void skillRework$addHurtBuffListener(SkillContainer container, CallbackInfo ci) {
        container.getExecutor().getEventListener().addEventListener(
                PlayerEventListener.EventType.TAKE_DAMAGE_EVENT_HURT,
                SKILL_REWORK$HURT_BUFF_UUID,
                event -> {
                    if (event.getDamage() > 0.0f) {
                        container.getDataManager().setDataSync(WOMSkillDataKeys.TIMER.get(), SKILL_REWORK$BUFF_TICKS);
                        skillRework$setBuff(event.getPlayerPatch().getOriginal(), true);
                    }
                }
        );
    }

    @Inject(method = "updateContainer", at = @At("HEAD"), cancellable = true)
    private void skillRework$tickBuffTimer(SkillContainer container, CallbackInfo ci) {
        ci.cancel();
        if (container.getExecutor().isLogicalClient()) return;

        Integer timer = container.getDataManager().getDataValue(WOMSkillDataKeys.TIMER.get());
        int cur = timer == null ? 0 : timer;
        if (cur > 0) {
            cur--;
            container.getDataManager().setDataSync(WOMSkillDataKeys.TIMER.get(), cur);
            if (cur == 0) {
                skillRework$setBuff(container.getExecutor().getOriginal(), false);
            }
        }
    }

    @Inject(method = "onRemoved", at = @At("TAIL"))
    private void skillRework$clearHurtBuff(SkillContainer container, CallbackInfo ci) {
        container.getExecutor().getEventListener().removeListener(
                PlayerEventListener.EventType.TAKE_DAMAGE_EVENT_HURT,
                SKILL_REWORK$HURT_BUFF_UUID
        );
        skillRework$setBuff(container.getExecutor().getOriginal(), false);
    }

    @Unique
    private static void skillRework$setBuff(Player player, boolean active) {
        if (player == null) return;
        AttributeInstance attr = player.getAttribute(Attributes.ATTACK_DAMAGE);
        if (attr == null) return;
        attr.removeModifier(SKILL_REWORK$DMG_MOD_UUID);
        if (active) {
            attr.addTransientModifier(new AttributeModifier(
                    SKILL_REWORK$DMG_MOD_UUID,
                    "Voodoo Magic Hurt Damage Buff",
                    0.20D,
                    AttributeModifier.Operation.MULTIPLY_TOTAL
            ));
        }
    }
}
