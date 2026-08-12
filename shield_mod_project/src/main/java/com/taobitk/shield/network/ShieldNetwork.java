package com.taobitk.shield.network;

import com.taobitk.shield.ShieldMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public class ShieldNetwork {
    private static final String PROTOCOL_VERSION = "1";
    public static final SimpleChannel INSTANCE = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(ShieldMod.MODID, "main"),
            () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals,
            PROTOCOL_VERSION::equals
    );

    private static int id = 0;

    public static void register() {
        INSTANCE.messageBuilder(SyncShieldPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SyncShieldPacket::encode)
                .decoder(SyncShieldPacket::new)
                .consumerMainThread(SyncShieldPacket::handle)
                .add();
    }

    public static void syncToPlayer(ServerPlayer player, double current, double max) {
        if (player != null && player.connection != null) {
            INSTANCE.send(PacketDistributor.PLAYER.with(() -> player), new SyncShieldPacket(current, max));
        }
    }
}
