package com.taobitk.originstats.network;

import com.taobitk.originstats.OriginStatsMod;
import com.taobitk.originstats.capability.PlayerStatsProvider;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class UnlockPassiveSlotPacket {
    public UnlockPassiveSlotPacket() {
    }

    public UnlockPassiveSlotPacket(FriendlyByteBuf buf) {
    }

    public void encode(FriendlyByteBuf buf) {
    }

    public static void handle(UnlockPassiveSlotPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player == null)
                return;

            player.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(cap -> {
                int currentSlots = cap.getUnlockedPassiveSlots();
                if (currentSlots < 3 && cap.getStatPoints() >= 10) {
                    cap.addStatPoints(-10); // Tiêu tốn 10 Stat Points
                    cap.setUnlockedPassiveSlots(currentSlots + 1);
                    player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                            SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1.0f, 1.2f);
                    OriginStatsMod.syncPlayerStats(player);
                }
            });
        });
        ctx.setPacketHandled(true);
    }
}
