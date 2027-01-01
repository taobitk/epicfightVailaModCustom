package com.newgame.combatai.squad;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import yesman.epicfight.api.animation.types.DynamicAnimation;
import yesman.epicfight.api.animation.types.StaticAnimation;

import java.util.Map;
import java.util.Set;

/**
 * Shared helper (outside mixin package) for capping non-player mobs_epicfied special/skill
 * animation durations:
 *   - Default skills: <= 0.95s (<= 19 ticks)
 *   - Heavy greatsword skills: <= 1.50s (<= 30 ticks) so greatswords feel weighty
 *   - Smooth exceptions (e.g. uchigatana battojutsu): keep mobs_epicfied config speed
 *   - tkvm_undead mobs: cap attack durations (1.00s normal / 1.45s heavy) so mobs_epicfied
 *     cannot crush them down to 0.40x-0.60x (3.3s-6.0s swings)
 */
public final class MobSkillSpeedHelper {
    public static final float MAX_SKILL_SECONDS = 0.95f;
    public static final float HEAVY_SKILL_SECONDS = 1.50f;
    public static final float TKVM_MAX_ATTACK_SECONDS = 1.00f;
    public static final float TKVM_HEAVY_ATTACK_SECONDS = 1.45f;

    private static final Set<String> TKVM_HEAVY_MOBS = Set.of(
            "tkvm_undead:reaper",
            "tkvm_undead:ironclad_zombie",
            "tkvm_undead:landsknecht_skeleton",
            "tkvm_undead:brute_skeleton"
    );

    private static final Set<String> FAST_SKILLS = Set.of(
            "efn:biped/scythe/combat/scythe_airslash",
            "efn:biped/sekiro/kusabimaru/ichimonji_1",
            "efn:biped/sekiro/kusabimaru/shadow_rush",
            "efn:biped/nf_meen/nf_meen_dash",
            "efn:biped/nf_claw_n/nf_claw_airslash",
            "efn:biped/nf_shortsword/nf_shortsword_auto6",
            "efn:biped/nf_tachi/nf_tachi_dash"
    );

    private static final Map<String, Float> CUSTOM_MAX_SECONDS = Map.of(
            "efn:biped/ng_greatsword/ng_great_skill_clash", HEAVY_SKILL_SECONDS,
            "epicfight:biped/combat/greatsword_dash", HEAVY_SKILL_SECONDS
    );

    private static final Set<String> EXCLUDED_SKILLS = Set.of(
            "epicfightx:biped/skill/battojutsu",
            "epicfightx:biped/combat/uchigatana_sheath_dash"
    );

    private MobSkillSpeedHelper() {}

    private static String safeId(DynamicAnimation anim) {
        if (anim == null) return null;
        // ClientAnimator plays unregistered/dummy StaticAnimations with null accessor;
        // calling getRegistryName() on them throws NPE.
        if (anim instanceof StaticAnimation sa && sa.getAccessor() == null) return null;
        ResourceLocation rl;
        try {
            rl = anim.getRegistryName();
        } catch (NullPointerException ignored) {
            return null;
        }
        return rl != null ? rl.toString() : null;
    }

    private static float maxSecondsFor(DynamicAnimation anim) {
        String id = safeId(anim);
        if (id == null || EXCLUDED_SKILLS.contains(id)) return -1.0f;
        Float custom = CUSTOM_MAX_SECONDS.get(id);
        if (custom != null) return custom;
        if (id.contains("/skill/") || FAST_SKILLS.contains(id)) return MAX_SKILL_SECONDS;
        return -1.0f;
    }

    public static boolean isCappedMobSkill(DynamicAnimation anim) {
        return maxSecondsFor(anim) > 0.0f;
    }

    public static float computeMinSpeed(DynamicAnimation self, DynamicAnimation arg) {
        return computeMinSpeed(self, arg, null);
    }

    public static float computeMinSpeed(DynamicAnimation self, DynamicAnimation arg, LivingEntity entity) {
        float selfMax = maxSecondsFor(self);
        DynamicAnimation matched = (selfMax > 0.0f) ? self : null;
        float maxSec = selfMax;
        if (matched == null) {
            float argMax = maxSecondsFor(arg);
            if (argMax > 0.0f) {
                matched = arg;
                maxSec = argMax;
            }
        }
        if (matched == null && entity != null) {
            ResourceLocation typeId = EntityType.getKey(entity.getType());
            if (typeId != null && "tkvm_undead".equals(typeId.getNamespace())) {
                float cap = TKVM_HEAVY_MOBS.contains(typeId.toString())
                        ? TKVM_HEAVY_ATTACK_SECONDS : TKVM_MAX_ATTACK_SECONDS;
                DynamicAnimation candidate = (self != null && safeId(self) != null) ? self : arg;
                if (candidate != null) {
                    float rawTotal = candidate.getTotalTime();
                    if (!Float.isFinite(rawTotal)) return -1.0f;
                    // Never let mobs_epicfied slow tkvm_undead below 1.0x, and cap long swings at cap.
                    return Math.max(1.0f, rawTotal / cap);
                }
            }
        }
        if (matched == null || maxSec <= 0.0f) return -1.0f;
        float rawTotal = matched.getTotalTime();
        if (!Float.isFinite(rawTotal) || rawTotal <= maxSec) return -1.0f;
        return rawTotal / maxSec;
    }
}
