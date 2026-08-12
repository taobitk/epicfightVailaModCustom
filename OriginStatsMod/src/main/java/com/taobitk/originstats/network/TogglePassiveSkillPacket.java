package com.taobitk.originstats.network;

import com.taobitk.originstats.OriginStatsMod;
import com.taobitk.originstats.capability.PlayerStatsProvider;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class TogglePassiveSkillPacket {
    private final String skillId;

    public TogglePassiveSkillPacket(String skillId) {
        this.skillId = skillId;
    }

    public TogglePassiveSkillPacket(FriendlyByteBuf buf) {
        this.skillId = buf.readUtf();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeUtf(skillId);
    }

    public static void handle(TogglePassiveSkillPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player == null)
                return;

            player.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(cap -> {
                boolean currentState = cap.isPassiveEquipped(msg.skillId);
                if (!currentState) {
                    if (cap.getPassiveSkill1().isEmpty())
                        cap.setPassiveSkill1(msg.skillId);
                    else if (cap.getUnlockedPassiveSlots() >= 2 && cap.getPassiveSkill2().isEmpty())
                        cap.setPassiveSkill2(msg.skillId);
                    else if (cap.getUnlockedPassiveSlots() >= 3 && cap.getPassiveSkill3().isEmpty())
                        cap.setPassiveSkill3(msg.skillId);
                } else {
                    if (msg.skillId.equalsIgnoreCase(cap.getPassiveSkill1()))
                        cap.setPassiveSkill1("");
                    if (msg.skillId.equalsIgnoreCase(cap.getPassiveSkill2()))
                        cap.setPassiveSkill2("");
                    if (msg.skillId.equalsIgnoreCase(cap.getPassiveSkill3()))
                        cap.setPassiveSkill3("");
                }
                OriginStatsMod.syncPlayerStats(player);
            });
        });
        ctx.setPacketHandled(true);
    }
}
