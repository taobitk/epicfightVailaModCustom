package com.taobitk.bosscompass;

import com.mojang.datafixers.util.Pair;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraftforge.network.NetworkEvent;

/**
 * Client -> Server packet asking the server to locate the nearest instance
 * of the chosen boss structure in the Overworld.
 */
public class LocateBossPacket {

    private final String structureId;

    public LocateBossPacket(String structureId) {
        this.structureId = structureId;
    }

    public static void encode(LocateBossPacket msg, FriendlyByteBuf buf) {
        buf.writeUtf(msg.structureId, 128);
    }

    public static LocateBossPacket decode(FriendlyByteBuf buf) {
        return new LocateBossPacket(buf.readUtf(128));
    }

    public static void handle(LocateBossPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player == null) return;

            BossCatalog.Entry entry = BossCatalog.findByStructure(msg.structureId);
            if (entry == null) return;

            ServerLevel level = player.serverLevel();
            if (!level.dimension().equals(Level.OVERWORLD)) {
                player.sendSystemMessage(Component.literal("§c[La Bàn Boss] Chỉ sử dụng được tại Overworld!"));
                return;
            }

            try {
                Registry<Structure> reg = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
                ResourceKey<Structure> key = ResourceKey.create(Registries.STRUCTURE, new ResourceLocation(entry.structureId()));
                var holderOpt = reg.getHolder(key);
                if (holderOpt.isEmpty()) {
                    player.sendSystemMessage(Component.literal("§c[La Bàn Boss] Không tìm thấy dữ liệu công trình: " + entry.structureId()));
                    return;
                }

                Holder<Structure> holder = holderOpt.get();
                HolderSet<Structure> holderSet = HolderSet.direct(List.of(holder));
                Pair<BlockPos, Holder<Structure>> pair = level.getChunkSource().getGenerator()
                        .findNearestMapStructure(level, holderSet, player.blockPosition(), 350, false);

                if (pair == null) {
                    player.sendSystemMessage(Component.literal("§c[La Bàn Boss] Chưa tìm thấy " + entry.displayName() + " trong bán kính 5,600 block."));
                    level.playSound(null, player.blockPosition(), SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.PLAYERS, 0.8f, 0.7f);
                    return;
                }

                BlockPos pos = pair.getFirst();
                int dx = pos.getX() - player.blockPosition().getX();
                int dz = pos.getZ() - player.blockPosition().getZ();
                int dist = (int) Math.round(Math.sqrt((double) dx * dx + (double) dz * dz));

                ChatFormatting accent = entry.legendary() ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GOLD;
                String tierTag = entry.legendary() ? "[Huyền Thoại]" : "[Sử Thi]";
                player.sendSystemMessage(
                        Component.literal("[La Bàn Boss] ").withStyle(ChatFormatting.AQUA)
                                .append(Component.literal(tierTag + " " + entry.displayName()).withStyle(accent, ChatFormatting.BOLD))
                                .append(Component.literal(" | ").withStyle(ChatFormatting.GRAY))
                                .append(Component.literal("X=" + pos.getX() + ", Z=" + pos.getZ()).withStyle(ChatFormatting.GREEN))
                                .append(Component.literal(" (cách " + dist + " block)").withStyle(ChatFormatting.GRAY))
                );
                level.playSound(null, player.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.9f, 1.15f);
            } catch (Exception ex) {
                player.sendSystemMessage(Component.literal("§c[La Bàn Boss] Lỗi dò tìm: " + ex.getMessage()));
            }
        });
        ctx.setPacketHandled(true);
    }
}
