package com.taobitk.originstats.network;

import com.taobitk.originstats.capability.PlayerStatsProvider;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class UpdateMagicSkillSlotsPacket {
    private final int slotNumber; // 1 hoặc 2
    private final String skillId; // "fire", "frost", "truedmg", "steal"

    public UpdateMagicSkillSlotsPacket(int slotNumber, String skillId) {
        this.slotNumber = slotNumber;
        this.skillId = skillId;
    }

    public UpdateMagicSkillSlotsPacket(FriendlyByteBuf buf) {
        this.slotNumber = buf.readInt();
        this.skillId = buf.readUtf();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeInt(slotNumber);
        buf.writeUtf(skillId);
    }

    public static void handle(UpdateMagicSkillSlotsPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player == null) return;

            player.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(cap -> {
                if (msg.slotNumber == 1) {
                    cap.setActiveSkill1(msg.skillId);
                } else if (msg.slotNumber == 2) {
                    cap.setActiveSkill2(msg.skillId);
                } else if (msg.slotNumber == 3) {
                    cap.setPassiveSkill1(msg.skillId);
                } else if (msg.slotNumber == 4) {
                    cap.setPassiveSkill2(msg.skillId);
                } else if (msg.slotNumber == 5) {
                    cap.setPassiveSkill3(msg.skillId);
                }
                com.taobitk.originstats.OriginStatsMod.syncPlayerStats(player);
            });
        });
        ctx.setPacketHandled(true);
    }
}
