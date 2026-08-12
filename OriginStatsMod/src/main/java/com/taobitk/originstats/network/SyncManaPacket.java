package com.taobitk.originstats.network;

import com.taobitk.originstats.capability.ManaProvider;
import net.minecraft.client.Minecraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

public class SyncManaPacket {
    private final float currentMana;
    private final float maxMana;
    private final Map<String, Integer> elementWeights;

    public SyncManaPacket(float currentMana, float maxMana, Map<String, Integer> elementWeights) {
        this.currentMana = currentMana;
        this.maxMana = maxMana;
        this.elementWeights = elementWeights != null ? elementWeights : new HashMap<>();
    }

    public SyncManaPacket(FriendlyByteBuf buf) {
        this.currentMana = buf.readFloat();
        this.maxMana = buf.readFloat();
        this.elementWeights = new HashMap<>();
        int count = buf.readVarInt();
        for (int i = 0; i < count; i++) {
            String key = buf.readUtf(32);
            int val = buf.readVarInt();
            this.elementWeights.put(key, val);
        }
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeFloat(currentMana);
        buf.writeFloat(maxMana);
        int size = elementWeights != null ? elementWeights.size() : 0;
        buf.writeVarInt(size);
        if (elementWeights != null) {
            for (Map.Entry<String, Integer> entry : elementWeights.entrySet()) {
                if (entry != null && entry.getKey() != null && entry.getValue() != null) {
                    buf.writeUtf(entry.getKey(), 32);
                    buf.writeVarInt(entry.getValue());
                }
            }
        }
    }

    public static void handle(SyncManaPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientManaCache.update(msg)));
        ctx.setPacketHandled(true);
    }

    public static class ClientManaCache {
        private static float currentMana = 100.0f;
        private static float maxMana = 100.0f;
        private static final Map<String, Integer> elementWeights = new HashMap<>();

        public static void update(SyncManaPacket msg) {
            currentMana = msg.currentMana;
            maxMana = msg.maxMana;
            elementWeights.clear();
            elementWeights.putAll(msg.elementWeights);

            if (Minecraft.getInstance().player != null) {
                Minecraft.getInstance().player.getCapability(ManaProvider.MANA_CAPABILITY).ifPresent(cap -> {
                    cap.setCurrentMana(msg.currentMana);
                    cap.setMaxMana(msg.maxMana);
                    for (Map.Entry<String, Integer> entry : msg.elementWeights.entrySet()) {
                        cap.setWeight(entry.getKey(), entry.getValue());
                    }
                });
            }
        }

        public static float getCurrentMana() {
            return currentMana;
        }

        public static float getMaxMana() {
            return maxMana;
        }

        public static int getWeight(String elementId) {
            return elementWeights.getOrDefault(elementId.toLowerCase(), 0);
        }
    }
}
