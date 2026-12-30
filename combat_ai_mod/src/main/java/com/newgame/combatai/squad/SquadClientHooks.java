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
import yesman.epicfight.particle.EpicFightParticles;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-only keybind (unbound by default), GUI launcher, and synced ally entityId cache
 * so SquadAttackSpeedMixin maintains 1.8x speed regardless of custom soldier names.
 */
public class SquadClientHooks {
    public static final Set<Integer> SYNCED_ALLY_IDS = ConcurrentHashMap.newKeySet();
    public static final Set<Integer> SYNCED_STYLE02_IDS = ConcurrentHashMap.newKeySet();
    public static final Set<Integer> SYNCED_STYLE03_IDS = ConcurrentHashMap.newKeySet();
    // entityId -> S3 speed level (0..3) only for unlocked S3 allies; absent means locked S3
    public static final java.util.Map<Integer, Integer> SYNCED_S3_SPEED = new ConcurrentHashMap<>();
    // entityId -> 4-bit visual armor hide mask (bit0=HEAD, bit1=CHEST, bit2=LEGS, bit3=FEET)
    public static final java.util.Map<Integer, Integer> SYNCED_ARMOR_HIDE = new ConcurrentHashMap<>();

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

    public static void setSyncedAllyIds(List<Integer> ids, List<Integer> style02Ids, List<Integer> style03Ids,
                                        java.util.Map<Integer, Integer> s3SpeedMap,
                                        java.util.Map<Integer, Integer> armorHideMap) {
        SYNCED_ALLY_IDS.clear();
        SYNCED_ALLY_IDS.addAll(ids);
        SYNCED_STYLE02_IDS.clear();
        SYNCED_STYLE02_IDS.addAll(style02Ids);
        SYNCED_STYLE03_IDS.clear();
        SYNCED_STYLE03_IDS.addAll(style03Ids);
        SYNCED_S3_SPEED.clear();
        if (s3SpeedMap != null) SYNCED_S3_SPEED.putAll(s3SpeedMap);
        SYNCED_ARMOR_HIDE.clear();
        if (armorHideMap != null) SYNCED_ARMOR_HIDE.putAll(armorHideMap);
    }

    public static int getSyncedArmorHideMask(int entityId) {
        return SYNCED_ARMOR_HIDE.getOrDefault(entityId, 0);
    }

    public static int getSyncedS3SpeedLv(int entityId) {
        return SYNCED_S3_SPEED.getOrDefault(entityId, -1);
    }

    public static boolean isSyncedAlly(int entityId) {
        return SYNCED_ALLY_IDS.contains(entityId);
    }

    public static boolean isSyncedStyle02(int entityId) {
        return SYNCED_STYLE02_IDS.contains(entityId);
    }

    public static boolean isSyncedStyle03(int entityId) {
        return SYNCED_STYLE03_IDS.contains(entityId);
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

    public static void openRosterScreen(int maxSoldiers, String originClass, float bgRange, float flRange,
                                        List<SquadNetwork.SoldierDTO> soldiers) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof SquadRosterScreen cur) {
            cur.updateData(maxSoldiers, originClass, bgRange, flRange, soldiers);
            return;
        }
        mc.setScreen(new SquadRosterScreen(maxSoldiers, originClass, bgRange, flRange, soldiers));
    }

    public static void spawnAfterimage(int entityId, double x, double y, double z) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        mc.level.addParticle(
                EpicFightParticles.WHITE_AFTERIMAGE.get(),
                x, y, z,
                Double.longBitsToDouble(entityId), 0.0, 0.0
        );
    }
}
