package com.taobitk.exp;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.UUID;

public class ExpManager {
    private static final Logger LOGGER = LogManager.getLogger();
    public static final String CUSTOM_XP_KEY = "custom_xp";

    public static double getCustomXp(ServerPlayer player) {
        if (player == null) return 0.0;
        return player.getPersistentData().getDouble(CUSTOM_XP_KEY);
    }

    public static void setCustomXp(ServerPlayer player, double value) {
        if (player == null) return;
        player.getPersistentData().putDouble(CUSTOM_XP_KEY, Math.max(0.0, value));
    }

    public static void syncCustomXp(ServerPlayer player, String reason) {
        if (player == null || player.connection == null) return;

        double customXp = getCustomXp(player);
        int newLevel = (int) Math.floor(customXp / 50.0);
        float newProgress = (float) ((customXp % 50.0) / 50.0);
        int totalExp = (int) Math.floor(customXp);

        player.experienceLevel = newLevel;
        player.experienceProgress = newProgress;
        player.totalExperience = totalExp;

        player.connection.send(new ClientboundSetExperiencePacket(newProgress, totalExp, newLevel));

        LOGGER.info("[ExpOverhaul] Sync ({}) | Player: {} | CustomXP: {} | Level: {} | Progress: {}% | TotalExp: {}",
                reason != null ? reason : "Update",
                player.getScoreboardName(),
                String.format("%.1f", customXp),
                newLevel,
                String.format("%.1f", newProgress * 100.0f),
                totalExp);
    }

    public static void addCustomXp(ServerPlayer player, double amount, String sourceInfo) {
        if (player == null || amount <= 0.0) return;

        double currentXp = getCustomXp(player);
        double newXp = currentXp + amount;
        setCustomXp(player, newXp);

        LOGGER.info("[ExpOverhaul] {} | Player: {} | Change: +{} XP | OldXP: {} -> NewXP: {}",
                sourceInfo,
                player.getScoreboardName(),
                String.format("%.1f", amount),
                String.format("%.1f", currentXp),
                String.format("%.1f", newXp));

        syncCustomXp(player, sourceInfo);
    }

    public static ServerPlayer getPetOwnerPlayer(Entity killer, MinecraftServer server) {
        if (killer == null || server == null) return null;

        try {
            CompoundTag nbt = killer.serializeNBT();

            // TH1: Mod Petting (ForgeData.ownerUUID string)
            if (nbt.contains("ForgeData")) {
                CompoundTag forgeData = nbt.getCompound("ForgeData");
                if (forgeData.contains("ownerUUID")) {
                    String ownerUuidStr = forgeData.getString("ownerUUID");
                    if (!ownerUuidStr.isEmpty()) {
                        UUID ownerUuid = UUID.fromString(ownerUuidStr);
                        ServerPlayer player = server.getPlayerList().getPlayer(ownerUuid);
                        if (player != null) return player;
                    }
                }
            }

            // TH2: Mod HumanCompanions / Vanilla Tameable (Root NBT Owner UUID)
            if (nbt.contains("Owner")) {
                UUID ownerUuid = nbt.getUUID("Owner");
                if (ownerUuid != null) {
                    ServerPlayer player = server.getPlayerList().getPlayer(ownerUuid);
                    if (player != null) return player;
                }
            }
        } catch (Exception e) {
            LOGGER.error("[ExpOverhaul] Error fetching pet owner: ", e);
        }

        return null;
    }
}
