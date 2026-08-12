package com.taobitk.originstats.network;

import com.taobitk.originstats.OriginStatsMod;
import com.taobitk.originstats.capability.PlayerStatsProvider;
import com.taobitk.originstats.stats.QuestConfigLoader;
import com.taobitk.originstats.stats.QuestDefinition;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.function.Supplier;

public class SubmitQuestPacket {
    private final int slotIndex; // 0, 1, 2

    public SubmitQuestPacket(int slotIndex) {
        this.slotIndex = slotIndex;
    }

    public SubmitQuestPacket(FriendlyByteBuf buf) {
        this.slotIndex = buf.readInt();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeInt(this.slotIndex);
    }

    public static void handle(SubmitQuestPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player != null) {
                player.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(cap -> {
                    String activeClass = OriginStatsMod.getPlayerEffectiveClass(player);
                    String questId = "";
                    boolean isCompleted = false;

                    if (msg.slotIndex == 0) {
                        questId = cap.getQuest1Id();
                        isCompleted = cap.isQuest1Completed();
                    } else if (msg.slotIndex == 1) {
                        questId = cap.getQuest2Id();
                        isCompleted = cap.isQuest2Completed();
                    } else if (msg.slotIndex == 2) {
                        questId = cap.getQuest3Id();
                        isCompleted = cap.isQuest3Completed();
                    }

                    if (isCompleted || questId.isEmpty()) return;

                    QuestDefinition quest = QuestConfigLoader.getQuestById(questId);
                    if (quest == null) return;

                    if ("SUBMIT_ITEM".equalsIgnoreCase(quest.getType())) {
                        Item requiredItem = ForgeRegistries.ITEMS.getValue(new ResourceLocation(quest.getItem()));
                        if (requiredItem == null) return;

                        int reqAmount = quest.getRequiredAmount();
                        int countInInventory = 0;
                        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                            ItemStack stack = player.getInventory().getItem(i);
                            if (stack.getItem() == requiredItem) {
                                countInInventory += stack.getCount();
                            }
                        }

                        if (countInInventory >= reqAmount) {
                            // Deduct items from inventory
                            int remainingToDeduct = reqAmount;
                            for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                                ItemStack stack = player.getInventory().getItem(i);
                                if (stack.getItem() == requiredItem) {
                                    int toTake = Math.min(stack.getCount(), remainingToDeduct);
                                    stack.shrink(toTake);
                                    remainingToDeduct -= toTake;
                                    if (remainingToDeduct <= 0) break;
                                }
                            }

                            // Mark completed
                            if (msg.slotIndex == 0) cap.setQuest1Completed(true);
                            else if (msg.slotIndex == 1) cap.setQuest2Completed(true);
                            else if (msg.slotIndex == 2) cap.setQuest3Completed(true);

                            // Award points
                            int reward = quest.getRewardPoints();
                            cap.setQuestPointsEarned(cap.getQuestPointsEarned() + reward);
                            cap.setStatPoints(cap.getStatPoints() + reward);
                            player.displayClientMessage(Component.literal("§a✔ Hoàn thành " + quest.getName() + "! Nhận +" + reward + " Điểm Stat"), true);

                            // Check auto reset
                            cap.checkAutoResetQuests(activeClass);
                            OriginStatsMod.syncPlayerStats(player);
                        }
                    } else if ("KILL_MOB".equalsIgnoreCase(quest.getType())) {
                        // If progress reached required amount, allow claiming
                        int progress = 0;
                        if (msg.slotIndex == 0) progress = cap.getQuest1Progress();
                        else if (msg.slotIndex == 1) progress = cap.getQuest2Progress();
                        else if (msg.slotIndex == 2) progress = cap.getQuest3Progress();

                        if (progress >= quest.getRequiredAmount()) {
                            if (msg.slotIndex == 0) cap.setQuest1Completed(true);
                            else if (msg.slotIndex == 1) cap.setQuest2Completed(true);
                            else if (msg.slotIndex == 2) cap.setQuest3Completed(true);

                            int reward = quest.getRewardPoints();
                            cap.setQuestPointsEarned(cap.getQuestPointsEarned() + reward);
                            cap.setStatPoints(cap.getStatPoints() + reward);
                            player.displayClientMessage(Component.literal("§a✔ Hoàn thành " + quest.getName() + "! Nhận +" + reward + " Điểm Stat"), true);

                            cap.checkAutoResetQuests(activeClass);
                            OriginStatsMod.syncPlayerStats(player);
                        }
                    } else if ("SUBMIT_XP".equalsIgnoreCase(quest.getType())) {
                        int reqAmount = quest.getRequiredAmount();
                        if (player.totalExperience >= reqAmount) {
                            player.giveExperiencePoints(-reqAmount);

                            if (msg.slotIndex == 0) cap.setQuest1Completed(true);
                            else if (msg.slotIndex == 1) cap.setQuest2Completed(true);
                            else if (msg.slotIndex == 2) cap.setQuest3Completed(true);

                            int reward = quest.getRewardPoints();
                            cap.setQuestPointsEarned(cap.getQuestPointsEarned() + reward);
                            cap.setStatPoints(cap.getStatPoints() + reward);
                            player.displayClientMessage(Component.literal("§a✔ Hoàn thành " + quest.getName() + "! Nhận +" + reward + " Điểm Stat"), true);

                            cap.checkAutoResetQuests(activeClass);
                            OriginStatsMod.syncPlayerStats(player);
                        } else {
                            player.displayClientMessage(Component.literal("§c❌ Bạn không có đủ " + reqAmount + " điểm XP để nộp!"), true);
                        }
                    }
                });
            }
        });
        ctx.setPacketHandled(true);
    }
}
