package com.taobitk.armorweight;

import net.minecraftforge.common.ForgeConfigSpec;

public class ArmorWeightConfig {
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.DoubleValue WEIGHT_THRESHOLD;
    public static final ForgeConfigSpec.DoubleValue MOVE_SPEED_PENALTY_PER_10;
    public static final ForgeConfigSpec.DoubleValue MAX_MOVE_SPEED_PENALTY;
    public static final ForgeConfigSpec.DoubleValue STAMINA_REGEN_PENALTY_PER_10;
    public static final ForgeConfigSpec.DoubleValue MAX_STAMINA_REGEN_PENALTY;
    public static final ForgeConfigSpec.IntValue REGEN_DELAY_TICKS_PER_10;
    public static final ForgeConfigSpec.IntValue MAX_REGEN_DELAY_TICKS;
    public static final ForgeConfigSpec.BooleanValue REMOVE_STAMINA_CONSUME_PENALTY;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.push("weight_rework");

        WEIGHT_THRESHOLD = builder
                .comment("Weight value where penalties start applying. Default: 40.0")
                .defineInRange("weightThreshold", 40.0, 0.0, 500.0);

        REMOVE_STAMINA_CONSUME_PENALTY = builder
                .comment("If true, armor weight never increases stamina consumption per action.")
                .define("removeStaminaConsumePenalty", true);

        MOVE_SPEED_PENALTY_PER_10 = builder
                .comment("Movement speed reduction per +10 weight above threshold (0.03 = -3%).")
                .defineInRange("moveSpeedPenaltyPer10", 0.03, 0.0, 0.5);

        MAX_MOVE_SPEED_PENALTY = builder
                .comment("Maximum movement speed reduction cap (0.15 = -15%).")
                .defineInRange("maxMoveSpeedPenalty", 0.15, 0.0, 0.8);

        STAMINA_REGEN_PENALTY_PER_10 = builder
                .comment("Stamina regen rate reduction per +10 weight above threshold (0.06 = -6%).")
                .defineInRange("staminaRegenPenaltyPer10", 0.06, 0.0, 0.5);

        MAX_STAMINA_REGEN_PENALTY = builder
                .comment("Maximum stamina regen rate reduction cap (0.30 = -30%).")
                .defineInRange("maxStaminaRegenPenalty", 0.30, 0.0, 0.9);

        REGEN_DELAY_TICKS_PER_10 = builder
                .comment("Extra stamina regen await ticks per +10 weight above threshold (2 ticks = 0.1s).")
                .defineInRange("regenDelayTicksPer10", 2, 0, 40);

        MAX_REGEN_DELAY_TICKS = builder
                .comment("Maximum extra stamina regen await ticks cap (10 ticks = 0.5s).")
                .defineInRange("maxRegenDelayTicks", 10, 0, 100);

        builder.pop();
        SPEC = builder.build();
    }

    public static double getExcessWeight(float weight) {
        return Math.max(0.0, weight - WEIGHT_THRESHOLD.get());
    }

    public static double getMoveSpeedPenalty(float weight) {
        double excess = getExcessWeight(weight);
        if (excess <= 0.0) return 0.0;
        return Math.min(MAX_MOVE_SPEED_PENALTY.get(), (excess / 10.0) * MOVE_SPEED_PENALTY_PER_10.get());
    }

    public static double getStaminaRegenPenalty(float weight) {
        double excess = getExcessWeight(weight);
        if (excess <= 0.0) return 0.0;
        return Math.min(MAX_STAMINA_REGEN_PENALTY.get(), (excess / 10.0) * STAMINA_REGEN_PENALTY_PER_10.get());
    }

    public static int getExtraRegenDelayTicks(float weight) {
        double excess = getExcessWeight(weight);
        if (excess <= 0.0) return 0;
        int raw = (int) Math.round((excess / 10.0) * REGEN_DELAY_TICKS_PER_10.get());
        return Math.min(MAX_REGEN_DELAY_TICKS.get(), Math.max(0, raw));
    }
}
