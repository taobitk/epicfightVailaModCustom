package com.taobitk.originstats.network;

import com.taobitk.originstats.OriginStatsMod;
import com.taobitk.originstats.capability.ManaProvider;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class UpdateElementalWeightPacket {
    private final String type; // element ID
    private final int delta; // +1 or -1

    public UpdateElementalWeightPacket(String type, int delta) {
        this.type = type;
        this.delta = delta;
    }

    public UpdateElementalWeightPacket(FriendlyByteBuf buf) {
        this.type = buf.readUtf(32);
        this.delta = buf.readInt();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeUtf(type, 32);
        buf.writeInt(delta);
    }

    public static void handle(UpdateElementalWeightPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player == null)
                return;

            player.getCapability(ManaProvider.MANA_CAPABILITY).ifPresent(cap -> {
                int current = cap.getWeight(msg.type);
                cap.setWeight(msg.type, current + msg.delta);
                OriginStatsMod.syncPlayerMana(player);
            });
        });
        ctx.setPacketHandled(true);
    }
}
