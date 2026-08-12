package com.taobitk.originstats.network;

import com.taobitk.originstats.OriginStatsMod;
import com.taobitk.originstats.capability.PlayerStatsProvider;
import com.taobitk.originstats.stats.EvolutionConfigLoader;
import com.taobitk.originstats.stats.EvolutionDefinition;
import com.taobitk.originstats.stats.StatConfigLoader;
import com.taobitk.originstats.stats.StatDefinition;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.function.Supplier;

public class EvolvePacket {
    private final String targetClass;

    public EvolvePacket(String targetClass) {
        this.targetClass = targetClass;
    }

    public EvolvePacket(FriendlyByteBuf buf) {
        this.targetClass = buf.readUtf(256);
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeUtf(this.targetClass, 256);
    }

    public static void handle(EvolvePacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player == null)
                return;

            EvolutionDefinition evo = EvolutionConfigLoader.getEvolution(msg.targetClass);
            if (evo == null) {
                player.sendSystemMessage(
                        Component.literal("§c[OriginStats] Không tìm thấy cấu hình cho class: " + msg.targetClass));
                return;
            }

            player.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(cap -> {
                // 1. Kiểm tra Max Stats yêu cầu
                if (evo.getRequiredStatsMaxed() != null) {
                    for (String statId : evo.getRequiredStatsMaxed()) {
                        StatDefinition def = StatConfigLoader.getStat(statId);
                        if (def != null) {
                            if (cap.getStatLevel(statId) < def.getMaxLevel()) {
                                player.sendSystemMessage(
                                        Component.literal("§c[OriginStats] Bạn chưa nâng max chỉ số " + def.getName()
                                                + " (" + cap.getStatLevel(statId) + "/" + def.getMaxLevel() + ")!"));
                                return;
                            }
                        }
                    }
                }

                // 2. Kiểm tra Vật Phẩm yêu cầu
                if (evo.getRequiredItems() != null) {
                    Inventory inv = player.getInventory();
                    for (EvolutionDefinition.ItemRequirement req : evo.getRequiredItems()) {
                        ResourceLocation itemRl = new ResourceLocation(req.getItem());
                        Item targetItem = ForgeRegistries.ITEMS.getValue(itemRl);
                        if (targetItem == null)
                            continue;

                        int available = 0;
                        for (int i = 0; i < inv.getContainerSize(); i++) {
                            ItemStack stack = inv.getItem(i);
                            if (stack.getItem() == targetItem) {
                                available += stack.getCount();
                            }
                        }

                        if (available < req.getCount()) {
                            player.sendSystemMessage(Component.literal("§c[OriginStats] Bạn không đủ " + req.getCount()
                                    + "x " + targetItem.getDescription().getString() + " (Hiện có: " + available
                                    + ")!"));
                            return;
                        }
                    }

                    // Trừ vật phẩm
                    for (EvolutionDefinition.ItemRequirement req : evo.getRequiredItems()) {
                        ResourceLocation itemRl = new ResourceLocation(req.getItem());
                        Item targetItem = ForgeRegistries.ITEMS.getValue(itemRl);
                        if (targetItem == null)
                            continue;

                        int remainingToRemove = req.getCount();
                        for (int i = 0; i < inv.getContainerSize(); i++) {
                            ItemStack stack = inv.getItem(i);
                            if (stack.getItem() == targetItem) {
                                int count = stack.getCount();
                                if (count <= remainingToRemove) {
                                    remainingToRemove -= count;
                                    inv.setItem(i, ItemStack.EMPTY);
                                } else {
                                    stack.shrink(remainingToRemove);
                                    remainingToRemove = 0;
                                    break;
                                }
                            }
                            if (remainingToRemove <= 0)
                                break;
                        }
                    }
                }

                // 3. Tiến hóa thành công!
                cap.setEvolvedClass(evo.getTargetClass());
                // cap.clearStatLevels(player); // Giữ nguyên toàn bộ chỉ số đã nâng ở Tier 1!
                cap.setQuestPointsEarned(0); // Reset điểm quest tích lũy về 0 cho hệ thống nhiệm vụ Tier 2 mới
                cap.setStatPoints(0); // Reset điểm SP thừa về 0 cho hệ thống nhiệm vụ Tier 2 mới
                cap.rollNewQuests(evo.getTargetClass());
                OriginStatsMod.syncPlayerStats(player);
                player.sendSystemMessage(
                        Component.literal("§a§l★ CHÚC MỪNG! Bạn đã tiến hóa thành công lên " + evo.getName() + "! ★"));

                // Auto grant GameStage cho Class tiến hóa
                if (player.getServer() != null) {
                    String stageCmd = "gamestage add " + player.getScoreboardName() + " stage_" + evo.getTargetClass();
                    player.getServer().getCommands().performPrefixedCommand(
                            player.getServer().createCommandSourceStack().withPermission(4), stageCmd);
                }

                // 4. Thưởng Kỹ Năng Đột Phá qua Lệnh Chuẩn SkillTree
                if (player.getServer() != null) {
                    if (evo.getRewardSkills() != null) {
                        for (String rawEntry : evo.getRewardSkills()) {
                            String tree = "dodge_parry_reward:passive";
                            String skill = rawEntry;
                            if (rawEntry.contains("|")) {
                                String[] parts = rawEntry.split("\\|");
                                tree = parts[0];
                                skill = parts[1];
                            } else if (rawEntry.startsWith("wom:") || rawEntry.startsWith("epicfight:")
                                    || rawEntry.startsWith("efn:")) {
                                tree = "epicskills:battleborn";
                            }
                            String cmd1 = "skilltree unlock " + player.getScoreboardName() + " " + tree + " " + skill
                                    + " true";
                            String cmd2 = "epicfight skill add " + player.getScoreboardName() + " " + skill;
                            player.getServer().getCommands().performPrefixedCommand(
                                    player.getServer().createCommandSourceStack().withPermission(4),
                                    cmd1);
                            player.getServer().getCommands().performPrefixedCommand(
                                    player.getServer().createCommandSourceStack().withPermission(4),
                                    cmd2);
                        }
                    }
                    if (evo.getRewardCommands() != null) {
                        for (String cmdTemplate : evo.getRewardCommands()) {
                            String cmd = cmdTemplate.replace("{player}", player.getScoreboardName());
                            player.getServer().getCommands().performPrefixedCommand(
                                    player.getServer().createCommandSourceStack().withPermission(4),
                                    cmd);
                        }
                    }
                }
            });
        });
        ctx.setPacketHandled(true);
    }
}
