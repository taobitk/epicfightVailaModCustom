package com.taobitk.efxplayerrevert;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;
import yesman.epicfight.api.forgeevent.WeaponCapabilityPresetRegistryEvent;
import yesman.epicfight.world.capabilities.item.WeaponCapabilityPresets;

/**
 * Reverts base Epic Fight non-bow weapon presets that epicfight-extra overwrites,
 * so players use base epicfight:* animations (and resource packs like corrupt_animation)
 * while leaving bows/crossbows (for p1nero_bow) and new epicfightx presets untouched.
 */
@Mod(EfxPlayerRevertMod.MOD_ID)
public class EfxPlayerRevertMod {
    public static final String MOD_ID = "efx_player_revert";
    private static final Logger LOGGER = LogUtils.getLogger();

    public EfxPlayerRevertMod() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        modBus.addListener(EventPriority.LOWEST, EfxPlayerRevertMod::onRegisterWeaponPresets);
        LOGGER.info("[EFXPlayerRevert] Initialized (bows/crossbows untouched for p1nero_bow).");
    }

    private static void onRegisterWeaponPresets(WeaponCapabilityPresetRegistryEvent event) {
        var map = event.getTypeEntry();
        map.put(new ResourceLocation("epicfight", "axe"), WeaponCapabilityPresets.AXE);
        map.put(new ResourceLocation("epicfight", "pickaxe"), WeaponCapabilityPresets.PICKAXE);
        map.put(new ResourceLocation("epicfight", "shovel"), WeaponCapabilityPresets.SHOVEL);
        map.put(new ResourceLocation("epicfight", "hoe"), WeaponCapabilityPresets.HOE);
        map.put(new ResourceLocation("epicfight", "fist"), WeaponCapabilityPresets.FIST);
        map.put(new ResourceLocation("epicfight", "sword"), WeaponCapabilityPresets.SWORD);
        map.put(new ResourceLocation("epicfight", "longsword"), WeaponCapabilityPresets.LONGSWORD);
        map.put(new ResourceLocation("epicfight", "greatsword"), WeaponCapabilityPresets.GREATSWORD);
        map.put(new ResourceLocation("epicfight", "tachi"), WeaponCapabilityPresets.TACHI);
        map.put(new ResourceLocation("epicfight", "dagger"), WeaponCapabilityPresets.DAGGER);
        map.put(new ResourceLocation("epicfight", "spear"), WeaponCapabilityPresets.SPEAR);
        map.put(new ResourceLocation("epicfight", "trident"), WeaponCapabilityPresets.TRIDENT);
        map.put(new ResourceLocation("epicfight", "uchigatana"), WeaponCapabilityPresets.UCHIGATANA);
        map.put(new ResourceLocation("epicfight", "shield"), WeaponCapabilityPresets.SHIELD);
        // Intentionally DO NOT touch "bow" or "crossbow" (owned by p1nero_bow)
        // Intentionally DO NOT touch new epicfightx presets (scythe, modao, great_tachi, yoto, katana)
        LOGGER.info("[EFXPlayerRevert] Restored 14 base Epic Fight melee/shield weapon presets.");
    }
}
