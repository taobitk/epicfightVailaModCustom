package com.taobitk.attackstamina;

import net.minecraftforge.common.ForgeConfigSpec;

import java.util.List;

public class AttackStaminaConfig {
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue ENABLE_ATTACK_STAMINA;
    public static final ForgeConfigSpec.DoubleValue BASIC_ATTACK_COST;
    public static final ForgeConfigSpec.DoubleValue AIR_ATTACK_COST;
    public static final ForgeConfigSpec.DoubleValue TIER1_VERY_LIGHT_MULT;
    public static final ForgeConfigSpec.DoubleValue TIER2_LIGHT_MULT;
    public static final ForgeConfigSpec.DoubleValue TIER3_MEDIUM_MULT;
    public static final ForgeConfigSpec.DoubleValue TIER4_HEAVY_MULT;
    public static final ForgeConfigSpec.DoubleValue EXHAUSTED_SPEED_PENALTY;
    public static final ForgeConfigSpec.DoubleValue EXHAUSTED_DAMAGE_PENALTY;
    public static final ForgeConfigSpec.IntValue EXHAUSTED_DURATION_TICKS;
    public static final ForgeConfigSpec.DoubleValue COMBAT_REGEN_RATIO;
    public static final ForgeConfigSpec.DoubleValue PARRY_STAMINA_REWARD;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> ZERO_STAMINA_WEAPONS;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.push("attack_stamina");

        ENABLE_ATTACK_STAMINA = builder
                .comment("Enable stamina drain on Epic Fight basic attacks and air/jump attacks.")
                .define("enableAttackStamina", true);

        BASIC_ATTACK_COST = builder
                .comment("Base stamina cost for ground basic attacks. Default: 1.0")
                .defineInRange("basicAttackCost", 1.0, 0.0, 50.0);

        AIR_ATTACK_COST = builder
                .comment("Base stamina cost for air/jump attacks. Default: 1.5")
                .defineInRange("airAttackCost", 1.5, 0.0, 50.0);

        TIER1_VERY_LIGHT_MULT = builder
                .comment("Tier 1 (Very Light: dagger, fist, ultra-fast anim) stamina multiplier.")
                .defineInRange("tier1VeryLightMultiplier", 0.5, 0.0, 5.0);

        TIER2_LIGHT_MULT = builder
                .comment("Tier 2 (Light/Standard: sword, standard anim) stamina multiplier.")
                .defineInRange("tier2LightMultiplier", 1.0, 0.0, 5.0);

        TIER3_MEDIUM_MULT = builder
                .comment("Tier 3 (Medium: longsword, tachi, spear, axe, moderate anim) stamina multiplier.")
                .defineInRange("tier3MediumMultiplier", 1.3, 0.0, 5.0);

        TIER4_HEAVY_MULT = builder
                .comment("Tier 4 (Heavy: greatsword/slow heavy anim/high impact) stamina multiplier.")
                .defineInRange("tier4HeavyMultiplier", 1.6, 0.0, 5.0);

        EXHAUSTED_SPEED_PENALTY = builder
                .comment("Attack speed reduction while exhausted (0.20 = -20%).")
                .defineInRange("exhaustedSpeedPenalty", 0.20, 0.0, 0.9);

        EXHAUSTED_DAMAGE_PENALTY = builder
                .comment("Attack damage reduction while exhausted (0.30 = -30%).")
                .defineInRange("exhaustedDamagePenalty", 0.30, 0.0, 0.9);

        EXHAUSTED_DURATION_TICKS = builder
                .comment("Duration of exhausted penalty after hitting 0 stamina (30 ticks = 1.5s).")
                .defineInRange("exhaustedDurationTicks", 30, 1, 200);

        COMBAT_REGEN_RATIO = builder
                .comment("Fraction of base stamina regen allowed while waiting in combat (0.15 = 15% trickle regen).")
                .defineInRange("combatRegenRatio", 0.15, 0.0, 1.0);

        PARRY_STAMINA_REWARD = builder
                .comment("Stamina immediately restored on any successful guard or parry. Also clears exhaustion.")
                .defineInRange("parryStaminaReward", 1.25, 0.0, 50.0);

        ZERO_STAMINA_WEAPONS = builder
                .comment("Item IDs that cost 0 stamina on basic/dash/air attacks (e.g. [\"efn:yamato_dmc_in_sheath\"]).")
                .defineListAllowEmpty("zeroStaminaWeapons", List.of(), o -> o instanceof String);

        builder.pop();
        SPEC = builder.build();
    }
}
