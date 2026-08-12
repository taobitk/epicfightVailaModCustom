package com.taobitk.originstats.network;

import com.taobitk.originstats.OriginStatsMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

public class NetworkHandler {
        private static final String PROTOCOL_VERSION = "1";
        public static final SimpleChannel INSTANCE = NetworkRegistry.newSimpleChannel(
                        new ResourceLocation(OriginStatsMod.MOD_ID, "main"),
                        () -> PROTOCOL_VERSION,
                        PROTOCOL_VERSION::equals,
                        PROTOCOL_VERSION::equals);

        private static int packetId = 0;

        public static void register() {
                INSTANCE.messageBuilder(UpgradeStatPacket.class, packetId++, NetworkDirection.PLAY_TO_SERVER)
                                .encoder(UpgradeStatPacket::encode)
                                .decoder(UpgradeStatPacket::new)
                                .consumerMainThread(UpgradeStatPacket::handle)
                                .add();

                INSTANCE.messageBuilder(SyncStatsPacket.class, packetId++, NetworkDirection.PLAY_TO_CLIENT)
                                .encoder(SyncStatsPacket::encode)
                                .decoder(SyncStatsPacket::new)
                                .consumerMainThread(SyncStatsPacket::handle)
                                .add();

                INSTANCE.messageBuilder(RequestSyncPacket.class, packetId++, NetworkDirection.PLAY_TO_SERVER)
                                .encoder(RequestSyncPacket::encode)
                                .decoder(RequestSyncPacket::new)
                                .consumerMainThread(RequestSyncPacket::handle)
                                .add();

                INSTANCE.messageBuilder(EvolvePacket.class, packetId++, NetworkDirection.PLAY_TO_SERVER)
                                .encoder(EvolvePacket::encode)
                                .decoder(EvolvePacket::new)
                                .consumerMainThread(EvolvePacket::handle)
                                .add();

                INSTANCE.messageBuilder(SyncManaPacket.class, packetId++, NetworkDirection.PLAY_TO_CLIENT)
                                .encoder(SyncManaPacket::encode)
                                .decoder(SyncManaPacket::new)
                                .consumerMainThread(SyncManaPacket::handle)
                                .add();

                INSTANCE.messageBuilder(UpdateElementalWeightPacket.class, packetId++, NetworkDirection.PLAY_TO_SERVER)
                                .encoder(UpdateElementalWeightPacket::encode)
                                .decoder(UpdateElementalWeightPacket::new)
                                .consumerMainThread(UpdateElementalWeightPacket::handle)
                                .add();

                INSTANCE.messageBuilder(UpdateSummonerSettingsPacket.class, packetId++, NetworkDirection.PLAY_TO_SERVER)
                                .encoder(UpdateSummonerSettingsPacket::encode)
                                .decoder(UpdateSummonerSettingsPacket::new)
                                .consumerMainThread(UpdateSummonerSettingsPacket::handle)
                                .add();

                INSTANCE.messageBuilder(UseActiveMagicSkillPacket.class, packetId++, NetworkDirection.PLAY_TO_SERVER)
                                .encoder(UseActiveMagicSkillPacket::encode)
                                .decoder(UseActiveMagicSkillPacket::new)
                                .consumerMainThread(UseActiveMagicSkillPacket::handle)
                                .add();

                INSTANCE.messageBuilder(UpdateMagicSkillSlotsPacket.class, packetId++, NetworkDirection.PLAY_TO_SERVER)
                                .encoder(UpdateMagicSkillSlotsPacket::encode)
                                .decoder(UpdateMagicSkillSlotsPacket::new)
                                .consumerMainThread(UpdateMagicSkillSlotsPacket::handle)
                                .add();

                INSTANCE.messageBuilder(UnlockPassiveSlotPacket.class, packetId++, NetworkDirection.PLAY_TO_SERVER)
                                .encoder(UnlockPassiveSlotPacket::encode)
                                .decoder(UnlockPassiveSlotPacket::new)
                                .consumerMainThread(UnlockPassiveSlotPacket::handle)
                                .add();

                INSTANCE.messageBuilder(TogglePassiveSkillPacket.class, packetId++, NetworkDirection.PLAY_TO_SERVER)
                                .encoder(TogglePassiveSkillPacket::encode)
                                .decoder(TogglePassiveSkillPacket::new)
                                .consumerMainThread(TogglePassiveSkillPacket::handle)
                                .add();

                INSTANCE.messageBuilder(SubmitQuestPacket.class, packetId++, NetworkDirection.PLAY_TO_SERVER)
                                .encoder(SubmitQuestPacket::encode)
                                .decoder(SubmitQuestPacket::new)
                                .consumerMainThread(SubmitQuestPacket::handle)
                                .add();

                INSTANCE.messageBuilder(ResetQuestsPacket.class, packetId++, NetworkDirection.PLAY_TO_SERVER)
                                .encoder(ResetQuestsPacket::encode)
                                .decoder(ResetQuestsPacket::new)
                                .consumerMainThread(ResetQuestsPacket::handle)
                                .add();
        }
}
