package com.taobitk.exp;

import com.taobitk.exp.config.ExpConfigManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod(ExpOverhaulMod.MOD_ID)
public class ExpOverhaulMod {
    public static final String MOD_ID = "exp_overhaul";
    private static final Logger LOGGER = LogManager.getLogger();

    public ExpOverhaulMod() {
        FMLJavaModLoadingContext.get().getModEventBus().addListener(this::setup);
        MinecraftForge.EVENT_BUS.register(this);
    }

    private void setup(final FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            ExpConfigManager.loadConfig();
            LOGGER.info("[ExpOverhaul] Initialized Taobitk EXP Overhaul Mod successfully.");
        });
    }

    @SubscribeEvent
    public void onEnderDragonDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof EnderDragon dragon && !dragon.level().isClientSide()) {
            var server = dragon.getServer();
            if (server != null) {
                for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                    if (player.distanceToSqr(dragon) < 10000.0) { // Within 100 blocks
                        player.giveExperiencePoints(500);
                        player.sendSystemMessage(net.minecraft.network.chat.Component.literal("§a[Hệ Thống] Bạn nhận được 500 XP từ việc đánh bại Rồng Ender!"));
                        LOGGER.info("[ExpOverhaul] Ender Dragon Reward | Player: {} | +500 EXP", player.getScoreboardName());
                    }
                }
            }
        }
    }
}
