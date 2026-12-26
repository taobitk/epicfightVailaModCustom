package com.taobitk.attackstamina;

import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;

@Mod(AttackStaminaMod.MOD_ID)
public class AttackStaminaMod {
    public static final String MOD_ID = "attack_stamina";

    public AttackStaminaMod() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, AttackStaminaConfig.SPEC, "attack_stamina-common.toml");
    }
}
