package com.newgame.combatai.squad;

import com.mojang.blaze3d.platform.InputConstants;
import com.newgame.combatai.roster.SoldierContainerScreen;
import com.newgame.combatai.roster.SquadMenus;
import com.newgame.combatai.roster.SquadRosterScreen;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-only keybind (unbound by default), GUI launcher, and synced ally entityId cache
 * so SquadAttackSpeedMixin maintains 1.8x speed regardless of custom soldier names.
 */
public class SquadClientHooks {
    public static final Set<Integer> SYNCED_ALLY_IDS = ConcurrentHashMap.newKeySet();

    public static final KeyMapping OPEN_GUI_KEY = new KeyMapping(
            "key.combat_ai_mod.squad_gui",
            InputConstants.Type.KEYSYM,
            InputConstants.UNKNOWN.getValue(),
            "key.categories.combat_ai_mod"
    );

    public static void initClient() {
        var modBus = FMLJavaModLoadingContext.get().getModEventBus();
        modBus.addListener(SquadClientHooks::onRegisterKeys);
        modBus.addListener(SquadClientHooks::onClientSetup);
        MinecraftForge.EVENT_BUS.addListener(SquadClientHooks::onClientTick);
    }

    private static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> MenuScreens.register(SquadMenus.SOLDIER_MENU.get(), SoldierContainerScreen::new));
    }

    public static void setSyncedAllyIds(List<Integer> ids) {
        SYNCED_ALLY_IDS.clear();
        SYNCED_ALLY_IDS.addAll(ids);
    }

    public static boolean isSyncedAlly(int entityId) {
        return SYNCED_ALLY_IDS.contains(entityId);
    }

    private static void onRegisterKeys(RegisterKeyMappingsEvent event) {
        event.register(OPEN_GUI_KEY);
    }

    private static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null) return;
        while (OPEN_GUI_KEY.consumeClick()) {
            SquadNetwork.CHANNEL.sendToServer(new SquadNetwork.C2SRequestOpenGui());
        }
    }

    public static void openRosterScreen(int maxSoldiers, float bgRange, float flRange,
                                        List<SquadNetwork.SoldierDTO> soldiers) {
        Minecraft.getInstance().setScreen(new SquadRosterScreen(maxSoldiers, bgRange, flRange, soldiers));
    }
}
