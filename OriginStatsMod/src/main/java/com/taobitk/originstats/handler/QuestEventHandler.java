package com.taobitk.originstats.handler;

import com.taobitk.originstats.OriginStatsMod;
import com.taobitk.originstats.capability.PlayerStatsProvider;
import com.taobitk.originstats.stats.QuestConfigLoader;
import com.taobitk.originstats.stats.QuestDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

@Mod.EventBusSubscriber(modid = "originstats", bus = Mod.EventBusSubscriber.Bus.FORGE)
public class QuestEventHandler {

    @SubscribeEvent
    public static void onMobKilled(LivingDeathEvent event) {
        if (event.getEntity() == null || event.getSource() == null) return;
        LivingEntity victim = event.getEntity();
        if (victim instanceof Player || victim.level() == null || victim.level().isClientSide()) return;

        Entity killer = event.getSource().getEntity();
        if (killer instanceof ServerPlayer player) {
            ResourceLocation victimRl = ForgeRegistries.ENTITY_TYPES.getKey(victim.getType());
            if (victimRl == null) return;
            String mobId = victimRl.toString();

            player.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(cap -> {
                boolean updated = false;

                // Check Slot 1
                if (!cap.isQuest1Completed() && !cap.getQuest1Id().isEmpty()) {
                    QuestDefinition q = QuestConfigLoader.getQuestById(cap.getQuest1Id());
                    if (q != null && "KILL_MOB".equalsIgnoreCase(q.getType()) && q.getTargetMob().equalsIgnoreCase(mobId)) {
                        cap.setQuest1Progress(cap.getQuest1Progress() + 1);
                        if (cap.getQuest1Progress() >= q.getRequiredAmount()) {
                            cap.setQuest1Completed(true);
                            int reward = q.getRewardPoints();
                            cap.setQuestPointsEarned(cap.getQuestPointsEarned() + reward);
                            cap.setStatPoints(cap.getStatPoints() + reward);
                        }
                        updated = true;
                    }
                }

                // Check Slot 2
                if (!cap.isQuest2Completed() && !cap.getQuest2Id().isEmpty()) {
                    QuestDefinition q = QuestConfigLoader.getQuestById(cap.getQuest2Id());
                    if (q != null && "KILL_MOB".equalsIgnoreCase(q.getType()) && q.getTargetMob().equalsIgnoreCase(mobId)) {
                        cap.setQuest2Progress(cap.getQuest2Progress() + 1);
                        if (cap.getQuest2Progress() >= q.getRequiredAmount()) {
                            cap.setQuest2Completed(true);
                            int reward = q.getRewardPoints();
                            cap.setQuestPointsEarned(cap.getQuestPointsEarned() + reward);
                            cap.setStatPoints(cap.getStatPoints() + reward);
                        }
                        updated = true;
                    }
                }

                // Check Slot 3
                if (!cap.isQuest3Completed() && !cap.getQuest3Id().isEmpty()) {
                    QuestDefinition q = QuestConfigLoader.getQuestById(cap.getQuest3Id());
                    if (q != null && "KILL_MOB".equalsIgnoreCase(q.getType()) && q.getTargetMob().equalsIgnoreCase(mobId)) {
                        cap.setQuest3Progress(cap.getQuest3Progress() + 1);
                        if (cap.getQuest3Progress() >= q.getRequiredAmount()) {
                            cap.setQuest3Completed(true);
                            int reward = q.getRewardPoints();
                            cap.setQuestPointsEarned(cap.getQuestPointsEarned() + reward);
                            cap.setStatPoints(cap.getStatPoints() + reward);
                        }
                        updated = true;
                    }
                }

                if (updated) {
                    cap.checkAutoResetQuests(OriginStatsMod.getPlayerEffectiveClass(player));
                    OriginStatsMod.syncPlayerStats(player);
                }
            });
        }
    }
}
