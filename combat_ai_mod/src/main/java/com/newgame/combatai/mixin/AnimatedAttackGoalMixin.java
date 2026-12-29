package com.newgame.combatai.mixin;

import com.newgame.combatai.CombatAiMod;
import com.newgame.combatai.roster.SquadRosterManager;
import com.newgame.combatai.squad.SquadCoordinator;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.api.animation.types.EntityState;
import yesman.epicfight.world.capabilities.entitypatch.HumanoidMobPatch;
import yesman.epicfight.world.capabilities.entitypatch.MobPatch;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.capabilities.item.WeaponCategory;
import yesman.epicfight.world.entity.ai.goal.AnimatedAttackGoal;

/**
 * Enforces both:
 * 1) A minimum gap (18 ticks = 0.90s) between consecutive combo swings for hostile humanoid
 *    monsters so attacks remain readable and parryable.
 * 2) A real melee reach check before proceeding to the next combo hit, preventing mobs_epicfied
 *    from finishing combos in thin air (ComboBehaviors.inRangeOrGrace ignores comboGraceSeconds
 *    once a combo starts, and mandatoryFinisher has no distance check).
 */
@Mixin(AnimatedAttackGoal.class)
public abstract class AnimatedAttackGoalMixin<T extends MobPatch<?>> {
    @Shadow(remap = false)
    protected T mobpatch;

    @Unique
    private int combatAi$lastExecuteTick = -9999;

    @Unique
    private static final int MIN_COMBO_STEP_TICKS = 18;

    @Unique
    private boolean combatAi$shouldPace() {
        if (!(this.mobpatch instanceof HumanoidMobPatch<?>)) return false;
        LivingEntity orig = this.mobpatch.getOriginal();
        if (orig.getTags().contains(SquadRosterManager.TAG_STYLE_02)) return false;
        if (orig.getTags().contains(SquadCoordinator.TAG_ALLY)) return true; // STYLE_01 matches zombie 18t cadence
        if (!(orig instanceof Monster monster)) return false;
        return !monster.getTags().contains(CombatAiMod.TAG_MASTER);
    }

    @Unique
    private double combatAi$maxMeleeReach() {
        CapabilityItem cap = this.mobpatch.getHoldingItemCapability(InteractionHand.MAIN_HAND);
        if (cap == null || cap.isEmpty()) return 2.2;
        WeaponCategory cat = cap.getWeaponCategory();
        if (cat == CapabilityItem.WeaponCategories.FIST
                || cat == CapabilityItem.WeaponCategories.DAGGER) {
            return 2.2;
        }
        if (cat == CapabilityItem.WeaponCategories.SWORD
                || cat == CapabilityItem.WeaponCategories.AXE) {
            return 2.7;
        }
        if (cat == CapabilityItem.WeaponCategories.UCHIGATANA
                || cat == CapabilityItem.WeaponCategories.LONGSWORD
                || cat == CapabilityItem.WeaponCategories.TACHI) {
            return 3.0;
        }
        if (cat == CapabilityItem.WeaponCategories.GREATSWORD
                || cat == CapabilityItem.WeaponCategories.SPEAR) {
            return 3.4;
        }
        return 2.7;
    }

    @Redirect(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "Lyesman/epicfight/api/animation/types/EntityState;canBasicAttack()Z",
                    remap = false
            )
    )
    private boolean combatAi$gateComboProceed(EntityState state) {
        boolean can = state.canBasicAttack();
        if (!can || !(this.mobpatch instanceof HumanoidMobPatch<?>)) return can;
        LivingEntity mob = this.mobpatch.getOriginal();
        // STYLE_02 / STYLE_03 squad allies: keep crisp mobs_epicfied cadence (no 18t throttle),
        // but still stop air-swinging when the target moves outside weapon reach (hitbox edge-to-edge!).
        if (mob.getTags().contains(SquadRosterManager.TAG_STYLE_02)) {
            LivingEntity target = this.mobpatch.getTarget();
            return target != null && target.isAlive()
                    && SquadCoordinator.edgeDistance(mob, target) <= combatAi$maxMeleeReach();
        }
        if (!combatAi$shouldPace()) return can;
        LivingEntity target = this.mobpatch.getTarget();
        if (target == null || !target.isAlive()
                || SquadCoordinator.edgeDistance(mob, target) > combatAi$maxMeleeReach()) {
            return false;
        }
        return (mob.tickCount - this.combatAi$lastExecuteTick) >= MIN_COMBO_STEP_TICKS;
    }

    @Inject(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "Lyesman/epicfight/world/entity/ai/goal/CombatBehaviors$Behavior;execute(Lyesman/epicfight/world/capabilities/entitypatch/MobPatch;)V",
                    remap = false
            )
    )
    private void combatAi$recordExecuteTick(CallbackInfo ci) {
        if (combatAi$shouldPace()) {
            this.combatAi$lastExecuteTick = this.mobpatch.getOriginal().tickCount;
        }
    }
}
