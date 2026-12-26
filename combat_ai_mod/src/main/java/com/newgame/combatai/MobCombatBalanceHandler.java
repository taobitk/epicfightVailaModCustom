package com.newgame.combatai;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.capabilities.entitypatch.MobPatch;

import java.util.ArrayList;
import java.util.List;

/**
 * Strips EpicSiegeMod's vanilla melee attack goals (ESM_EntityAIAttackMelee / ESM_EntityAIZombieAttack)
 * from mobs that already have an Epic Fight MobPatch, preventing unparryable vanilla melee hits
 * from firing in parallel with AnimatedAttackGoal while keeping digging/pillaring/jumping AI intact.
 */
public class MobCombatBalanceHandler {
    private static final String ESM_MELEE_GOAL = "funwayguy.epicsiegemod.ai.ESM_EntityAIAttackMelee";
    private static final String ESM_ZOMBIE_GOAL = "funwayguy.epicsiegemod.ai.ESM_EntityAIZombieAttack";

    @SubscribeEvent
    public void onLivingTick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Mob mob)) return;
        if (mob.level().isClientSide || !mob.isAlive()) return;

        int tc = mob.tickCount;
        if (tc != 2 && tc != 10 && (tc % 60 != 0)) return;

        LivingEntityPatch<?> patch = EpicFightCapabilities.getEntityPatch(mob, LivingEntityPatch.class);
        if (!(patch instanceof MobPatch<?>)) return;

        List<Goal> toRemove = null;
        for (WrappedGoal wg : mob.goalSelector.getAvailableGoals()) {
            Goal goal = wg.getGoal();
            String cls = goal.getClass().getName();
            if (cls.startsWith(ESM_MELEE_GOAL) || cls.startsWith(ESM_ZOMBIE_GOAL)) {
                if (toRemove == null) toRemove = new ArrayList<>(2);
                toRemove.add(goal);
            }
        }
        if (toRemove != null) {
            for (Goal g : toRemove) {
                mob.goalSelector.removeGoal(g);
            }
        }
    }
}
