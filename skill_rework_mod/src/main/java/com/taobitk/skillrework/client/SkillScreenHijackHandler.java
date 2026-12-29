package com.taobitk.skillrework.client;

import com.taobitk.skillrework.SkillReworkMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import yesman.epicfight.client.gui.screen.SkillEditScreen;
import yesman.epicfight.client.world.capabilites.entitypatch.player.LocalPlayerPatch;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;

/**
 * Replaces Epic Fight's default SkillEditScreen with the spacious 3-column ModernSkillEditScreen.
 */
@Mod.EventBusSubscriber(modid = "skill_rework", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SkillScreenHijackHandler {
    private SkillScreenHijackHandler() {}

    @SubscribeEvent
    public static void onScreenOpening(ScreenEvent.Opening event) {
        if (!(event.getNewScreen() instanceof SkillEditScreen)) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return;
        LocalPlayerPatch patch = EpicFightCapabilities.getEntityPatch(player, LocalPlayerPatch.class);
        if (patch == null || patch.getSkillCapability() == null) return;
        event.setNewScreen(new ModernSkillEditScreen(player, patch.getSkillCapability()));
    }
}
