package com.newgame.combatai.squad;

import com.mojang.logging.LogUtils;
import com.newgame.combatai.CombatAiBrain;
import com.newgame.combatai.roster.SoldierRecord;
import com.newgame.combatai.roster.SquadConfigLoader;
import com.newgame.combatai.roster.SquadRosterManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.api.animation.types.EntityState;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

import java.util.List;
import java.util.Locale;

/**
 * Balanced "considerate" Utility AI for Player Sim + Companion NPC squad:
 *   - Treats User as leader/anchor (does NOT steal User's active target unless lone enemy).
 *   - Dynamic roles: Slot 0 = Bodyguard (tight 7.5b leash), Slot 1+ = Flanker/Interceptor (wider 16b leash,
 *     hunts TNT holders & ranged mobs like skeletons/pillagers).
 *   - Splash Healing only when an ally (User OR another NPC) is strictly < 50% MaxHP (no double-throws).
 *   - Balanced Offense/Parry/Step cooldowns (vulnerable, supportive, not immortal).
 */
public class SquadTactics {
    private static final Logger LOGGER = LogUtils.getLogger();
    // Ultra-fast mob_* animations (<= 0.45s so NPC finishes full swing cleanly with zero slow-mo windup)
    private static final String[] AUTO_COMBO = {
            "epicfight:biped/combat/mob_dagger_onehand1", // 0.42s (~8.4t)
            "epicfight:biped/combat/mob_dagger_onehand2"  // 0.45s (~9.0t)
    };

    public static void tickMember(PathfinderMob mob, LivingEntity playerSim) {
        SquadMemberState st = SquadCoordinator.getState(mob);
        SquadCoordinator.AlgoMode mode = SquadCoordinator.getMode();
        ServerLevel level = (ServerLevel) mob.level();
        long nowTick = level.getGameTime();
        st.tickTimers();

        // Passive Regen I (+1.0 HP every 50 ticks)
        st.regenCounter++;
        if (st.regenCounter >= 50) {
            st.regenCounter = 0;
            if (mob.isAlive() && mob.getHealth() < mob.getMaxHealth()) {
                mob.heal(1.0f);
            }
        }

        // Anti-stuck tracker (every 10 ticks)
        if (nowTick % 10 == 0) {
            Vec3 cur = mob.position();
            if (st.lastCheckPos != null && cur.distanceTo(st.lastCheckPos) < 0.45 && mob.getNavigation().isInProgress()) {
                st.stuckTicks += 10;
                st.stuckTotalTicks += 10;
            } else {
                st.stuckTicks = Math.max(0, st.stuckTicks - 5);
            }
            st.lastCheckPos = cur;
        }

        // Handle active self-heal channel (drink potion = 24t / food = 40t)
        if (st.channelTicksLeft > 0) {
            st.channelTicksLeft--;
            mob.getNavigation().stop();
            if (nowTick % 6 == 0) {
                level.sendParticles(ParticleTypes.HEART, mob.getX(), mob.getY() + 1.8, mob.getZ(), 1, 0.2, 0.1, 0.2, 0.0);
            }
            if (st.channelTicksLeft <= 0) {
                float healAmt = st.pendingHealAmount > 0.0f
                        ? st.pendingHealAmount
                        : ((st.channelType == SquadMemberState.ChannelType.DRINK_POTION) ? 8.0f : 6.0f);
                mob.heal(healAmt);
                st.pendingHealAmount = 0.0f;
                if (st.channelType == SquadMemberState.ChannelType.DRINK_POTION) {
                    st.drinkHeals++;
                } else {
                    st.foodHeals++;
                    if (st.pendingFoodItemId != null) {
                        int applied = applyFoodEffects(level, mob, st.pendingFoodItemId);
                        st.foodBuffsApplied += applied;
                        st.pendingFoodItemId = null;
                    }
                }
                st.channelType = SquadMemberState.ChannelType.NONE;
            }
            return;
        }

        LivingEntityPatch<?> patch = CombatAiBrain.getPatch(mob);
        EntityState eState = (patch != null) ? patch.getEntityState() : null;
        if (eState != null && eState.hurt()) st.stunTicksConsecutive++;
        else st.stunTicksConsecutive = 0;

        // Dynamic role based on per-player config (real ServerPlayer) or benchmark fallback
        boolean isFlanker = false;
        double maxLeash = 7.5;
        double scanRadius = 18.0;
        double idleTpDist = 24.0;
        // Do NOT overwrite custom names for roster soldiers (SquadRosterManager handles [HV]/[TT] + custom name!)
        SoldierRecord rosterRec = null;
        if (!st.isPlayerSim && playerSim instanceof ServerPlayer ownerPlayer) {
            SquadCoordinator.RoleInfo role = SquadCoordinator.resolveRole(mob, ownerPlayer);
            isFlanker = role.isFrontline();
            maxLeash = role.maxLeash();
            scanRadius = role.scanRadius();
            idleTpDist = role.idleTpDist();
            st.slotIndex = role.rank();
            rosterRec = SquadRosterManager.findByEntity(ownerPlayer, mob);
            if (rosterRec == null) {
                String desiredLabel = isFlanker ? "§d[Tiền Tuyến]" : "§b[Hộ Vệ]";
                String curName = mob.hasCustomName() ? mob.getCustomName().getString() : "";
                String rawDesired = isFlanker ? "[Tiền Tuyến]" : "[Hộ Vệ]";
                if (!curName.equals(rawDesired)) {
                    mob.setCustomName(Component.literal(desiredLabel));
                }
            } else {
                // Keep synced HP updated for roster UI every 20 ticks
                if (nowTick % 20 == 0) {
                    var list = SquadRosterManager.loadRoster(ownerPlayer);
                    SoldierRecord live = SquadRosterManager.findById(list, rosterRec.id);
                    if (live != null) {
                        live.hp = mob.getHealth();
                        live.lastUpdateTick = nowTick;
                        SquadRosterManager.saveRoster(ownerPlayer, list);
                    }
                }
            }
        } else if (!st.isPlayerSim && playerSim != null) {
            int aliveCompanions = level.getEntitiesOfClass(LivingEntity.class,
                    playerSim.getBoundingBox().inflate(24.0),
                    e -> e.isAlive() && e.getTags().contains(SquadCoordinator.TAG_ALLY)).size();
            isFlanker = (aliveCompanions > 1 && st.slotIndex >= 1);
            maxLeash = isFlanker ? 40.0 : 7.5;
            scanRadius = isFlanker ? 42.0 : 18.0;
            idleTpDist = isFlanker ? 48.0 : 24.0;
        }

        // Enable proper door traversal on GroundPathNavigation (cheap, idempotent)
        if (mob.getNavigation() instanceof GroundPathNavigation gn) {
            gn.setCanOpenDoors(true);
            gn.setCanPassDoors(true);
        }

        // Asymmetric vision box: DO NOT scan below NPC feet unless owner is standing lower than NPC!
        double minY = mob.getY() - 1.0;
        if (!st.isPlayerSim && playerSim != null && playerSim.isAlive() && playerSim.getY() < mob.getY()) {
            minY = Math.min(minY, playerSim.getY() - 2.0);
        }
        double maxY = mob.getY() + 8.0;
        AABB scanBox = new AABB(
                mob.getX() - scanRadius, minY, mob.getZ() - scanRadius,
                mob.getX() + scanRadius, maxY, mob.getZ() + scanRadius);
        List<Monster> enemies = level.getEntitiesOfClass(Monster.class, scanBox,
                e -> e.isAlive() && !SquadCoordinator.isAlly(e));
        List<PrimedTnt> tnts = level.getEntitiesOfClass(PrimedTnt.class, mob.getBoundingBox().inflate(8.5));

        // 0) Evade LIT PrimedTnt about to explode (fuse <= 38, within 7.0 blocks)
        if (st.stepCd <= 0) {
            for (PrimedTnt t : tnts) {
                if (t.getFuse() <= 38 && t.position().distanceTo(mob.position()) <= 7.0) {
                    if (performStep(mob, level, t.position(), enemies, st)) return;
                }
            }
        }

        if (enemies.isEmpty()) {
            if (!st.isPlayerSim && playerSim != null && playerSim.isAlive()) {
                double dOwner = mob.distanceTo(playerSim);
                if (dOwner > idleTpDist) {
                    teleportNearAnchor(mob, level, playerSim.position(), st.slotIndex);
                } else if (dOwner > 3.8) {
                    if (nowTick % 4 == 0 || !mob.getNavigation().isInProgress()) {
                        mob.getNavigation().moveTo(playerSim, 1.2);
                    }
                }
            }
            return;
        }

        // Count nearby threats
        int closeCount = 0;
        double sumX = 0.0, sumZ = 0.0;
        for (Monster e : enemies) {
            double d = e.distanceTo(mob);
            sumX += e.getX();
            sumZ += e.getZ();
            if (d <= 3.2) closeCount++;
        }
        Vec3 centroid = new Vec3(sumX / enemies.size(), mob.getY(), sumZ / enemies.size());

        // 1) Squad-wide Splash Healing: heal User OR any other NPC STRICTLY below 50% MaxHP
        boolean hasSplash = (rosterRec != null) ? (rosterRec.totalCount(rosterRec.splashes) > 0) : (st.splashPotions > 0);
        if (!st.isPlayerSim && hasSplash && st.splashCd <= 0) {
            LivingEntity injured = findMostInjuredAllyBelowHalf(mob, level, playerSim);
            if (injured != null) {
                boolean isPlayerTarget = SquadCoordinator.isPlayerLeader(injured);
                if (SquadCoordinator.tryAcquireSplashThrow(mob.getUUID(), injured.getUUID(), isPlayerTarget, nowTick)) {
                    float splashHeal = 8.0f;
                    if (rosterRec != null && playerSim instanceof ServerPlayer ownerPlayer) {
                        var list = SquadRosterManager.loadRoster(ownerPlayer);
                        SoldierRecord live = SquadRosterManager.findById(list, rosterRec.id);
                        if (live != null) {
                            var used = live.consumeBest(live.splashes);
                            if (used != null) splashHeal = used.healAmount;
                            SquadRosterManager.saveRoster(ownerPlayer, list);
                        }
                    }
                    throwSplashHealing(mob, injured, level, enemies, st, splashHeal);
                    return;
                }
            }
        }

        // 2) Team-aware Retreat -> Safe Heal -> Re-engage
        float hpPct = mob.getHealth() / Math.max(1.0f, mob.getMaxHealth());
        boolean hasDrink = (rosterRec != null) ? (rosterRec.totalCount(rosterRec.drinks) > 0) : (st.drinkPotions > 0);
        boolean hasFood = (rosterRec != null) ? (rosterRec.totalCount(rosterRec.foods) > 0) : (st.foods > 0);
        boolean hasConsumable = hasDrink || hasFood;

        if (!st.retreating && hpPct <= 0.45f) {
            st.retreating = true;
            st.retreatTriggers++;
        } else if (st.retreating && (hpPct >= 0.70f || (!hasConsumable && hpPct >= 0.55f))) {
            st.retreating = false;
        }

        double nearestEnemyDist = enemies.isEmpty() ? 999.0 : enemies.stream().mapToDouble(e -> e.distanceTo(mob)).min().orElse(999.0);
        if (st.retreating && hasConsumable) {
            if (nearestEnemyDist <= 4.8) {
                // Retreat away from threat first (toward healthy squadmates / leader when available)
                if (st.stepCd <= 0) {
                    performStep(mob, level, centroid, enemies, st);
                    return;
                }
                Vec3 away = mob.position().subtract(centroid);
                Vec3 safeAnchor = findHealthyAllyAnchor(mob, level, playerSim);
                Vec3 dir = (away.horizontalDistanceSqr() > 0.01) ? away.normalize() : Vec3.ZERO;
                if (safeAnchor != null && safeAnchor.distanceTo(mob.position()) > 2.5) {
                    Vec3 toAlly = safeAnchor.subtract(mob.position());
                    if (toAlly.horizontalDistanceSqr() > 0.01) dir = dir.scale(0.6).add(toAlly.normalize().scale(0.4));
                }
                if (dir.horizontalDistanceSqr() > 0.01) {
                    mob.getNavigation().moveTo(mob.getX() + dir.x * 5.0, mob.getY(), mob.getZ() + dir.z * 5.0, 1.35);
                }
                return;
            }
            // Safely separated: consume potion or food (food applies real food_overhaul / FD / Vanilla buffs!)
            boolean wantDrink = hasDrink;
            float healAmt = wantDrink ? 8.0f : 6.0f;
            int chanTicks = wantDrink ? 24 : 36;
            String consumedFoodId = null;
            if (rosterRec != null && playerSim instanceof ServerPlayer ownerPlayer) {
                var list = SquadRosterManager.loadRoster(ownerPlayer);
                SoldierRecord live = SquadRosterManager.findById(list, rosterRec.id);
                if (live != null) {
                    var used = live.consumeBest(wantDrink ? live.drinks : live.foods);
                    if (used != null) {
                        healAmt = used.healAmount;
                        chanTicks = Math.max(10, used.channelTicks);
                        if (!wantDrink) consumedFoodId = used.item;
                    }
                    SquadRosterManager.saveRoster(ownerPlayer, list);
                }
            } else {
                if (wantDrink) st.drinkPotions--; else st.foods--;
            }
            st.channelType = wantDrink ? SquadMemberState.ChannelType.DRINK_POTION : SquadMemberState.ChannelType.EAT_FOOD;
            st.pendingHealAmount = healAmt;
            st.pendingFoodItemId = consumedFoodId;
            st.channelTicksLeft = chanTicks;
            return;
        }

        // Mild out-of-danger food heal (no retreat needed when safe)
        if (!st.retreating && hasFood && hpPct <= 0.65f && closeCount == 0 && nearestEnemyDist > 5.0) {
            float healAmt = 6.0f;
            int chanTicks = 36;
            String consumedFoodId = null;
            if (rosterRec != null && playerSim instanceof ServerPlayer ownerPlayer) {
                var list = SquadRosterManager.loadRoster(ownerPlayer);
                SoldierRecord live = SquadRosterManager.findById(list, rosterRec.id);
                if (live != null) {
                    var used = live.consumeBest(live.foods);
                    if (used != null) {
                        healAmt = used.healAmount;
                        chanTicks = Math.max(10, used.channelTicks);
                        consumedFoodId = used.item;
                    }
                    SquadRosterManager.saveRoster(ownerPlayer, list);
                }
            } else {
                st.foods--;
            }
            st.channelType = SquadMemberState.ChannelType.EAT_FOOD;
            st.pendingHealAmount = healAmt;
            st.pendingFoodItemId = consumedFoodId;
            st.channelTicksLeft = chanTicks;
            return;
        }

        // 3) Anti-stuck blink through doorways / narrow stairs / uneven blocks (after 2.0s stuck)
        if (mode == SquadCoordinator.AlgoMode.COORD_TACTICAL && st.stuckTicks >= 40 && st.stepCd <= 0) {
            Vec3 anchor = (!st.isPlayerSim && playerSim != null && playerSim.isAlive())
                    ? playerSim.position() : enemies.get(0).position();
            if (teleportNearAnchor(mob, level, anchor, st.slotIndex)) {
                st.unstuckBlinks++;
                st.stuckTicks = 0;
                st.stepCd = 28;
                return;
            }
        }

        // 4) Sharp Evasive Roll / Step (healthy NPCs hold ground vs 1-2 foes to clash & parry!)
        boolean dangerBlink = closeCount >= 3 || st.stunTicksConsecutive >= 2 || (hpPct < 0.55f && closeCount >= 1);
        if (dangerBlink && st.stepCd <= 0) {
            if (performStep(mob, level, centroid, enemies, st)) {
                st.stunTicksConsecutive = 0;
                return;
            }
        }

        // Leash pull-back if NPC drifted beyond per-player configured max range
        if (!st.isPlayerSim && playerSim != null && playerSim.isAlive()) {
            if (mob.distanceTo(playerSim) > maxLeash) {
                if (nowTick % 4 == 0 || !mob.getNavigation().isInProgress()) {
                    mob.getNavigation().moveTo(playerSim, 1.35);
                }
                return;
            }
        }

        // 5) Select optimal target (skips |dY| > 10b & blacklisted unreachable mobs)
        Monster target = selectTarget(mob, playerSim, enemies, nowTick, isFlanker, st);
        if (target == null) {
            // No reachable enemy on this level — stay close to owner instead of freezing
            if (!st.isPlayerSim && playerSim != null && playerSim.isAlive() && mob.distanceTo(playerSim) > 3.8) {
                if (nowTick % 4 == 0 || !mob.getNavigation().isInProgress()) {
                    mob.getNavigation().moveTo(playerSim, 1.2);
                }
            }
            return;
        }
        SquadCoordinator.claimTarget(mob.getUUID(), st.claimedTargetId, target.getUUID());
        st.claimedTargetId = target.getUUID();
        mob.setTarget(target);
        faceEntity(mob, target);

        double dist = target.distanceTo(mob);
        double targetDy = Math.abs(target.getY() - mob.getY());

        // 5b) Data-driven p1nero_bow ranged AI (when holding an item listed in ranged_weapons.json)
        var mainKey = ForgeRegistries.ITEMS.getKey(mob.getMainHandItem().getItem());
        var rangedCfg = (mainKey != null) ? SquadConfigLoader.findRangedWeapon(mainKey.toString()) : null;
        if (rangedCfg != null) {
            handleRangedCombat(mob, level, patch, target, enemies, dist, rangedCfg, st, nowTick);
            return;
        }

        // 6) Snappy matched-duration offense (require |dY| <= 2.5 so NPCs don't swing at ceilings/floors)
        if (st.attackCd <= 0 && targetDy <= 2.5 && (eState == null || !eState.hurt())) {
            if (closeCount >= 3 && st.whirlwindCd <= 0) {
                playFastAttack(patch, "epicfight:biped/combat/mob_uchigatana2", mob, dist);
                applySquadCleave(mob, level, enemies, 3.5, 360.0, 5, 5.25f, st);
                st.whirlwinds++;
                st.whirlwindCd = 18;
                st.attackCd = 12;
                return;
            }
            if (dist <= 3.3 && st.sweepCd <= 0 && enemies.size() >= 2) {
                playFastAttack(patch, "epicfight:biped/combat/mob_dagger_onehand2", mob, dist);
                applySquadCleave(mob, level, enemies, 3.2, 140.0, 4, 4.5f, st);
                st.sweeps++;
                st.sweepCd = 12;
                st.attackCd = 8;
                return;
            }
            if (dist <= 3.1) {
                playFastAttack(patch, AUTO_COMBO[st.comboStep % AUTO_COMBO.length], mob, dist);
                st.comboStep++;
                float baseDmg = (rosterRec != null) ? rosterRec.calcAttackDamage() : 6.0f;
                float dmg = st.riposteBonus ? (baseDmg * 1.5f) : baseDmg;
                st.riposteBonus = false;
                target.hurt(level.damageSources().mobAttack(mob), dmg);
                st.attackCd = 8;
                return;
            }
        }

        // 7) Smart path reuse (only recompute when target moved >= 1.5b, nav finished, or every 12t)
        boolean needRepath = (st.lastNavTargetPos == null)
                || (target.position().distanceToSqr(st.lastNavTargetPos) >= 2.25)
                || !mob.getNavigation().isInProgress()
                || (nowTick % 12 == 0);
        if (needRepath) {
            st.lastNavTargetPos = target.position();
            if (enemies.size() == 1 && !st.isPlayerSim && mob.hasLineOfSight(target)) {
                double ang = st.slotIndex * (2.0 * Math.PI / 3.0);
                mob.getNavigation().moveTo(target.getX() + Math.cos(ang) * 2.1, target.getY(), target.getZ() + Math.sin(ang) * 2.1, 1.3);
            } else {
                mob.getNavigation().moveTo(target, 1.25);
            }
        }
        // Anti-freeze forward nudge ONLY with direct line-of-sight & same elevation (NEVER ram into walls!)
        if (dist > 2.6 && dist <= 8.0 && targetDy <= 1.0 && mob.hasLineOfSight(target)
                && mob.onGround() && mob.getDeltaMovement().horizontalDistanceSqr() < 0.015) {
            Vec3 dir = new Vec3(target.getX() - mob.getX(), 0.0, target.getZ() - mob.getZ());
            double hLen = dir.horizontalDistance();
            if (hLen > 0.01) {
                mob.setDeltaMovement((dir.x / hLen) * 0.22, mob.getDeltaMovement().y, (dir.z / hLen) * 0.22);
            }
        }

        // Layer 3 (near-0 CPU): read already-computed path.canReach() every 10t; blacklist unreachable mobs for 4s
        if (nowTick % 10 == 0 && dist > 3.5) {
            Path navPath = mob.getNavigation().getPath();
            boolean cannotReach = (navPath != null && !navPath.canReach());
            boolean stalled = (st.stuckTicks >= 35);
            if (cannotReach || stalled) {
                st.markUnreachable(target.getUUID(), nowTick, 80L);
                st.stuckTicks = 0;
                SquadCoordinator.claimTarget(mob.getUUID(), st.claimedTargetId, null);
                st.claimedTargetId = null;
                mob.setTarget(null);
                mob.getNavigation().stop();
                LOGGER.info(String.format(Locale.ROOT,
                        "[PATH_SKIP] npc=%s target=%s dy=%.1f dist=%.1f reason=%s",
                        mob.getName().getString(), target.getType().toShortString(),
                        target.getY() - mob.getY(), dist, cannotReach ? "canReach" : "stuck"));
            }
        }
    }

    private static void handleRangedCombat(PathfinderMob mob, ServerLevel level, LivingEntityPatch<?> patch,
                                           Monster target, List<Monster> enemies, double dist,
                                           SquadConfigLoader.RangedWeaponEntry cfg, SquadMemberState st, long nowTick) {
        boolean los = mob.hasLineOfSight(target);
        if (los && dist < cfg.preferredMinDist && st.stepCd <= 0) {
            performStep(mob, level, target.position(), enemies, st);
            return;
        }
        if (los && dist <= cfg.range && st.attackCd <= 0) {
            String animKey = (cfg.animations != null && !cfg.animations.isEmpty())
                    ? cfg.animations.get(st.comboStep % cfg.animations.size())
                    : "p1nero_bow:biped/bow_auto1";
            st.comboStep++;
            CombatAiBrain.playAnim(patch, animKey);

            // Spawn a real server-side Arrow (EFBowAnimations.shootOnce ignores non-player entities!)
            Arrow arrow = new Arrow(level, mob);
            double tx = target.getX() - mob.getX();
            double ty = (target.getY() + target.getBbHeight() * 0.6) - arrow.getY();
            double tz = target.getZ() - mob.getZ();
            double hDist = Math.sqrt(tx * tx + tz * tz);
            arrow.shoot(tx, ty + hDist * 0.08, tz, cfg.arrowVelocity, 1.5f);
            arrow.setBaseDamage(cfg.arrowDamage);
            arrow.setCritArrow(true);
            arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
            level.addFreshEntity(arrow);
            level.playSound(null, mob.blockPosition(), SoundEvents.ARROW_SHOOT, SoundSource.NEUTRAL, 0.9f, 1.05f);
            st.attackCd = Math.max(8, cfg.attackCdTicks);
            LOGGER.info(String.format(Locale.ROOT,
                    "[RANGED_SHOT] npc=%s item=%s anim=%s dist=%.1f dmg=%.1f",
                    mob.getName().getString(), cfg.item, animKey, dist, cfg.arrowDamage));
            return;
        }
        if (!los || dist > cfg.range * 0.85) {
            if (nowTick % 6 == 0 || !mob.getNavigation().isInProgress()) {
                mob.getNavigation().moveTo(target, 1.25);
            }
        } else if (dist < cfg.preferredMinDist) {
            Vec3 away = mob.position().subtract(target.position());
            double h = away.horizontalDistance();
            if (h > 0.01 && (nowTick % 6 == 0 || !mob.getNavigation().isInProgress())) {
                mob.getNavigation().moveTo(mob.getX() + (away.x / h) * 4.0, mob.getY(), mob.getZ() + (away.z / h) * 4.0, 1.15);
            }
        } else {
            mob.getNavigation().stop();
        }
    }

    private static void playFastAttack(LivingEntityPatch<?> patch, String key, PathfinderMob mob, double dist) {
        CombatAiBrain.playAnim(patch, key);
        try {
            AnimationManager.AnimationAccessor<? extends StaticAnimation> acc = AnimationManager.byKey(key);
            if (acc != null && acc.get() != null) {
                StaticAnimation anim = acc.get();
                float speed = (anim instanceof AttackAnimation aa && patch != null)
                        ? aa.getPlaySpeed(patch, aa) : 1.0f;
                float totalTime = anim.getTotalTime();
                String npcName = mob.getName().getString();
                LOGGER.info(String.format(Locale.ROOT,
                        "[ANIM_TRACE] npc=%s anim=%s playSpeed=%.2f totalTime=%.2f dist=%.2f",
                        npcName, key, speed, totalTime, dist));
            }
        } catch (Throwable ignored) {
        }
    }

    private static LivingEntity findMostInjuredAllyBelowHalf(PathfinderMob self, ServerLevel level, LivingEntity leader) {
        LivingEntity best = null;
        float lowestPct = 0.50f; // STRICT rule: NEVER heal allies at >= 50% MaxHP!
        List<LivingEntity> allies = level.getEntitiesOfClass(LivingEntity.class,
                self.getBoundingBox().inflate(10.0),
                e -> e.isAlive() && !e.getUUID().equals(self.getUUID())
                        && (SquadCoordinator.isAlly(e) || (leader != null && e.getUUID().equals(leader.getUUID()))));
        for (LivingEntity a : allies) {
            float pct = a.getHealth() / Math.max(1.0f, a.getMaxHealth());
            if (pct < lowestPct) {
                lowestPct = pct;
                best = a;
            }
        }
        return best;
    }

    private static boolean isSpecialThreat(Monster e) {
        return e.getOffhandItem().is(Items.TNT)
                || e instanceof AbstractSkeleton
                || e instanceof Pillager
                || e.getMainHandItem().is(Items.BOW)
                || e.getMainHandItem().is(Items.CROSSBOW);
    }

    private static Monster selectTarget(PathfinderMob mob, LivingEntity playerSim, List<Monster> enemies,
                                        long nowTick, boolean isFlanker, SquadMemberState st) {
        Monster best = null;
        double bestScore = -1e9;
        int validCount = 0;
        Monster loneValid = null;
        for (Monster e : enemies) {
            double dy = Math.abs(e.getY() - mob.getY());
            if (dy > 10.0) continue; // Ignore mobs far above or below
            if (st.isUnreachable(e.getUUID(), nowTick)) continue; // Ignore temporarily blacklisted unreachable mobs
            validCount++;
            loneValid = e;

            double dSelf = e.distanceTo(mob);
            double dPlayer = (playerSim != null && playerSim.isAlive()) ? e.distanceTo(playerSim) : dSelf;
            double score = 50.0;

            // Strongly prefer mobs on the same floor/elevation
            if (dy > 4.0) score -= 60.0;
            else score -= dy * 3.0;

            // Do NOT steal the User's active target or another NPC's claimed target
            if (!st.isPlayerSim && SquadCoordinator.isUserTarget(e.getUUID(), nowTick)) score -= 50.0;
            if (SquadCoordinator.isClaimedByOther(mob.getUUID(), e.getUUID())) score -= 40.0;

            if (st.isPlayerSim) {
                score -= dSelf * 2.5;
            } else if (isFlanker) {
                // Slot 1+ Flanker/Interceptor: hunts TNT holders & ranged threats across a wider radius
                if (isSpecialThreat(e)) score += 55.0;
                score -= dSelf * 1.5;
            } else {
                // Slot 0 Bodyguard: stays tight, prioritizes unclaimed enemies closest to or hitting the User
                score -= dPlayer * 3.0;
                if (dPlayer <= 4.5) score += 30.0;
                if (playerSim != null && e.getLastHurtMob() != null && e.getLastHurtMob().getUUID().equals(playerSim.getUUID())) {
                    score += 35.0;
                }
            }

            // Team Peeling: healthy squadmates cover any retreating or healing ally!
            if (!st.retreating && mob.getHealth() / Math.max(1.0f, mob.getMaxHealth()) >= 0.55f) {
                for (LivingEntity ally : mob.level().getEntitiesOfClass(LivingEntity.class,
                        mob.getBoundingBox().inflate(18.0),
                        a -> a.isAlive() && !a.getUUID().equals(mob.getUUID()) && SquadCoordinator.isSameSquad(mob, a))) {
                    SquadMemberState ast = SquadCoordinator.getState(ally);
                    if ((ast.retreating || ast.channelTicksLeft > 0) && e.distanceTo(ally) <= 6.0) {
                        score += 65.0;
                        break;
                    }
                }
            }

            if (score > bestScore) { bestScore = score; best = e; }
        }
        if (validCount == 1 && loneValid != null) return loneValid; // Dogpile lone reachable enemy!
        if (best != null && !st.isPlayerSim && !isFlanker && playerSim != null && best.distanceTo(playerSim) <= 4.5) {
            st.peels++;
        }
        return best;
    }

    private static void throwSplashHealing(PathfinderMob mob, LivingEntity ally, ServerLevel level,
                                           List<Monster> enemies, SquadMemberState st, float healAmount) {
        if (st.splashPotions > 0) st.splashPotions--;
        st.splashCd = 60;
        st.splashThrows++;
        float before = ally.getHealth();
        ally.heal(healAmount);
        for (Monster e : enemies) {
            if (e.isAlive() && e.distanceTo(ally) <= 3.5 && e.isInvertedHealAndHarm()) {
                e.hurt(level.damageSources().indirectMagic(mob, mob), 6.0f);
            }
        }
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, ally.getX(), ally.getY() + 1.0, ally.getZ(), 10, 0.6, 0.4, 0.6, 0.1);
        level.playSound(null, ally.blockPosition(), SoundEvents.SPLASH_POTION_BREAK, SoundSource.NEUTRAL, 0.8f, 1.0f);
        if (ally.getHealth() > before) st.peels++;
    }

    private static void applySquadCleave(PathfinderMob mob, ServerLevel level, List<Monster> enemies,
                                         double radius, double coneDeg, int maxTargets, float baseDmg, SquadMemberState st) {
        Vec3 pos = mob.position();
        Vec3 lookFlat = new Vec3(mob.getLookAngle().x, 0.0, mob.getLookAngle().z);
        if (lookFlat.lengthSqr() > 0.001) lookFlat = lookFlat.normalize();
        double cosHalf = Math.cos(Math.toRadians(coneDeg * 0.5));
        int hit = 0;
        for (Monster e : enemies) {
            if (!e.isAlive() || hit >= maxTargets || SquadCoordinator.isAlly(e)) continue;
            if (e.distanceTo(mob) > radius) continue;
            if (coneDeg < 359.0) {
                Vec3 toE = new Vec3(e.getX() - pos.x, 0.0, e.getZ() - pos.z);
                if (toE.lengthSqr() > 0.001 && toE.normalize().dot(lookFlat) < cosHalf) continue;
            }
            float dmg = baseDmg;
            if (st.riposteBonus && hit == 0) { dmg *= 1.5f; st.riposteBonus = false; }
            if (e.hurt(level.damageSources().mobAttack(mob), dmg)) {
                hit++;
                level.sendParticles(ParticleTypes.SWEEP_ATTACK, e.getX(), e.getY() + 1.0, e.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
            }
        }
    }

    private static boolean performStep(PathfinderMob mob, ServerLevel level, Vec3 threatPos,
                                       List<Monster> enemies, SquadMemberState st) {
        Vec3 origin = mob.position();
        Vec3 best = null;
        double bestScore = -1e9;
        for (int i = 0; i < 12; i++) {
            double ang = (2.0 * Math.PI * i) / 12.0;
            double dist = 3.8 + (i % 2) * 1.4;
            BlockPos candBp = findSafeY(level, Mth.floor(origin.x + Math.cos(ang) * dist), Mth.floor(origin.y), Mth.floor(origin.z + Math.sin(ang) * dist));
            if (candBp == null) continue;
            Vec3 cand = new Vec3(candBp.getX() + 0.5, candBp.getY(), candBp.getZ() + 0.5);
            double minE = 15.0;
            for (Monster e : enemies) {
                double d = cand.distanceTo(e.position());
                if (d < minE) minE = d;
            }
            double sc = minE * 2.2 + cand.distanceTo(threatPos) * 1.2;
            if (sc > bestScore) { bestScore = sc; best = cand; }
        }
        if (best == null) return false;
        level.sendParticles(ParticleTypes.PORTAL, origin.x, origin.y + 0.9, origin.z, 10, 0.3, 0.5, 0.3, 0.1);
        level.playSound(null, mob.blockPosition(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.NEUTRAL, 0.5f, 1.3f);
        mob.teleportTo(best.x, best.y, best.z);
        st.steps++;
        st.stepIframeTicks = 10; // 0.5s clean evade window
        st.stepCd = 28;          // Sharp 1.4s cooldown
        return true;
    }

    private static Vec3 findHealthyAllyAnchor(PathfinderMob self, ServerLevel level, LivingEntity leader) {
        Vec3 bestPos = (leader != null && leader.isAlive()) ? leader.position() : null;
        float bestHpPct = 0.0f;
        for (LivingEntity a : level.getEntitiesOfClass(LivingEntity.class,
                self.getBoundingBox().inflate(18.0),
                e -> e.isAlive() && !e.getUUID().equals(self.getUUID()) && SquadCoordinator.isSameSquad(self, e))) {
            SquadMemberState ast = SquadCoordinator.getState(a);
            float pct = a.getHealth() / Math.max(1.0f, a.getMaxHealth());
            if (!ast.retreating && pct >= 0.60f && pct > bestHpPct) {
                bestHpPct = pct;
                bestPos = a.position();
            }
        }
        return bestPos;
    }

    private static int applyFoodEffects(ServerLevel level, PathfinderMob mob, String itemId) {
        try {
            var rl = net.minecraft.resources.ResourceLocation.tryParse(itemId);
            if (rl == null) return 0;
            var item = ForgeRegistries.ITEMS.getValue(rl);
            if (item == null || item == Items.AIR) return 0;
            var stack = new net.minecraft.world.item.ItemStack(item);
            if (itemId.startsWith("food_overhaul:")) {
                int before = mob.getActiveEffects().size();
                stack.finishUsingItem(level, mob);
                return Math.max(1, mob.getActiveEffects().size() - before);
            }
            var fp = item.getFoodProperties(stack, mob);
            if (fp == null) return 0;
            int count = 0;
            for (var pair : fp.getEffects()) {
                if (pair.getFirst() != null && pair.getSecond() >= level.random.nextFloat()) {
                    mob.addEffect(new net.minecraft.world.effect.MobEffectInstance(pair.getFirst()));
                    count++;
                }
            }
            return count;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static boolean teleportNearAnchor(PathfinderMob mob, ServerLevel level, Vec3 anchor, int slotIndex) {
        for (int i = 0; i < 8; i++) {
            double ang = (slotIndex * 2.1) + i * (Math.PI / 4.0);
            BlockPos bp = findSafeY(level, Mth.floor(anchor.x + Math.cos(ang) * 2.4), Mth.floor(anchor.y), Mth.floor(anchor.z + Math.sin(ang) * 2.4));
            if (bp != null) {
                mob.teleportTo(bp.getX() + 0.5, bp.getY(), bp.getZ() + 0.5);
                level.sendParticles(ParticleTypes.PORTAL, bp.getX() + 0.5, bp.getY() + 1.0, bp.getZ() + 0.5, 8, 0.25, 0.4, 0.25, 0.08);
                return true;
            }
        }
        return false;
    }

    /**
     * Immediately recalls ONLY Bodyguards (never Frontline) when the owner is hit by a hostile LivingEntity
     * (never environmental damage like lava/fire/fall) and the Bodyguard is out of range or on a different Y level.
     */
    public static void recallBodyguardsOnOwnerHurt(ServerPlayer owner, LivingEntity attacker) {
        if (owner == null || !owner.isAlive()) return;
        ServerLevel sl = owner.serverLevel();
        java.util.UUID ownerId = owner.getUUID();
        List<PathfinderMob> owned = sl.getEntitiesOfClass(PathfinderMob.class,
                owner.getBoundingBox().inflate(128.0),
                m -> m.isAlive() && m.getTags().contains(SquadCoordinator.TAG_ALLY)
                        && ownerId.equals(SquadCoordinator.getOwnerUUID(m)));
        for (PathfinderMob mob : owned) {
            SquadCoordinator.RoleInfo role = SquadCoordinator.resolveRole(mob, owner);
            if (role.isFrontline()) continue; // NEVER pull Frontline NPCs off their hunt!
            SquadMemberState st = SquadCoordinator.getState(mob);
            if (st.emergencyRecallCd > 0) continue;

            double dist = mob.distanceTo(owner);
            double dy = Math.abs(mob.getY() - owner.getY());
            if (dist <= role.maxLeash() && dy <= 2.5) continue;

            if (teleportNearAnchor(mob, sl, owner.position(), role.rank())) {
                st.emergencyRecallCd = 20; // 1s anti-spam cooldown
                st.stuckTicks = 0;
                st.lastNavTargetPos = null;
                SquadCoordinator.claimTarget(mob.getUUID(), st.claimedTargetId, null);
                st.claimedTargetId = null;
                if (attacker instanceof Monster m && m.isAlive()) {
                    mob.setTarget(m);
                }
                LOGGER.info(String.format(Locale.ROOT,
                        "[BG_RECALL] npc=%s dist=%.1f dy=%.1f attacker=%s",
                        mob.getName().getString(), dist, dy, attacker.getType().toShortString()));
            }
        }
    }

    private static BlockPos findSafeY(ServerLevel level, int x, int baseY, int z) {
        int[] dy = {0, 1, -1, 2, -2};
        for (int off : dy) {
            BlockPos bp = new BlockPos(x, baseY + off, z);
            BlockState feet = level.getBlockState(bp);
            BlockState head = level.getBlockState(bp.above());
            BlockState below = level.getBlockState(bp.below());
            if (feet.isAir() && head.isAir() && below.isSolidRender(level, bp.below())
                    && !level.getFluidState(bp).is(FluidTags.LAVA)
                    && !level.getFluidState(bp.below()).is(FluidTags.LAVA)
                    && !feet.is(Blocks.FIRE)
                    && !below.is(Blocks.MAGMA_BLOCK)
                    && !below.is(Blocks.CAMPFIRE)) {
                return bp;
            }
        }
        return null;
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
}
