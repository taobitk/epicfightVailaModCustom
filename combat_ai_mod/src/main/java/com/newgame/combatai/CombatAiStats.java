package com.newgame.combatai;

import java.util.Locale;

/**
 * Per-duelist runtime cooldowns and benchmark telemetry.
 */
public class CombatAiStats {
    public boolean win = false;
    public long startTick = -1;

    // Cooldowns & active windows (ticks)
    public int enderStepCd = 0;
    public int enderStepIframeTicks = 0;
    public int parryCd = 0;
    public int parryWindowTicks = 0;
    public int parryIframeTicks = 0;
    public int whirlwindCd = 0;
    public int sweepCd = 0;
    public int dashCd = 0;
    public int attackCd = 0;
    public int regenTickCounter = 0;
    public int stunTicksConsecutive = 0;
    public int comboStep = 0;
    public int parryAnimStep = 0;
    public boolean riposteBonus = false;

    // Telemetry counters
    public int parries = 0;
    public double parryHealTotal = 0.0;
    public int enderSteps = 0;
    public int whirlwinds = 0;
    public int sweeps = 0;
    public int dashes = 0;
    public int combos = 0;
    public int hitsTaken = 0;
    public double damageTaken = 0.0;
    public double damageDealt = 0.0;
    public int stunTicks = 0;
    public int surroundTicks = 0;
    public int tntDodged = 0;
    public double tntDamageTaken = 0.0;
    public String deathReason = "";

    public void tickTimers() {
        if (enderStepCd > 0) enderStepCd--;
        if (enderStepIframeTicks > 0) enderStepIframeTicks--;
        if (parryCd > 0) parryCd--;
        if (parryWindowTicks > 0) parryWindowTicks--;
        if (parryIframeTicks > 0) parryIframeTicks--;
        if (whirlwindCd > 0) whirlwindCd--;
        if (sweepCd > 0) sweepCd--;
        if (dashCd > 0) dashCd--;
        if (attackCd > 0) attackCd--;
    }

    public String toJson() {
        String safeReason = deathReason.replace("\"", "'");
        return String.format(Locale.ROOT,
                "{\"win\":%s,\"parries\":%d,\"parry_heal\":%.2f,\"ender_steps\":%d,"
                        + "\"whirlwinds\":%d,\"sweeps\":%d,\"dashes\":%d,\"combos\":%d,"
                        + "\"hits_taken\":%d,\"dmg_taken\":%.2f,\"dmg_dealt\":%.2f,"
                        + "\"stun_ticks\":%d,\"surround_ticks\":%d,\"tnt_dodged\":%d,"
                        + "\"tnt_dmg\":%.2f,\"death_reason\":\"%s\"}",
                win, parries, parryHealTotal, enderSteps,
                whirlwinds, sweeps, dashes, combos,
                hitsTaken, damageTaken, damageDealt,
                stunTicks, surroundTicks, tntDodged,
                tntDamageTaken, safeReason);
    }
}
