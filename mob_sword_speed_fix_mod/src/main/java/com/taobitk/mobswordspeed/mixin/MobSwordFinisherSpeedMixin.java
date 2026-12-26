package com.taobitk.mobswordspeed.mixin;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.api.animation.types.DynamicAnimation;
import yesman.epicfight.world.capabilities.entitypatch.HumanoidMobPatch;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Speeds up only the 3 noticeably slower sword animations used by mobs_epicfied
 * (sword_auto5, sword_airslash, sword_dash) without altering sword_auto1..4, skills,
 * players, or other weapons.
 *
 * mobs_epicfied's MixinMobAttackSpeed cancels AttackAnimation.getPlaySpeed at @At("HEAD")
 * with default priority 1000. Running at priority 500 lets us override ONLY those 3
 * animations while dynamically reading MobsEpicfiedConfig.ATTACK_SPEED_SWORD via reflection
 * so live config edits stay respected.
 */
@Mixin(value = AttackAnimation.class, priority = 500, remap = false)
public abstract class MobSwordFinisherSpeedMixin {

    @Unique
    private static final Logger MOB_SWORD_SPEED$LOGGER = LogUtils.getLogger();
    @Unique
    private static final boolean MOB_SWORD_SPEED$DEBUG = Boolean.getBoolean("weightrework.debugSpeed");
    @Unique
    private static final Set<String> MOB_SWORD_SPEED$LOGGED = ConcurrentHashMap.newKeySet();

    @Unique
    private static final String SWORD_AUTO5 = "epicfightx:biped/combat/sword_auto5";
    @Unique
    private static final String SWORD_AIRSLASH = "epicfightx:biped/combat/sword_airslash";
    @Unique
    private static final String SWORD_DASH = "epicfightx:biped/combat/sword_dash";
    @Unique
    private static final String SCYTHE_AIRSLASH = "efn:biped/scythe/combat/scythe_airslash";

    @Unique
    private static boolean MOB_SWORD_SPEED$CONFIG_RESOLVED = false;
    @Unique
    private static Object MOB_SWORD_SPEED$SWORD_SPEED_ENTRY = null;
    @Unique
    private static Method MOB_SWORD_SPEED$CONFIG_GET_METHOD = null;

    @Unique
    private static Float mobSwordSpeed$getBaseSwordSpeed() {
        if (!MOB_SWORD_SPEED$CONFIG_RESOLVED) {
            MOB_SWORD_SPEED$CONFIG_RESOLVED = true;
            try {
                Class<?> cfg = Class.forName("com.noxused.mobs_epicfied.MobsEpicfiedConfig");
                Field f = cfg.getField("ATTACK_SPEED_SWORD");
                Object entry = f.get(null);
                if (entry != null) {
                    MOB_SWORD_SPEED$SWORD_SPEED_ENTRY = entry;
                    MOB_SWORD_SPEED$CONFIG_GET_METHOD = entry.getClass().getMethod("get");
                }
            } catch (Throwable t) {
                MOB_SWORD_SPEED$LOGGER.warn("[WeightRework:PlaySpeed] Could not read MobsEpicfiedConfig.ATTACK_SPEED_SWORD: {}", t.toString());
            }
        }
        if (MOB_SWORD_SPEED$SWORD_SPEED_ENTRY == null || MOB_SWORD_SPEED$CONFIG_GET_METHOD == null) {
            return null;
        }
        try {
            Object val = MOB_SWORD_SPEED$CONFIG_GET_METHOD.invoke(MOB_SWORD_SPEED$SWORD_SPEED_ENTRY);
            if (val instanceof Number num) {
                return num.floatValue();
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    @Inject(method = "getPlaySpeed", at = @At("HEAD"), cancellable = true)
    private void mobSwordSpeed$normalizeSlowMobSwordAnims(
            LivingEntityPatch<?> entitypatch,
            DynamicAnimation animation,
            CallbackInfoReturnable<Float> cir
    ) {
        if (!(entitypatch instanceof HumanoidMobPatch<?>)) return;

        AttackAnimation self = (AttackAnimation) (Object) this;
        ResourceLocation id = self.getRegistryName();
        if (id == null) return;

        String name = id.toString();
        float multiplier = 1.0f;
        if (SWORD_AUTO5.equals(name) || SWORD_AIRSLASH.equals(name)) {
            multiplier = 2.0f;
        } else if (SWORD_DASH.equals(name)) {
            multiplier = 2.5f;
        }

        if (multiplier != 1.0f) {
            Float base = mobSwordSpeed$getBaseSwordSpeed();
            if (base != null && base > 0.0f) {
                float updated = base * multiplier;
                cir.setReturnValue(updated);
                if (MOB_SWORD_SPEED$DEBUG) {
                    String key = name + "|" + base + "|" + updated;
                    if (MOB_SWORD_SPEED$LOGGED.add(key)) {
                        MOB_SWORD_SPEED$LOGGER.info("[WeightRework:PlaySpeed] anim={} before={} after={} (x{})", name, base, updated, multiplier);
                    }
                }
            }
        } else if (MOB_SWORD_SPEED$DEBUG && (name.startsWith("epicfightx:biped/combat/sword_") || SCYTHE_AIRSLASH.equals(name))) {
            if (MOB_SWORD_SPEED$LOGGED.add(name)) {
                MOB_SWORD_SPEED$LOGGER.info("[WeightRework:PlaySpeed] anim={} passthrough_to_mobs_epicfied", name);
            }
        }
    }
}
