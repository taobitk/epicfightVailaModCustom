package com.newgame.combatai.squad;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

/**
 * Per-player persistent Squad Companion settings stored in player NBT.
 * Hard clamps:
 *   - bodyguardRange: 2.0 .. 10.0 blocks (never exceeds 10)
 *   - frontlineRange: 10.0 .. 100.0 blocks (never exceeds 100)
 */
public class SquadPlayerConfig {
    public static final String NBT_KEY = "CombatAiSquadCfg";

    public static final float MIN_BG_RANGE = 2.0f;
    public static final float MAX_BG_RANGE = 10.0f;
    public static final float MIN_FL_RANGE = 10.0f;
    public static final float MAX_FL_RANGE = 100.0f;

    public int bodyguardCount;
    public float bodyguardRange;
    public float frontlineRange;

    public SquadPlayerConfig(int bodyguardCount, float bodyguardRange, float frontlineRange) {
        this.bodyguardCount = Math.max(0, bodyguardCount);
        this.bodyguardRange = clamp(bodyguardRange, MIN_BG_RANGE, MAX_BG_RANGE);
        this.frontlineRange = clamp(frontlineRange, MIN_FL_RANGE, MAX_FL_RANGE);
    }

    public static SquadPlayerConfig defaults() {
        return new SquadPlayerConfig(1, 7.5f, 40.0f);
    }

    public static float clamp(float val, float min, float max) {
        if (!Float.isFinite(val)) return min;
        return Math.max(min, Math.min(max, val));
    }

    public static SquadPlayerConfig load(ServerPlayer player) {
        if (player == null) return defaults();
        CompoundTag root = player.getPersistentData();
        if (!root.contains(NBT_KEY)) return defaults();
        CompoundTag tag = root.getCompound(NBT_KEY);
        int bgCount = tag.contains("bgCount") ? tag.getInt("bgCount") : 1;
        float bgRange = tag.contains("bgRange") ? tag.getFloat("bgRange") : 7.5f;
        float flRange = tag.contains("flRange") ? tag.getFloat("flRange") : 40.0f;
        return new SquadPlayerConfig(bgCount, bgRange, flRange);
    }

    public static void save(ServerPlayer player, int bgCount, float bgRange, float flRange) {
        if (player == null) return;
        SquadPlayerConfig cfg = new SquadPlayerConfig(bgCount, bgRange, flRange);
        CompoundTag tag = new CompoundTag();
        tag.putInt("bgCount", cfg.bodyguardCount);
        tag.putFloat("bgRange", cfg.bodyguardRange);
        tag.putFloat("flRange", cfg.frontlineRange);
        player.getPersistentData().put(NBT_KEY, tag);
    }
}
