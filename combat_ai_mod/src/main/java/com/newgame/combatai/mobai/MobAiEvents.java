package com.newgame.combatai.mobai;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.RangedBowAttackGoal;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Attaches unified MobAI goals cleanly once per entity spawn.
 * Zero proxy overrides, strict exclusion of easy_npc / squad_ally / passive mobs.
 */
public class MobAiEvents {

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.START && event.getServer() != null) {
            long now = event.getServer().overworld().getGameTime();
            RepathScheduler.beginTick(now);
            for (ServerLevel sl : event.getServer().getAllLevels()) {
                long levelNow = sl.getGameTime();
                SiegeClusterCoordinator.tickPrune(sl, levelNow);
                SiegeClusterCoordinator.tickTempBlockDecay(sl, levelNow);
            }
        }
    }

    @SubscribeEvent
    public void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide) return;
        Entity entity = event.getEntity();

        // Witch custom potion pool hook
        if (entity instanceof ThrownPotion thrown && thrown.getOwner() instanceof Witch witch) {
            MobAiSpecialHandlers.customizeWitchPotion(thrown, witch);
            return;
        }

        // AI-06: Villagers avoid hostile mobs (strictly respect blacklist first!)
        if (entity instanceof Villager villager) {
            if (MobAiBlacklist.isExcluded(villager) && !villager.getType().toString().equals("entity.minecraft.villager")) {
                return;
            }
            if (villager.getTags().contains(com.newgame.combatai.squad.SquadCoordinator.TAG_ALLY)) {
                return;
            }
            boolean hasAvoid = villager.goalSelector.getAvailableGoals().stream()
                    .anyMatch(wg -> wg.getGoal() instanceof MobAiGoals.VillagerAvoidHostileGoal);
            if (!hasAvoid) {
                villager.goalSelector.addGoal(1, new MobAiGoals.VillagerAvoidHostileGoal(villager));
            }
            return;
        }

        if (!(entity instanceof Mob mob) || !MobAiBlacklist.isManagedHostile(mob)) return;
        MobLoadoutHelper.restoreIfExpired(mob);
        // Check live GoalSelector instead of persisted NBT tag so goals re-attach after NBT/chunk reload!
        boolean hasAiGoals = mob.targetSelector.getAvailableGoals().stream()
                .anyMatch(wg -> wg.getGoal() instanceof MobAiGoals.AwarenessXrayTargetGoal);
        if (hasAiGoals) return;
        mob.addTag(MobAiBlacklist.TAG_AI_APPLIED);

        // Raise follow range so 48-block awareness & 64-block xray / skeleton range work cleanly
        AttributeInstance follow = mob.getAttribute(Attributes.FOLLOW_RANGE);
        if (follow != null && follow.getBaseValue() < MobAiConfig.XRAY_DISTANCE) {
            follow.setBaseValue(MobAiConfig.XRAY_DISTANCE);
        }

        // Core goals (low overhead, staggered)
        mob.targetSelector.addGoal(2, new MobAiGoals.AwarenessXrayTargetGoal(mob));
        mob.goalSelector.addGoal(3, new MobAiGoals.EnhancedSwimGoal(mob));
        mob.goalSelector.addGoal(4, new MobAiGoals.LadderClimbGoal(mob));
        if (mob instanceof PathfinderMob pm) {
            mob.goalSelector.addGoal(1, new MobAiGoals.AvoidExplosionStrafeGoal(pm));
            mob.goalSelector.addGoal(7, new MobAiGoals.ExtendedWanderGoal(pm));
        }

        // ItemAI eligibility (preserve across reload if already tagged; roll once on fresh spawn)
        if (!mob.getTags().contains("hs_mobai_rolled")) {
            mob.addTag("hs_mobai_rolled");
            if (!MobAiBlacklist.isBoss(mob) && !(mob instanceof Creeper)
                    && event.getLevel().getRandom().nextDouble() < MobAiConfig.ITEM_AI_CHANCE) {
                mob.addTag(MobAiBlacklist.TAG_AI_ITEM_USER);
            }
        }
        mob.goalSelector.addGoal(5, new MobAiGoals.ItemUseAiGoal(mob));

        // Undead sieger goals: dig (offhand pickaxe gift + vertical pairing), wall-climb, pillar, leap, ring-catcher
        if (MobAiBlacklist.isUndeadSieger(mob) && !MobAiBlacklist.isBoss(mob)) {
            if (mob.getOffhandItem().isEmpty()
                    && event.getLevel().getRandom().nextDouble() < MobAiConfig.DIG_TOOL_GIFT_CHANCE) {
                mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND, new ItemStack(Items.IRON_PICKAXE));
                mob.setDropChance(net.minecraft.world.entity.EquipmentSlot.OFFHAND, 0.0f);
            }
            mob.goalSelector.addGoal(3, new MobAiGoals.BlockDigGoal(mob));
            mob.goalSelector.addGoal(1, new MobAiGoals.WallClimbGoal(mob));
            mob.goalSelector.addGoal(1, new MobAiGoals.WallApproachGoal(mob));
            mob.goalSelector.addGoal(4, new MobAiGoals.PillarBuildGoal(mob));
            mob.goalSelector.addGoal(5, new MobAiGoals.JumpAtTargetGoal(mob));
            if (mob instanceof PathfinderMob pm) {
                mob.goalSelector.addGoal(6, new MobAiGoals.RingCatcherGoal(pm));
            }
        }

        // AI-14: Skeleton extended 64-block bow range
        if (mob instanceof AbstractSkeleton skel) {
            skel.goalSelector.getAvailableGoals().removeIf(wg -> wg.getGoal() instanceof RangedBowAttackGoal<?>);
            skel.goalSelector.addGoal(4, new RangedBowAttackGoal<>(skel, 1.0, 20, MobAiConfig.SKELETON_FIRE_DISTANCE));
        }

        // AI-13: Creeper enhancements
        if (mob instanceof Creeper creeper && event.getLevel() instanceof ServerLevel sl) {
            MobAiSpecialHandlers.enhanceCreeper(creeper, sl);
        }
    }

    @SubscribeEvent
    public void onLivingTick(LivingEvent.LivingTickEvent event) {
        if (event.getEntity().level().isClientSide) return;
        if (event.getEntity() instanceof Mob mob && mob.getTags().contains(MobLoadoutHelper.TAG_SWAPPED)) {
            MobLoadoutHelper.tickRestore(mob);
        }
        if (event.getEntity() instanceof Creeper creeper) {
            MobAiSpecialHandlers.tickCreeper(creeper);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onLivingDeath(LivingDeathEvent event) {
        if (event.getEntity().level().isClientSide) return;
        if (event.getEntity() instanceof Mob mob) {
            MobAiGoals.BlockDigGoal.releaseAllForMob(mob);
            MobLoadoutHelper.restore(mob);
            if (mob.level() instanceof ServerLevel sl) {
                SiegeClusterCoordinator.releaseBuilder(sl, mob, mob.getTarget(), false);
                SiegeClusterCoordinator.releaseClimber(sl, mob, mob.getTarget(), 0);
                SiegeClusterCoordinator.releaseSapper(sl, mob, mob.getTarget());
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onLivingDrops(LivingDropsEvent event) {
        if (event.getEntity().level().isClientSide) return;
        if (event.getEntity() instanceof Mob mob) {
            MobAiGoals.BlockDigGoal.releaseAllForMob(mob);
            MobLoadoutHelper.restore(mob);
        }
    }
}
