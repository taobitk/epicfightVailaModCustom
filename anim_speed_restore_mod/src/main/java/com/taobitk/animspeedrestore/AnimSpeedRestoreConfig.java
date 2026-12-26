package com.taobitk.animspeedrestore;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Common config (config/anim_speed_restore-common.toml) controlling playback speed
 * restoration for slower epicfight-extra player attack and stun animations.
 */
public final class AnimSpeedRestoreConfig {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLED;
    public static final ForgeConfigSpec.BooleanValue SCALE_PLAYER_ATTACKS;
    public static final ForgeConfigSpec.DoubleValue ATTACK_GLOBAL_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue HIT_SHORT_MULTIPLIER;
    public static final ForgeConfigSpec.BooleanValue HIT_SHORT_EXTRA_VARIANTS;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.push("anim_speed_restore");

        ENABLED = builder
                .comment("Master toggle for anim_speed_restore.")
                .define("enabled", true);

        SCALE_PLAYER_ATTACKS = builder
                .comment("Restore original Epic Fight playback speed for slower epicfightx player *_auto* attack animations.")
                .define("scalePlayerAttacks", true);

        ATTACK_GLOBAL_MULTIPLIER = builder
                .comment("Extra global multiplier applied on top of each restored player attack animation (1.0 = exact original Epic Fight duration).")
                .defineInRange("attackGlobalMultiplier", 1.0D, 0.5D, 3.0D);

        HIT_SHORT_MULTIPLIER = builder
                .comment("Playback speed multiplier for epicfightx:biped/combat/hit_short on players (4.0 = 0.10s, 8.0 = original 0.05s).")
                .defineInRange("hitShortMultiplier", 4.0D, 1.0D, 10.0D);

        HIT_SHORT_EXTRA_VARIANTS = builder
                .comment("Also apply hitShortMultiplier to epicfightx:biped/combat/hit_short2, hit_short3, and hit_short4.")
                .define("hitShortExtraVariants", true);

        builder.pop();
        SPEC = builder.build();
    }

    private AnimSpeedRestoreConfig() {
    }
}
