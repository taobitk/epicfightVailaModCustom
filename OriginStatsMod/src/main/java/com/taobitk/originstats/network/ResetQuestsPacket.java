package com.taobitk.originstats.network;

import com.taobitk.originstats.OriginStatsMod;
import com.taobitk.originstats.capability.PlayerStatsProvider;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class ResetQuestsPacket {

    public ResetQuestsPacket() {
    }

    public ResetQuestsPacket(FriendlyByteBuf buf) {
    }

    public void encode(FriendlyByteBuf buf) {
    }

    public static void handle(ResetQuestsPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player != null) {
                player.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(cap -> {
                    // Reset chủ động tiêu tốn 1 điểm Stat (nếu điểm stat >= 1)
                    if (cap.getStatPoints() >= 1) {
                        cap.setStatPoints(cap.getStatPoints() - 1);
                        String activeClass = OriginStatsMod.getPlayerEffectiveClass(player);
                        cap.rollNewQuests(activeClass);
                        player.displayClientMessage(Component.literal("§e🔄 Đã reset 3 Nhiệm Vụ mới (-1 Điểm Stat)"), true);
                        OriginStatsMod.syncPlayerStats(player);
                    } else {
                        player.displayClientMessage(Component.literal("§cKhông đủ điểm Stat để Reset (Cần 1 Điểm Stat)!"), true);
                    }
                });
            }
        });
        ctx.setPacketHandled(true);
    }
}
