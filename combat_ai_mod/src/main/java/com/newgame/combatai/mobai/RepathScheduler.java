package com.newgame.combatai.mobai;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Soft per-tick repath scheduler with NO hard target cap (all mobs may pursue the player).
 * Caps recomputations per tick to SOFT_REPATH_BUDGET_PER_TICK; any mob waiting
 * >= MAX_REPATH_WAIT_TICKS is guaranteed through immediately on its next request.
 */
public final class RepathScheduler {
    private static long currentTick = -1L;
    private static int usedThisTick = 0;
    private static final Map<UUID, Long> waitingSinceTick = new HashMap<>();

    // Telemetry for automated verification
    public static long totalAllowed = 0L;
    public static long totalDelayed = 0L;
    public static long totalForcedAfterWait = 0L;

    private RepathScheduler() {}

    public static void resetStats() {
        currentTick = -1L;
        usedThisTick = 0;
        waitingSinceTick.clear();
        totalAllowed = 0L;
        totalDelayed = 0L;
        totalForcedAfterWait = 0L;
    }

    public static void beginTick(long tick) {
        if (tick != currentTick) {
            currentTick = tick;
            usedThisTick = 0;
            // Periodically prune stale UUIDs so the map never leaks
            if (tick % 100L == 0L && !waitingSinceTick.isEmpty()) {
                waitingSinceTick.entrySet().removeIf(e -> (tick - e.getValue()) > 200L);
            }
        }
    }

    /** Returns true if this mob is allowed to recompute its path on the given tick. */
    public static boolean tryAcquire(UUID mobId, long tick) {
        return tryAcquire(mobId, tick, MobAiConfig.SOFT_REPATH_BUDGET_PER_TICK, MobAiConfig.MAX_REPATH_WAIT_TICKS);
    }

    public static boolean tryAcquire(UUID mobId, long tick, int softBudget, int maxWait) {
        beginTick(tick);
        Long since = waitingSinceTick.get(mobId);
        if (since != null && (tick - since) >= maxWait) {
            waitingSinceTick.remove(mobId);
            usedThisTick++;
            totalForcedAfterWait++;
            totalAllowed++;
            return true;
        }
        if (usedThisTick < softBudget) {
            waitingSinceTick.remove(mobId);
            usedThisTick++;
            totalAllowed++;
            return true;
        }
        waitingSinceTick.putIfAbsent(mobId, tick);
        totalDelayed++;
        return false;
    }

    public static void forget(UUID mobId) {
        waitingSinceTick.remove(mobId);
    }

    public static int getPendingCount() {
        return waitingSinceTick.size();
    }
}
