package com.taobitk.originstats.network;

import com.taobitk.originstats.OriginStatsMod;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class RequestSyncPacket {

    public RequestSyncPacket() {
    }

    public RequestSyncPacket(FriendlyByteBuf buf) {
    }

    public void encode(FriendlyByteBuf buf) {
    }

    public static void handle(RequestSyncPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player != null) {
                OriginStatsMod.syncPlayerStats(player);
            }
        });
        ctx.setPacketHandled(true);
    }
}
