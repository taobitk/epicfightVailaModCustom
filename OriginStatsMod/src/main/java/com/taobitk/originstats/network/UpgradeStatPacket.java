package com.taobitk.originstats.network;

import com.taobitk.originstats.OriginStatsMod;
import com.taobitk.originstats.capability.PlayerStatsProvider;
import com.taobitk.originstats.stats.StatConfigLoader;
import com.taobitk.originstats.stats.StatDefinition;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class UpgradeStatPacket {
    private final String statId;

    public UpgradeStatPacket(String statId) {
        this.statId = statId;
    }

    public UpgradeStatPacket(FriendlyByteBuf buf) {
        this.statId = buf.readUtf();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeUtf(this.statId);
    }

    public static void handle(UpgradeStatPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player == null)
                return;

            StatDefinition stat = StatConfigLoader.getStat(msg.statId);
            if (stat == null)
                return;

            player.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(cap -> {
                int currentLvl = cap.getStatLevel(stat.getId());
                if (stat.getMaxLevel() > 0 && currentLvl >= stat.getMaxLevel()) {
                    return; // Đã đạt max level
                }

                int cost = stat.getCostPerLevel();
                boolean paid = false;

                // CHỈ dùng Stat Points (SP) kiếm từ Nhiệm Vụ Class / Lệnh Admin
                if (cap.getStatPoints() >= cost) {
                    cap.setStatPoints(cap.getStatPoints() - cost);
                    paid = true;
                }

                if (paid) {
                    cap.setStatLevel(stat.getId(), currentLvl + 1);
                    cap.applyModifiers(player);

                    // Thực thi Reward Skills cấu hình từ stats.json
                    if (stat.getRewardSkills() != null && player.getServer() != null) {
                        for (String rawEntry : stat.getRewardSkills()) {
                            String tree = "dodge_parry_reward:passive";
                            String skill = rawEntry;
                            if (rawEntry.contains("|")) {
                                String[] parts = rawEntry.split("\\|");
                                tree = parts[0];
                                skill = parts[1];
                            } else if (rawEntry.startsWith("wom:") || rawEntry.startsWith("epicfight:") || rawEntry.startsWith("efn:")) {
                                tree = "epicskills:battleborn";
                            }
                            String cmd1 = "skilltree unlock " + player.getScoreboardName() + " " + tree + " " + skill + " true";
                            String cmd2 = "epicfight skill add " + player.getScoreboardName() + " " + skill;
                            player.getServer().getCommands().performPrefixedCommand(
                                    player.getServer().createCommandSourceStack().withPermission(4),
                                    cmd1);
                            player.getServer().getCommands().performPrefixedCommand(
                                    player.getServer().createCommandSourceStack().withPermission(4),
                                    cmd2);
                        }
                    }

                    // Thực thi Reward Commands cấu hình từ stats.json
                    if (stat.getRewardCommands() != null && player.getServer() != null) {
                        for (String cmdTemplate : stat.getRewardCommands()) {
                            String cmd = cmdTemplate.replace("{player}", player.getScoreboardName());
                            player.getServer().getCommands().performPrefixedCommand(
                                    player.getServer().createCommandSourceStack().withPermission(4),
                                    cmd);
                        }
                    }

                    // Sync lại Client
                    OriginStatsMod.syncPlayerStats(player);
                }
            });
        });
        ctx.setPacketHandled(true);
    }
}
