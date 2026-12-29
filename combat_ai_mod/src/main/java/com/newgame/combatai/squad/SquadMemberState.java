package com.newgame.combatai.squad;

import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Per-member state, consumable inventory, cooldowns, and telemetry for squad benchmarks.
 */
public class SquadMemberState {
    public enum ChannelType { NONE, DRINK_POTION, EAT_FOOD }

    public final boolean isPlayerSim;
    public int slotIndex = 0;

    // Consumables (shared fair budget across algorithms)
    public int splashPotions = 2;   // For player only (in COORD_* no double-throw)
    public int drinkPotions = 2;    // Fast self-heal: 24t (1.2s), +8.0 HP
    public int foods = 3;           // Slow self-heal: 40t (2.0s), +6.0 HP

    // Active Heal-over-Time (HoT) state — instant consumption, fixed default digestion window
    public static final int DEFAULT_HOT_DURATION_TICKS = 100; // 5.0s
    public ChannelType channelType = ChannelType.NONE;
    public int channelTicksLeft = 0;
    public int hotTicksLeft = 0;
    public float hotHealPerTick = 0.0f;
    public float pendingHealAmount = 0.0f;
    public String pendingFoodItemId = null;
    public boolean retreating = false;

    // Cooldowns & timers (ticks)
    public int stepCd = 0;
    public int stepIframeTicks = 0;
    public int parryCd = 0;
    public int parryIframeTicks = 0;
    public int sweepCd = 0;
    public int whirlwindCd = 0;
    public int attackCd = 0;
    public int splashCd = 0;
    public int emergencyRecallCd = 0;
    public int regenCounter = 0;
    public long lastCombatTick = -9999L;
    public int comboStep = 0;
    public int parryAnimStep = 0;
    public boolean riposteBonus = false;
    public boolean hitDealtThisSwing = false;
    public int stunTicksConsecutive = 0;

    // Targeting & anti-stuck
    public UUID claimedTargetId = null;
    public UUID lastNoReachTargetId = null;
    public Vec3 lastCheckPos = null;
    public Vec3 lastNavTargetPos = null;
    public double lastCheckOwnerDist = -1.0;
    public int stuckTicks = 0;
    public int noReachTicks = 0;
    public boolean pathingConfigured = false;
    public int goalStripTimer = 0;
    public final Map<UUID, Long> unreachableUntil = new HashMap<>();
    public final Map<UUID, Long> unreachableNextRecheck = new HashMap<>();

    public boolean isUnreachable(UUID enemyId, long nowTick) {
        Long until = unreachableUntil.get(enemyId);
        if (until == null) return false;
        if (nowTick >= until) {
            unreachableUntil.remove(enemyId);
            unreachableNextRecheck.remove(enemyId);
            return false;
        }
        return true;
    }

    public void markUnreachable(UUID enemyId, long nowTick, long durationTicks) {
        unreachableUntil.put(enemyId, nowTick + durationTicks);
        unreachableNextRecheck.put(enemyId, nowTick + 12L);
    }

    public void clearUnreachable(UUID enemyId) {
        unreachableUntil.remove(enemyId);
        unreachableNextRecheck.remove(enemyId);
    }

    // Telemetry
    public int parries = 0;
    public int steps = 0;
    public int sweeps = 0;
    public int whirlwinds = 0;
    public int splashThrows = 0;
    public int drinkHeals = 0;
    public int foodHeals = 0;
    public int healInterrupts = 0;
    public int peels = 0;
    public int retreatTriggers = 0;
    public int foodBuffsApplied = 0;
    public int unstuckBlinks = 0;
    public int pathSkips = 0;
    public int stuckTotalTicks = 0;
    public int hitsTaken = 0;
    public double dmgTaken = 0.0;
    public double dmgDealt = 0.0;

    public SquadMemberState(boolean isPlayerSim, int slotIndex) {
        this.isPlayerSim = isPlayerSim;
        this.slotIndex = slotIndex;
        if (isPlayerSim) {
            this.splashPotions = 0;
            this.drinkPotions = 1;
            this.foods = 2;
        }
    }

    public void tickTimers() {
        if (stepCd > 0) stepCd--;
        if (stepIframeTicks > 0) stepIframeTicks--;
        if (parryCd > 0) parryCd--;
        if (parryIframeTicks > 0) parryIframeTicks--;
        if (sweepCd > 0) sweepCd--;
        if (whirlwindCd > 0) whirlwindCd--;
        if (attackCd > 0) attackCd--;
        if (splashCd > 0) splashCd--;
        if (emergencyRecallCd > 0) emergencyRecallCd--;
    }

    public String toJson() {
        return String.format(Locale.ROOT,
                "{\"parries\":%d,\"steps\":%d,\"sweeps\":%d,\"ww\":%d,"
                        + "\"splash\":%d,\"drink\":%d,\"food\":%d,\"heal_int\":%d,"
                        + "\"peels\":%d,\"retreats\":%d,\"food_buffs\":%d,\"unstuck\":%d,\"path_skips\":%d,\"stuck_t\":%d,"
                        + "\"hits\":%d,\"dmg_in\":%.1f,\"dmg_out\":%.1f}",
                parries, steps, sweeps, whirlwinds,
                splashThrows, drinkHeals, foodHeals, healInterrupts,
                peels, retreatTriggers, foodBuffsApplied, unstuckBlinks, pathSkips, stuckTotalTicks,
                hitsTaken, dmgTaken, dmgDealt);
    }
}
