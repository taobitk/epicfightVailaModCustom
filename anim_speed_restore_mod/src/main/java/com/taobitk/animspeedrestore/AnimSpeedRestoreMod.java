package com.taobitk.animspeedrestore;

import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;

@Mod(AnimSpeedRestoreMod.MOD_ID)
public class AnimSpeedRestoreMod {
    public static final String MOD_ID = "anim_speed_restore";

    public AnimSpeedRestoreMod() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, AnimSpeedRestoreConfig.SPEC);
    }
}
