package com.taobitk.shield;

import net.minecraft.server.level.ServerPlayer;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import yesman.epicfight.skill.guard.GuardSkill;

public class ShieldModCompat {
    public static boolean isGuarding(ServerPlayer player) {
        ServerPlayerPatch patch = EpicFightCapabilities.getEntityPatch(player, ServerPlayerPatch.class);
        if (patch != null) {
            Object holding = patch.getHoldingSkill();
            if (holding instanceof GuardSkill) {
                return true;
            }
        }
        return false;
    }

    public static void clearEpicFightStagger(ServerPlayer player) {
        try {
            ServerPlayerPatch patch = EpicFightCapabilities.getEntityPatch(player, ServerPlayerPatch.class);
            if (patch != null) {
                // Nạp đầy thanh StunShield của EpicFight để EpicFight không bao giờ gây ra animation khựng (Stagger)!
                float maxStun = patch.getMaxStunShield();
                if (maxStun > 0.0f) {
                    patch.setStunShield(maxStun);
                }
                patch.countHurtTime(0.0f);
            }
        } catch (Throwable ignored) {}
    }
}
