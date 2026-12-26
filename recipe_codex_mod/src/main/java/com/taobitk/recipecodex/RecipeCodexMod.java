package com.taobitk.recipecodex;

import net.darkhax.gamestages.GameStageHelper;
import net.darkhax.gamestages.data.IStageData;
import net.darkhax.gamestages.event.GameStageEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.HashSet;
import java.util.Set;

@Mod(RecipeCodexMod.MODID)
public class RecipeCodexMod {
    public static final String MODID = "recipe_codex";
    private static final String PROTOCOL = "1";

    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MODID);
    public static final RegistryObject<Item> RECIPE_CODEX = ITEMS.register("recipe_codex", RecipeCodexItem::new);

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(MODID, "main"),
            () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals
    );

    public RecipeCodexMod() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        ITEMS.register(modBus);
        modBus.addListener(this::addCreative);

        int id = 0;
        CHANNEL.messageBuilder(SyncStagesPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SyncStagesPacket::encode)
                .decoder(SyncStagesPacket::decode)
                .consumerMainThread(SyncStagesPacket::handle)
                .add();

        CodexCatalog.load();
        SkillCatalog.load();
        MinecraftForge.EVENT_BUS.register(this);
    }

    private void addCreative(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(RECIPE_CODEX.get());
        }
    }

    @SubscribeEvent
    public void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            syncPlayerStages(sp);
        }
    }

    @SubscribeEvent
    public void onStageAdded(GameStageEvent.Added event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            syncPlayerStages(sp);
        }
    }

    @SubscribeEvent
    public void onStageRemoved(GameStageEvent.Removed event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            syncPlayerStages(sp);
        }
    }

    @SubscribeEvent
    public void onStageCleared(GameStageEvent.Cleared event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            syncPlayerStages(sp);
        }
    }

    public static void syncPlayerStages(ServerPlayer sp) {
        Set<String> stages = new HashSet<>();
        try {
            IStageData data = GameStageHelper.getPlayerData(sp);
            if (data != null) {
                stages.addAll(data.getStages());
            }
        } catch (Throwable ignored) {}
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), new SyncStagesPacket(stages));
    }
}
