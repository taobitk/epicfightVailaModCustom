package com.newgame.combatai;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.types.EntityState;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.EntityPatch;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tactical Epic Fight combat brain for PathfinderMob tagged "combat_ai_master".
 * Rules: Passive Regen I (+1 HP / 50 ticks) + Perfect Parry heal (+3.5 HP), NO lifesteal.
 */
public class CombatAiBrain {
    private static final Map<UUID, CombatAiStats> STATS = new ConcurrentHashMap<>();

    // Tunable parameters (Round 4: sweet-spot defense + real AoE sweeping cleave for whirlwind/sweep)
    public static double TNT_EVADE_RADIUS = 7.0;
    public static double TNT_HOLDER_RADIUS = 0.0;
    public static int SURROUND_BLINK_COUNT = 5;
    public static float LOW_HP_BLINK_THRESHOLD = 16.0f;
    public static int STUN_BLINK_TICKS = 3;
    public static int ENDER_STEP_CD = 32;
    public static int ENDER_STEP_IFRAMES = 12;
    public static int PARRY_CD = 12;
    public static int PARRY_WINDOW_TICKS = 14;
    public static int PARRY_IFRAMES = 6;
    public static int WHIRLWIND_CD = 26;
    public static int SWEEP_CD = 16;
    public static int DASH_CD = 24;
    public static int ATTACK_CD_WHIRLWIND = 22;
    public static int ATTACK_CD_SWEEP = 16;
    public static int ATTACK_CD_DASH = 14;
    public static int ATTACK_CD_AUTO = 10;

    private static final String[] AUTO_COMBO = {
            "epicfight:biped/combat/sword_auto1",
            "epicfight:biped/combat/sword_auto2",
            "epicfight:biped/combat/sword_auto3"
    };

    public static CombatAiStats getStats(LivingEntity entity) {
        return STATS.computeIfAbsent(entity.getUUID(), id -> new CombatAiStats());
    }

    public static void resetStats(LivingEntity entity) {
        STATS.put(entity.getUUID(), new CombatAiStats());
    }

    public static String getTelemetryJson(LivingEntity entity) {
        CombatAiStats st = STATS.get(entity.getUUID());
        return st == null ? "{}" : st.toJson();
    }

    public static LivingEntityPatch<?> getPatch(LivingEntity entity) {
        EntityPatch<?> patch = entity.getCapability(EpicFightCapabilities.CAPABILITY_ENTITY).orElse(null);
        return (patch instanceof LivingEntityPatch<?> lp) ? lp : null;
    }

    public static void playAnim(LivingEntityPatch<?> patch, String key) {
        if (patch == null) return;
        AnimationManager.AnimationAccessor<? extends StaticAnimation> acc = AnimationManager.byKey(key);
        if (acc != null && acc.get() != null) {
            patch.playAnimationSynchronized(acc, 0.0f);
        }
    }

    public static void tick(PathfinderMob mob) {
        CombatAiStats st = getStats(mob);
        if (st.startTick < 0) st.startTick = mob.level().getGameTime();
        st.tickTimers();

        // Passive Regen I (+1.0 HP every 50 ticks)
        st.regenTickCounter++;
        if (st.regenTickCounter >= 50) {
            st.regenTickCounter = 0;
            if (mob.isAlive() && mob.getHealth() < mob.getMaxHealth()) {
                mob.heal(1.0f);
            }
        }

        LivingEntityPatch<?> patch = getPatch(mob);
        if (patch == null) return;
        EntityState state = patch.getEntityState();
        if (state.hurt()) {
            st.stunTicks++;
            st.stunTicksConsecutive++;
        } else {
            st.stunTicksConsecutive = 0;
        }

        ServerLevel level = (ServerLevel) mob.level();
        Vec3 pos = mob.position();
        AABB scanBox = mob.getBoundingBox().inflate(16.0);
        List<Monster> enemies = level.getEntitiesOfClass(Monster.class, scanBox, LivingEntity::isAlive);
        List<PrimedTnt> tnts = level.getEntitiesOfClass(PrimedTnt.class, mob.getBoundingBox().inflate(8.5));

        if (enemies.isEmpty() && tnts.isEmpty()) return;

        Vec3 tntThreat = findTntThreat(pos, tnts, enemies);

        Monster closest = null;
        double closestDist = Double.MAX_VALUE;
        int closeCount = 0;
        int frontCount = 0;
        double sumX = 0.0, sumZ = 0.0;
        Vec3 look = mob.getLookAngle();
        Vec3 lookFlat = new Vec3(look.x, 0.0, look.z).normalize();
        boolean incomingSwing = false;

        for (Monster e : enemies) {
            double d = e.distanceTo(mob);
            sumX += e.getX();
            sumZ += e.getZ();
            if (d < closestDist) {
                closestDist = d;
                closest = e;
            }
            if (d <= 3.0) closeCount++;
            if (d <= 3.6) {
                Vec3 toE = new Vec3(e.getX() - pos.x, 0.0, e.getZ() - pos.z);
                if (toE.lengthSqr() > 0.001) {
                    double dot = toE.normalize().dot(lookFlat);
                    if (dot >= 0.57) frontCount++; // ~110 deg cone
                }
                LivingEntityPatch<?> ep = getPatch(e);
                if (ep != null && ep.getEntityState().attacking()) {
                    incomingSwing = true;
                }
            }
        }
        if (closeCount >= 3) st.surroundTicks++;

        Vec3 centroid = enemies.isEmpty() ? pos : new Vec3(sumX / enemies.size(), pos.y, sumZ / enemies.size());

        // P0: Bomb Evasion
        if (tntThreat != null && st.enderStepCd <= 0) {
            if (performEnderStep(mob, level, enemies, centroid, tntThreat)) {
                st.tntDodged++;
                st.enderSteps++;
                st.enderStepIframeTicks = ENDER_STEP_IFRAMES;
                st.enderStepCd = ENDER_STEP_CD;
                return;
            }
        }

        // P1: Escape massive dogpile / Low HP / Stun Break (stay aggressive in medium packs!)
        boolean needEscape = closeCount >= SURROUND_BLINK_COUNT
                || (mob.getHealth() < LOW_HP_BLINK_THRESHOLD && closeCount >= 3)
                || st.stunTicksConsecutive >= STUN_BLINK_TICKS;
        if (needEscape && st.enderStepCd <= 0) {
            if (performEnderStep(mob, level, enemies, centroid, tntThreat)) {
                st.enderSteps++;
                st.enderStepIframeTicks = ENDER_STEP_IFRAMES;
                st.enderStepCd = ENDER_STEP_CD;
                st.stunTicksConsecutive = 0;
                return;
            }
        }

        // P2: Active Parry window when zombie winds up attack
        if (incomingSwing && st.parryCd <= 0 && st.parryWindowTicks <= 0) {
            st.parryWindowTicks = PARRY_WINDOW_TICKS;
        }

        if (closest == null) return;
        mob.setTarget(closest);
        faceEntity(mob, closest);

        // P3: Offense — prioritize multi-target cleave! (allow canceling idle/recovery early)
        if (st.attackCd <= 0 && !state.hurt()) {
            if (closeCount >= 2 && st.whirlwindCd <= 0) {
                playAnim(patch, "epicfight:biped/skill/steel_whirlwind");
                applyAoeCleave(mob, level, enemies, 3.6, 360.0, 5, 5.25f, st);
                st.whirlwinds++;
                st.whirlwindCd = WHIRLWIND_CD;
                st.attackCd = ATTACK_CD_WHIRLWIND;
                return;
            }
            if ((frontCount >= 2 || closeCount >= 2) && st.sweepCd <= 0) {
                playAnim(patch, "epicfight:biped/skill/sweeping_edge");
                applyAoeCleave(mob, level, enemies, 3.2, 140.0, 4, 4.5f, st);
                st.sweeps++;
                st.sweepCd = SWEEP_CD;
                st.attackCd = ATTACK_CD_SWEEP;
                return;
            }
            if (closestDist >= 2.8 && closestDist <= 5.5 && closeCount <= 1 && st.dashCd <= 0) {
                playAnim(patch, "epicfight:biped/skill/dancing_edge");
                st.dashes++;
                st.dashCd = DASH_CD;
                st.attackCd = ATTACK_CD_DASH;
                return;
            }
            if (closestDist <= 3.3) {
                String anim = AUTO_COMBO[st.comboStep % AUTO_COMBO.length];
                st.comboStep++;
                playAnim(patch, anim);
                st.combos++;
                st.attackCd = ATTACK_CD_AUTO;
                return;
            }
        }

        // Movement: tighten pack when healthy, kite only when low HP
        if (closeCount >= 3 && mob.getHealth() < LOW_HP_BLINK_THRESHOLD && st.attackCd > 0) {
            Vec3 away = new Vec3(pos.x - centroid.x, 0.0, pos.z - centroid.z);
            Vec3 toCenter = new Vec3(0.5 - pos.x, 0.0, 0.5 - pos.z);
            if (away.lengthSqr() > 0.01) {
                away = away.normalize();
                Vec3 strafe = new Vec3(-away.z, 0.0, away.x).scale(0.45);
                Vec3 pullCenter = toCenter.lengthSqr() > 36.0 ? toCenter.normalize().scale(0.28) : Vec3.ZERO;
                Vec3 step = away.scale(0.18).add(strafe.scale(0.16)).add(pullCenter);
                Vec3 cur = mob.getDeltaMovement();
                double vx = Math.max(-1.0, Math.min(1.0, cur.x * 0.4 + step.x));
                double vy = Math.max(-1.0, Math.min(1.0, cur.y));
                double vz = Math.max(-1.0, Math.min(1.0, cur.z * 0.4 + step.z));
                if (Double.isFinite(vx) && Double.isFinite(vy) && Double.isFinite(vz)) {
                    mob.setDeltaMovement(vx, vy, vz);
                }
            }
        } else if (closestDist > 2.0) {
            mob.getNavigation().moveTo(closest, 1.45);
        }
    }

    /**
     * Emulates player-style multi-target cleave for Epic Fight AoE skills
     * (easy_npc:epic_fight_humanoid_raw defaults to max_strikes=1).
     */
    private static void applyAoeCleave(PathfinderMob mob, ServerLevel level, List<Monster> enemies,
                                       double radius, double coneDeg, int maxTargets, float baseDmg, CombatAiStats st) {
        Vec3 pos = mob.position();
        Vec3 look = mob.getLookAngle();
        Vec3 lookFlat = new Vec3(look.x, 0.0, look.z);
        if (lookFlat.lengthSqr() > 0.001) lookFlat = lookFlat.normalize();
        double cosHalf = Math.cos(Math.toRadians(coneDeg * 0.5));
        int hit = 0;
        for (Monster e : enemies) {
            if (!e.isAlive() || hit >= maxTargets) continue;
            double d = e.distanceTo(mob);
            if (d > radius) continue;
            if (coneDeg < 359.0) {
                Vec3 toE = new Vec3(e.getX() - pos.x, 0.0, e.getZ() - pos.z);
                if (toE.lengthSqr() > 0.001 && toE.normalize().dot(lookFlat) < cosHalf) continue;
            }
            float dmg = baseDmg;
            if (st.riposteBonus && hit == 0) {
                dmg *= 1.5f;
                st.riposteBonus = false;
            }
            if (e.hurt(level.damageSources().mobAttack(mob), dmg)) {
                hit++;
                level.sendParticles(ParticleTypes.SWEEP_ATTACK, e.getX(), e.getY() + 1.0, e.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
            }
        }
    }

    private static Vec3 findTntThreat(Vec3 pos, List<PrimedTnt> tnts, List<Monster> enemies) {
        Vec3 best = null;
        double bestDist = Double.MAX_VALUE;
        for (PrimedTnt t : tnts) {
            if (t.getFuse() > 38) continue; // Keep fighting while fuse is long; blink cleanly before detonation!
            double d = t.position().distanceTo(pos);
            if (d <= TNT_EVADE_RADIUS && d < bestDist) {
                bestDist = d;
                best = t.position();
            }
        }
        if (best != null || TNT_HOLDER_RADIUS <= 0.0) return best;
        for (Monster m : enemies) {
            if (m.getOffhandItem().is(Items.TNT)) {
                double d = m.position().distanceTo(pos);
                if (d <= TNT_HOLDER_RADIUS && d < bestDist) {
                    bestDist = d;
                    best = m.position();
                }
            }
        }
        return best;
    }

    private static void faceEntity(PathfinderMob mob, LivingEntity target) {
        double dx = target.getX() - mob.getX();
        double dz = target.getZ() - mob.getZ();
        float yaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;
        mob.setYRot(yaw);
        mob.yBodyRot = yaw;
        mob.yHeadRot = yaw;
        mob.getLookControl().setLookAt(target, 30.0f, 30.0f);
    }

    private static boolean performEnderStep(PathfinderMob mob, ServerLevel level, List<Monster> enemies, Vec3 centroid, Vec3 tntPos) {
        Vec3 origin = mob.position();
        Vec3 bestTarget = null;
        double bestScore = -1e9;

        for (int i = 0; i < 16; i++) {
            double angle = (2.0 * Math.PI * i) / 16.0;
            double dist = 5.0 + (i % 2) * 2.0;
            double tx = origin.x + Math.cos(angle) * dist;
            double tz = origin.z + Math.sin(angle) * dist;
            // Stay away from arena walls (prefer inner 8.5 radius pocket)
            double dxCenter = tx - 0.5;
            double dzCenter = tz - 0.5;
            double rCenter = Math.sqrt(dxCenter * dxCenter + dzCenter * dzCenter);
            if (rCenter > 9.5) continue;
            BlockPos bp = BlockPos.containing(tx, origin.y, tz);
            if (!isSafeSpot(level, bp)) continue;

            Vec3 cand = new Vec3(bp.getX() + 0.5, bp.getY(), bp.getZ() + 0.5);
            double minEnemy = 15.0;
            for (Monster m : enemies) {
                double d = cand.distanceTo(m.position());
                if (d < minEnemy) minEnemy = d;
            }
            double dCentroid = cand.distanceTo(centroid);
            double dTnt = (tntPos != null) ? cand.distanceTo(tntPos) : 10.0;
            double wallPenalty = Math.max(0.0, rCenter - 5.5) * 1.6;
            double score = minEnemy * 2.8 + dTnt * 2.5 + dCentroid * 1.1 + wallClearance(level, bp) * 1.0 - wallPenalty;
            if (score > bestScore) {
                bestScore = score;
                bestTarget = cand;
            }
        }
        if (bestTarget == null) return false;

        level.sendParticles(ParticleTypes.PORTAL, origin.x, origin.y + 1.0, origin.z, 18, 0.35, 0.6, 0.35, 0.15);
        level.playSound(null, mob.blockPosition(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 0.9f, 1.15f);
        mob.teleportTo(bestTarget.x, bestTarget.y, bestTarget.z);
        level.sendParticles(ParticleTypes.PORTAL, bestTarget.x, bestTarget.y + 1.0, bestTarget.z, 18, 0.35, 0.6, 0.35, 0.15);
        return true;
    }

    private static boolean isSafeSpot(ServerLevel level, BlockPos bp) {
        return level.getBlockState(bp).isAir()
                && level.getBlockState(bp.above()).isAir()
                && level.getBlockState(bp.below()).isSolidRender(level, bp.below());
    }

    private static double wallClearance(ServerLevel level, BlockPos bp) {
        int clear = 0;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] d : dirs) {
            if (level.getBlockState(bp.offset(d[0], 0, d[1])).isAir()
                    && level.getBlockState(bp.offset(d[0] * 2, 0, d[1] * 2)).isAir()) {
                clear++;
            }
        }
        return clear;
    }
}
