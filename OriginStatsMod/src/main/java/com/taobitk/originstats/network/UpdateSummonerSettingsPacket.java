package com.taobitk.originstats.network;

import com.taobitk.originstats.OriginStatsMod;
import com.taobitk.originstats.capability.PlayerStatsProvider;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class UpdateSummonerSettingsPacket {
    private final int settingType; // 0 = TeleportDist, 1 = FollowMode, 2 = CombatStance, 3=Zombie, 4=Skel, 5=WitherSkel, 6=Piglin, 7=Armor, 8=Mainhand, 9=Offhand
    private final int value;

    public UpdateSummonerSettingsPacket(int settingType, int value) {
        this.settingType = settingType;
        this.value = value;
    }

    public UpdateSummonerSettingsPacket(FriendlyByteBuf buf) {
        this.settingType = buf.readInt();
        this.value = buf.readInt();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeInt(this.settingType);
        buf.writeInt(this.value);
    }

    public static void handle(UpdateSummonerSettingsPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player != null) {
                player.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(cap -> {
                    int countLvl = cap.getStatLevel("summoner_pet_count");
                    int maxMinionCount = Math.min(3, 1 + countLvl); // Base 1 con, max 3 con

                    // Tự động siết chặt (Clamp) nếu tổng số đệ hiện tại bị lỗi/bị dư vượt quá maxMinionCount
                    int currentTotal = cap.getSummonerZombieCount() + cap.getSummonerSkeletonCount() + cap.getSummonerWitherSkeletonCount() + cap.getSummonerPiglinBruteCount();
                    while (currentTotal > maxMinionCount) {
                        if (cap.getSummonerPiglinBruteCount() > 0) {
                            cap.setSummonerPiglinBruteCount(cap.getSummonerPiglinBruteCount() - 1);
                        } else if (cap.getSummonerWitherSkeletonCount() > 0) {
                            cap.setSummonerWitherSkeletonCount(cap.getSummonerWitherSkeletonCount() - 1);
                        } else if (cap.getSummonerSkeletonCount() > 0) {
                            cap.setSummonerSkeletonCount(cap.getSummonerSkeletonCount() - 1);
                        } else if (cap.getSummonerZombieCount() > 0) {
                            cap.setSummonerZombieCount(cap.getSummonerZombieCount() - 1);
                        } else {
                            break;
                        }
                        currentTotal--;
                    }

                    if (msg.settingType == 0) {
                        cap.setSummonerTeleportDist(cap.getSummonerTeleportDist() + msg.value);
                    } else if (msg.settingType == 1) {
                        cap.setSummonerFollowMode(msg.value);
                    } else if (msg.settingType == 2) {
                        cap.setSummonerCombatStance(msg.value);
                    } else if (msg.settingType == 3) {
                        if (msg.value > 0) {
                            if (currentTotal < maxMinionCount) cap.setSummonerZombieCount(cap.getSummonerZombieCount() + 1);
                        } else {
                            cap.setSummonerZombieCount(Math.max(0, cap.getSummonerZombieCount() - 1));
                        }
                    } else if (msg.settingType == 4) {
                        if (msg.value > 0) {
                            if (currentTotal < maxMinionCount) cap.setSummonerSkeletonCount(cap.getSummonerSkeletonCount() + 1);
                        } else {
                            cap.setSummonerSkeletonCount(Math.max(0, cap.getSummonerSkeletonCount() - 1));
                        }
                    } else if (msg.settingType == 5) {
                        if (msg.value > 0) {
                            if (currentTotal < maxMinionCount) cap.setSummonerWitherSkeletonCount(cap.getSummonerWitherSkeletonCount() + 1);
                        } else {
                            cap.setSummonerWitherSkeletonCount(Math.max(0, cap.getSummonerWitherSkeletonCount() - 1));
                        }
                    } else if (msg.settingType == 6) {
                        if (msg.value > 0) {
                            if (currentTotal < maxMinionCount) cap.setSummonerPiglinBruteCount(cap.getSummonerPiglinBruteCount() + 1);
                        } else {
                            cap.setSummonerPiglinBruteCount(Math.max(0, cap.getSummonerPiglinBruteCount() - 1));
                        }
                    } else if (msg.settingType == 7) {
                        cap.setSummonerSelectedArmor(msg.value);
                    } else if (msg.settingType == 8) {
                        cap.setSummonerSelectedMainhand(msg.value);
                    } else if (msg.settingType == 9) {
                        cap.setSummonerSelectedOffhand(msg.value);
                    }
                    OriginStatsMod.syncPlayerStats(player);
                });
            }
        });
        ctx.setPacketHandled(true);
    }
}
