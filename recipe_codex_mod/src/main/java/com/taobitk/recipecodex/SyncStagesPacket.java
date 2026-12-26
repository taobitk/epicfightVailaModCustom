package com.taobitk.recipecodex;

import com.taobitk.recipecodex.client.ClientCodexState;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Supplier;

public class SyncStagesPacket {
    private final Set<String> stages;

    public SyncStagesPacket(Set<String> stages) {
        this.stages = stages;
    }

    public static void encode(SyncStagesPacket pkt, FriendlyByteBuf buf) {
        buf.writeVarInt(pkt.stages.size());
        for (String s : pkt.stages) {
            buf.writeUtf(s);
        }
    }

    public static SyncStagesPacket decode(FriendlyByteBuf buf) {
        int n = buf.readVarInt();
        Set<String> set = new HashSet<>(n);
        for (int i = 0; i < n; i++) {
            set.add(buf.readUtf());
        }
        return new SyncStagesPacket(set);
    }

    public static void handle(SyncStagesPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> ClientCodexState.updateStages(pkt.stages));
        ctx.get().setPacketHandled(true);
    }
}
