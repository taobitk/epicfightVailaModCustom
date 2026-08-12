package com.taobitk.shield.network;

import com.taobitk.shield.client.ClientShieldData;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class SyncShieldPacket {
    private final double currentShield;
    private final double maxShield;

    public SyncShieldPacket(double currentShield, double maxShield) {
        this.currentShield = currentShield;
        this.maxShield = maxShield;
    }

    public SyncShieldPacket(FriendlyByteBuf buf) {
        this.currentShield = buf.readDouble();
        this.maxShield = buf.readDouble();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeDouble(this.currentShield);
        buf.writeDouble(this.maxShield);
    }

    public static void handle(SyncShieldPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
                ClientShieldData.update(msg.currentShield, msg.maxShield);
            });
        });
        ctx.setPacketHandled(true);
    }
}
