package com.taobitk.armorweight;

import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;

@Mod(ArmorWeightMod.MOD_ID)
public class ArmorWeightMod {
    public static final String MOD_ID = "armor_weight";

    public ArmorWeightMod() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, ArmorWeightConfig.SPEC, "armor_weight-common.toml");
    }
}
