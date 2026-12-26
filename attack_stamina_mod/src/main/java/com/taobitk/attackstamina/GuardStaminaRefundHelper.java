package com.taobitk.attackstamina;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerPlayer;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;

/**
 * Shared guard/parry stamina refund helper with per-tick deduplication
 * so a single blocked hit never double-refunds (e.g. ParryingSkill + GuardSkill).
 */
public final class GuardStaminaRefundHelper {

    private static final Map<ServerPlayer, Integer> LAST_REFUND_TICK =
            Collections.synchronizedMap(new WeakHashMap<>());

    private GuardStaminaRefundHelper() {}

    public static boolean refundOncePerTick(ServerPlayerPatch serverPatch, float reward) {
        if (reward <= 0.0f || serverPatch == null) return false;
        ServerPlayer player = serverPatch.getOriginal();
        if (player == null) return false;

        int tick = player.tickCount;
        Integer prev = LAST_REFUND_TICK.get(player);
        if (prev != null && prev == tick) {
            return false;
        }
        LAST_REFUND_TICK.put(player, tick);

        float before = serverPatch.getStamina();
        float max = serverPatch.getMaxStamina();
        serverPatch.setStamina(Math.min(max, before + reward));
        ((ExhaustionAccessor) serverPatch).attackStamina$clearExhaustion();
        return true;
    }
}
