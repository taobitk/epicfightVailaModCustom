package com.newgame.combatai.squad;

import com.mojang.logging.LogUtils;
import com.newgame.combatai.CombatAiBrain;
import com.newgame.combatai.roster.SoldierRecord;
import com.newgame.combatai.roster.SquadConfigLoader;
import com.newgame.combatai.roster.SquadRosterManager;
import net.minecraft.world.InteractionHand;
import yesman.epicfight.world.entity.ai.goal.AnimatedAttackGoal;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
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
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.AbstractSkeleton;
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
        int prevStepIframe = st.stepIframeTicks;
        int prevParryIframe = st.parryIframeTicks;
        st.tickTimers();

        // Cancel lingering roll/step/parry animations immediately when i-frames finish,
        // but NEVER cancel an active AttackAnimation mid-swing (so attacks still land their damage frame).
        boolean isStyle02ForCancel = mob.getTags().contains(SquadRosterManager.TAG_STYLE_02);
        if (isStyle02ForCancel && ((prevStepIframe == 1 && st.stepIframeTicks == 0)
                || (prevParryIframe == 1 && st.parryIframeTicks == 0))) {
            LivingEntityPatch<?> cancelPatch = CombatAiBrain.getPatch(mob);
            if (cancelPatch != null) {
                var curAnim = cancelPatch.getServerAnimator().getPlayerFor(null).getAnimation().get();
                if (!(curAnim instanceof AttackAnimation)) {
                    CombatAiBrain.playAnim(cancelPatch, "epicfight:biped/living/idle");
                }
            }
        }

        // Per-Origin Passive Regen:
        //   S1: +1.0 HP / 20t ONLY after 3.0s (60t) out of combat
        //   S2: 1/3 effectiveness in combat (+1.0 HP / 60t), full out of combat (+1.0 HP / 20t)
        //   S3: +1.0 HP / 20t
        boolean isS3Unlocked = mob.getTags().contains(SquadRosterManager.TAG_S3_UNLOCKED);
        boolean isS2Tag = mob.getTags().contains(SquadRosterManager.TAG_STYLE_02);
        boolean inCombat = (nowTick - st.lastCombatTick) < 60L;
        int regenInterval = isS3Unlocked ? 20 : (isS2Tag ? (inCombat ? 60 : 20) : (inCombat ? -1 : 20));
        if (regenInterval > 0) {
            st.regenCounter++;
            if (st.regenCounter >= regenInterval) {
                st.regenCounter = 0;
                if (mob.isAlive() && mob.getHealth() < mob.getMaxHealth()) {
                    mob.heal(1.0f);
                }
            }
        } else {
            st.regenCounter = 0;
        }

        // Anti-stuck tracker (every 10 ticks): detects stalls & being sealed away from owner (even with colliding squadmates!)
        if (nowTick % 10 == 0) {
            Vec3 cur = mob.position();
            boolean movedLittle = (st.lastCheckPos != null && cur.distanceTo(st.lastCheckPos) < 0.45);
            double distToOwner = (!st.isPlayerSim && playerSim != null && playerSim.isAlive()) ? mob.distanceTo(playerSim) : -1.0;
            boolean noProgressToOwner = (distToOwner > 4.5)
                    && (st.lastCheckOwnerDist < 0.0 || distToOwner > st.lastCheckOwnerDist - 0.35);
            var navPath = mob.getNavigation().getPath();
            boolean ownerPathReachable = (navPath != null && (navPath.canReach() || SquadPathing.pathPassesThroughOpenDoor(level, navPath))
                    && !mob.getNavigation().isDone());
            boolean sealedFromOwner = (!st.isPlayerSim && playerSim != null && playerSim.isAlive()
                    && distToOwner > 4.5 && !mob.hasLineOfSight(playerSim)
                    && !ownerPathReachable
                    && !SquadPathing.hasClosedWoodenDoorAhead(mob, level, playerSim.position()));
            if ((movedLittle && mob.getNavigation().isInProgress()) || (sealedFromOwner && noProgressToOwner)) {
                st.stuckTicks += 10;
                st.stuckTotalTicks += 10;
            } else {
                st.stuckTicks = Math.max(0, st.stuckTicks - 5);
            }
            st.lastCheckPos = cur;
            st.lastCheckOwnerDist = distToOwner;
        }

        // Active Heal-over-Time (HoT): heals gradually over DEFAULT_HOT_DURATION_TICKS (5.0s)
        // WITHOUT freezing movement, cancelling attacks, or being interrupted by damage.
        boolean isStyle02 = mob.getTags().contains(SquadRosterManager.TAG_STYLE_02);
        if (st.hotTicksLeft > 0) {
            st.hotTicksLeft--;
            if (st.hotHealPerTick > 0.0f && mob.getHealth() < mob.getMaxHealth()) {
                mob.heal(st.hotHealPerTick);
            }
            if (nowTick % 10 == 0) {
                level.sendParticles(ParticleTypes.HEART, mob.getX(), mob.getY() + 1.8, mob.getZ(), 1, 0.2, 0.1, 0.2, 0.0);
            }
            if (st.hotTicksLeft <= 0) {
                st.hotHealPerTick = 0.0f;
            }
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

        // One-time hazard avoidance & door traversal setup via SquadPathing
        SquadPathing.configureHazardAvoidance(mob, st);

        // Asymmetric vision box: DO NOT scan below NPC feet unless owner is standing lower than NPC!
        double minY = mob.getY() - 1.0;
        if (!st.isPlayerSim && playerSim != null && playerSim.isAlive() && playerSim.getY() < mob.getY()) {
            minY = Math.min(minY, playerSim.getY() - 2.0);
        }
        double maxY = mob.getY() + 8.0;
        AABB scanBox = new AABB(
                mob.getX() - scanRadius, minY, mob.getZ() - scanRadius,
                mob.getX() + scanRadius, maxY, mob.getZ() + scanRadius);
        SoldierRecord.TargetScope scope = (rosterRec != null)
                ? rosterRec.targetScope : SquadCoordinator.getTargetScope(mob);
        List<Mob> enemies = level.getEntitiesOfClass(Mob.class, scanBox,
                e -> SquadCoordinator.isValidTargetForScope(mob, playerSim, e, scope, nowTick));
        List<PrimedTnt> tnts = level.getEntitiesOfClass(PrimedTnt.class, mob.getBoundingBox().inflate(8.5));

        // 0) Priority #1 TNT Evasion:
        //    - S3: ignores stepCd and cancels ANY animation to blink in-place with i-frames right as TNT detonates (fuse <= 6).
        //    - S2: rolls away from lit TNT (fuse <= 38, within 7.0 blocks) with snappy 1.0s recovery.
        boolean isStyle03Tnt = mob.getTags().contains(SquadRosterManager.TAG_S3_UNLOCKED);
        if (isStyle03Tnt && !tnts.isEmpty() && st.stepIframeTicks <= 0) {
            for (PrimedTnt t : tnts) {
                if (t.getFuse() <= 6 && t.position().distanceTo(mob.position()) <= 7.0) {
                    Vec3 pos = mob.position();
                    SquadNetwork.sendAfterimage(level, mob.getId(), pos.x, pos.y, pos.z);
                    level.playSound(null, mob.blockPosition(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.NEUTRAL, 0.85f, 1.3f);
                    if (patch != null) {
                        CombatAiBrain.playAnim(patch, "epicfight:biped/living/idle");
                    }
                    mob.getNavigation().stop();
                    st.hitDealtThisSwing = false;
                    st.stepIframeTicks = 12; // 0.6s clean explosion i-frame window
                    st.steps++;
                    return;
                }
            }
        } else if (!isStyle03Tnt && st.stepCd <= 0) {
            for (PrimedTnt t : tnts) {
                if (t.getFuse() <= 38 && t.position().distanceTo(mob.position()) <= 7.0) {
                    if (performStep(mob, level, t.position(), enemies, st, true)) return;
                }
            }
        }

        if (enemies.isEmpty()) {
            // In DEFENSIVE or after scope switch, clear stale invalid target
            if (mob.getTarget() instanceof Mob curT && !SquadCoordinator.isValidTargetForScope(mob, playerSim, curT, scope, nowTick)) {
                mob.setTarget(null);
            }
            if (!st.isPlayerSim && playerSim != null && playerSim.isAlive()) {
                double dOwner = mob.distanceTo(playerSim);
                if (dOwner > idleTpDist) {
                    teleportNearAnchor(mob, level, playerSim.position(), st.slotIndex);
                } else if (dOwner > 3.8) {
                    SquadPathing.tryOpenNearbyDoor(mob, level, playerSim.position());
                    var curNavPath = mob.getNavigation().getPath();
                    boolean hasActiveOwnerPath = (curNavPath != null && curNavPath.canReach() && !mob.getNavigation().isDone());
                    if (mob.getNavigation().isDone() || (!hasActiveOwnerPath && nowTick % 8 == 0) || nowTick % 40 == 0) {
                        mob.getNavigation().moveTo(playerSim, 1.2);
                    }
                    // If stuck next to a newly opened door slightly off-axis (e.g. iron door just powered open), align into it
                    if (!hasActiveOwnerPath && st.stuckTicks >= 10) {
                        var probe = mob.getNavigation().createPath(playerSim, 1);
                        if (probe != null && (probe.canReach() || SquadPathing.pathPassesThroughOpenDoor(level, probe))) {
                            mob.getNavigation().moveTo(probe, 1.2);
                        }
                    }
                    SquadPathing.applyAllySeparation(mob, level);

                    // Idle anti-stuck blink: only when genuinely sealed off (no LoS, no reachable path, no open/wood door ahead)
                    if (mode == SquadCoordinator.AlgoMode.COORD_TACTICAL
                            && st.stuckTicks >= 50 && st.stepCd <= 0 && dOwner > 4.5
                            && !mob.hasLineOfSight(playerSim)
                            && !SquadPathing.hasClosedWoodenDoorAhead(mob, level, playerSim.position())) {
                        var ownerPath = mob.getNavigation().getPath();
                        boolean pathOk = (ownerPath != null && (ownerPath.canReach() || SquadPathing.pathPassesThroughOpenDoor(level, ownerPath)));
                        if (!pathOk) {
                            var probe = mob.getNavigation().createPath(playerSim, 1);
                            if (probe != null && (probe.canReach() || SquadPathing.pathPassesThroughOpenDoor(level, probe))) {
                                mob.getNavigation().moveTo(probe, 1.2);
                                st.stuckTicks = 0;
                                pathOk = true;
                            }
                        }
                        if (!pathOk && teleportNearAnchor(mob, level, playerSim.position(), st.slotIndex)) {
                            st.unstuckBlinks++;
                            st.stuckTicks = 0;
                            st.noReachTicks = 0;
                            st.lastNavTargetPos = null;
                            st.lastCheckOwnerDist = -1.0;
                            st.stepCd = 28;
                            return;
                        }
                    }
                } else {
                    // Already close to owner with no enemies: stop moving so we don't step off a safe tile onto magma!
                    mob.getNavigation().stop();
                }
            }
            return;
        }

        // Count nearby threats (using hitbox edge distance for giant bosses!)
        int closeCount = 0;
        double sumX = 0.0, sumZ = 0.0;
        for (Mob e : enemies) {
            double d = SquadCoordinator.edgeDistance(mob, e);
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

        // 2) Instant-consume Heal-over-Time (HoT) for self-use food & drink potions.
        //    No retreat freeze, no target clear, no interrupt loss!
        //    Total healAmt is spread evenly over DEFAULT_HOT_DURATION_TICKS (100t = 5.0s),
        //    so stronger food/potions heal more HP per second over the exact same window.
        float hpPct = mob.getHealth() / Math.max(1.0f, mob.getMaxHealth());
        boolean hasDrink = (rosterRec != null) ? (rosterRec.totalCount(rosterRec.drinks) > 0) : (st.drinkPotions > 0);
        boolean hasFood = (rosterRec != null) ? (rosterRec.totalCount(rosterRec.foods) > 0) : (st.foods > 0);
        st.retreating = false;

        if (st.hotTicksLeft <= 0 && (hasDrink || hasFood)) {
            boolean wantDrink = hasDrink && hpPct <= 0.50f;
            boolean wantFood = !wantDrink && hasFood && hpPct <= 0.70f;
            if (wantDrink || wantFood) {
                float healAmt = wantDrink ? 8.0f : 6.0f;
                String consumedFoodId = null;
                if (rosterRec != null && playerSim instanceof ServerPlayer ownerPlayer) {
                    var list = SquadRosterManager.loadRoster(ownerPlayer);
                    SoldierRecord live = SquadRosterManager.findById(list, rosterRec.id);
                    if (live != null) {
                        var used = live.consumeBest(wantDrink ? live.drinks : live.foods);
                        if (used != null) {
                            healAmt = used.healAmount;
                            if (!wantDrink) consumedFoodId = used.item;
                        }
                        SquadRosterManager.saveRoster(ownerPlayer, list);
                    }
                } else {
                    if (wantDrink) st.drinkPotions--; else st.foods--;
                }
                st.hotTicksLeft = SquadMemberState.DEFAULT_HOT_DURATION_TICKS;
                st.hotHealPerTick = Math.max(0.01f, healAmt / (float) SquadMemberState.DEFAULT_HOT_DURATION_TICKS);
                if (wantDrink) {
                    st.drinkHeals++;
                    level.playSound(null, mob.blockPosition(), SoundEvents.GENERIC_DRINK, SoundSource.NEUTRAL, 0.6f, 1.0f);
                } else {
                    st.foodHeals++;
                    level.playSound(null, mob.blockPosition(), SoundEvents.GENERIC_EAT, SoundSource.NEUTRAL, 0.6f, 1.0f);
                    if (consumedFoodId != null) {
                        int applied = applyFoodEffects(level, mob, consumedFoodId);
                        st.foodBuffsApplied += applied;
                    }
                }
                level.sendParticles(ParticleTypes.HEART, mob.getX(), mob.getY() + 1.8, mob.getZ(), 2, 0.25, 0.1, 0.25, 0.0);
            }
        }
        double nearestEnemyDist = enemies.isEmpty() ? 999.0 : enemies.stream().mapToDouble(e -> e.distanceTo(mob)).min().orElse(999.0);

        // 3) Anti-stuck blink ONLY when sealed away from OWNER (never teleport into an enemy's wall trap or across valid detours!)
        if (mode == SquadCoordinator.AlgoMode.COORD_TACTICAL && st.stuckTicks >= 40 && st.stepCd <= 0) {
            if (!st.isPlayerSim && playerSim != null && playerSim.isAlive()
                    && mob.distanceTo(playerSim) > 4.5 && !mob.hasLineOfSight(playerSim)
                    && !SquadPathing.hasClosedWoodenDoorAhead(mob, level, playerSim.position())) {
                        var ownerPath = mob.getNavigation().getPath();
                        boolean pathOk = (ownerPath != null && (ownerPath.canReach() || SquadPathing.pathPassesThroughOpenDoor(level, ownerPath)));
                        if (!pathOk) {
                            var probe = mob.getNavigation().createPath(playerSim, 1);
                            if (probe != null && (probe.canReach() || SquadPathing.pathPassesThroughOpenDoor(level, probe))) {
                                mob.getNavigation().moveTo(probe, 1.2);
                                st.stuckTicks = 0;
                                pathOk = true;
                            }
                        }
                if (!pathOk && teleportNearAnchor(mob, level, playerSim.position(), st.slotIndex)) {
                    st.unstuckBlinks++;
                    st.stuckTicks = 0;
                    st.noReachTicks = 0;
                    st.lastNavTargetPos = null;
                    st.stepCd = 28;
                    return;
                }
            }
        }

        // Reset hitDealtThisSwing when NPC is no longer inside an AttackAnimation
        if (st.hitDealtThisSwing && (patch == null
                || !(patch.getServerAnimator().getPlayerFor(null).getAnimation().get() instanceof AttackAnimation))) {
            st.hitDealtThisSwing = false;
        }

        // 4) Sharp Evasive Roll / Step (STYLE_02 & STYLE_03 only; STYLE_01 rushes in like a zombie!)
        if (isStyle02) {
            boolean isStyle03 = mob.getTags().contains(SquadRosterManager.TAG_S3_ENDER);
            boolean dangerBlink = isStyle03
                    ? ((hpPct < 0.40f && closeCount >= 1)
                        || st.stunTicksConsecutive >= 2)
                    : ((hpPct < 0.35f && closeCount >= 1)
                        || st.stunTicksConsecutive >= 2);
            if (dangerBlink && st.stepCd <= 0) {
                if (hpPct < 0.45f && nearestEnemyDist > 3.6) mob.setTarget(null);
                if (performStep(mob, level, centroid, enemies, st, false)) {
                    st.stunTicksConsecutive = 0;
                    return;
                }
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

        // 5) Check ranged capability first so melee NPCs skip flying / unreachable high-ledge enemies
        var mainKey = ForgeRegistries.ITEMS.getKey(mob.getMainHandItem().getItem());
        var rangedCfg = (mainKey != null) ? SquadConfigLoader.findRangedWeapon(mainKey.toString()) : null;
        boolean isRanged = (rangedCfg != null);

        Mob target = selectTarget(mob, playerSim, enemies, nowTick, isFlanker, st, isRanged);
        if (target == null) {
            // No reachable enemy on this level — return to owner instead of staring at walls/sky
            SquadCoordinator.claimTarget(mob.getUUID(), st.claimedTargetId, null);
            st.claimedTargetId = null;
            mob.setTarget(null);
            if (!st.isPlayerSim && playerSim != null && playerSim.isAlive() && mob.distanceTo(playerSim) > 3.8) {
                if (nowTick % 6 == 0 || mob.getNavigation().isDone()) {
                    mob.getNavigation().moveTo(playerSim, 1.2);
                }
                SquadPathing.applyAllySeparation(mob, level);
            }
            return;
        }
        SquadCoordinator.claimTarget(mob.getUUID(), st.claimedTargetId, target.getUUID());
        st.claimedTargetId = target.getUUID();
        mob.setTarget(target);
        if (!SquadPathing.hasPhysicalLineOfSight(mob, target)) {
            mob.goalSelector.removeAllGoals(g -> g instanceof AnimatedAttackGoal);
        }
        faceEntity(mob, target);

        double dist = SquadCoordinator.edgeDistance(mob, target);
        double targetDy = Math.abs(target.getY() - mob.getY());

        // 5b) Data-driven p1nero_bow ranged AI (when holding an item listed in ranged_weapons.json)
        if (rangedCfg != null) {
            handleRangedCombat(mob, level, patch, target, enemies, dist, rangedCfg, st, nowTick);
            return;
        }

        // 6) Offense (via mobs_epicfied AnimatedAttackGoal) + smart pathing & unreachable target drop
        boolean hasAnimatedGoal = false;
        for (var wg : mob.goalSelector.getAvailableGoals()) {
            if (wg.getGoal() instanceof AnimatedAttackGoal) {
                hasAnimatedGoal = true;
                break;
            }
        }
        if (!hasAnimatedGoal && st.attackCd <= 0 && dist <= 3.0 && targetDy <= 2.5 && (eState == null || !eState.hurt())) {
            mob.swing(InteractionHand.MAIN_HAND);
            float baseDmg = (rosterRec != null) ? rosterRec.calcAttackDamage() : 6.0f;
            float dmg = (isStyle02 && st.riposteBonus) ? (baseDmg * 1.5f) : baseDmg;
            if (isStyle02) st.riposteBonus = false;
            target.hurt(level.damageSources().mobAttack(mob), dmg);
            st.attackCd = 18;
        }
        if (eState == null || !eState.inaction() || !mob.hasLineOfSight(target)) {
            SquadPathing.moveSmart(mob, target, st.slotIndex, enemies.size(), dist, targetDy, st, nowTick);
            SquadPathing.applyAllySeparation(mob, level);
        }
        if (SquadPathing.dropIfUnreachable(mob, target, st, nowTick, false)) {
            return;
        }
        if (true) return;

        //    STYLE_01: snappy matched-duration offense (require |dY| <= 2.5 so NPCs don't swing at ceilings/floors)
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
                                           Mob target, List<Mob> enemies, double dist,
                                           SquadConfigLoader.RangedWeaponEntry cfg, SquadMemberState st, long nowTick) {
        boolean los = SquadPathing.hasPhysicalLineOfSight(mob, target);
        if (los && dist < cfg.preferredMinDist && st.stepCd <= 0) {
            performStep(mob, level, target.position(), enemies, st, false);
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
            SquadPathing.moveSmart(mob, target, st.slotIndex, enemies.size(), dist, Math.abs(target.getY() - mob.getY()), st, nowTick);
            SquadPathing.applyAllySeparation(mob, level);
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

    private static boolean isSpecialThreat(Mob e) {
        return e.getOffhandItem().is(Items.TNT)
                || e instanceof AbstractSkeleton
                || e instanceof Pillager
                || e.getMainHandItem().is(Items.BOW)
                || e.getMainHandItem().is(Items.CROSSBOW);
    }

    private static Mob selectTarget(PathfinderMob mob, LivingEntity playerSim, List<Mob> enemies,
                                    long nowTick, boolean isFlanker, SquadMemberState st, boolean isRanged) {
        Mob best = null;
        double bestScore = -1e9;
        int validCount = 0;
        Mob loneValid = null;
        for (Mob e : enemies) {
            double dy = Math.abs(e.getY() - mob.getY());
            if (dy > 10.0) continue; // Ignore mobs far above or below
            if (st.isUnreachable(e.getUUID(), nowTick)
                    && !SquadPathing.tryEarlyReacquire(mob, e, st, nowTick, isRanged)) {
                continue; // Ignore temporarily blacklisted unreachable mobs until re-check passes
            }
            if (!isRanged && SquadPathing.isFlyingUnreachable(mob, e, false)) {
                st.markUnreachable(e.getUUID(), nowTick, SquadPathing.UNREACHABLE_BLACKLIST_TICKS);
                st.pathSkips++;
                continue;
            }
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
                                           List<Mob> enemies, SquadMemberState st, float healAmount) {
        if (st.splashPotions > 0) st.splashPotions--;
        st.splashCd = 60;
        st.splashThrows++;
        float before = ally.getHealth();
        ally.heal(healAmount);
        for (Mob e : enemies) {
            if (e.isAlive() && e.distanceTo(ally) <= 3.5 && e.isInvertedHealAndHarm()) {
                e.hurt(level.damageSources().indirectMagic(mob, mob), 6.0f);
            }
        }
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, ally.getX(), ally.getY() + 1.0, ally.getZ(), 10, 0.6, 0.4, 0.6, 0.1);
        level.playSound(null, ally.blockPosition(), SoundEvents.SPLASH_POTION_BREAK, SoundSource.NEUTRAL, 0.8f, 1.0f);
        if (ally.getHealth() > before) st.peels++;
    }

    private static void applySquadCleave(PathfinderMob mob, ServerLevel level, List<Mob> enemies,
                                         double radius, double coneDeg, int maxTargets, float baseDmg, SquadMemberState st) {
        Vec3 pos = mob.position();
        Vec3 lookFlat = new Vec3(mob.getLookAngle().x, 0.0, mob.getLookAngle().z);
        if (lookFlat.lengthSqr() > 0.001) lookFlat = lookFlat.normalize();
        double cosHalf = Math.cos(Math.toRadians(coneDeg * 0.5));
        int hit = 0;
        for (Mob e : enemies) {
            if (!e.isAlive() || hit >= maxTargets || SquadCoordinator.isSameSquad(mob, e)) continue;
            if (SquadCoordinator.edgeDistance(mob, e) > radius) continue;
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

    public static boolean performStep(PathfinderMob mob, ServerLevel level, Vec3 threatPos,
                                      List<Mob> enemies, SquadMemberState st, boolean isTntEvade) {
        Vec3 origin = mob.position();
        Vec3 best = null;
        double bestScore = -1e9;
        boolean isStyle03Step = mob.getTags().contains(SquadRosterManager.TAG_S3_ENDER);
        for (int i = 0; i < 12; i++) {
            double ang = (2.0 * Math.PI * i) / 12.0;
            double dist = isStyle03Step ? (4.5 + (i % 2) * 1.0) : (3.0 + (i % 2) * 0.5);
            BlockPos candBp = findSafeY(level, Mth.floor(origin.x + Math.cos(ang) * dist), Mth.floor(origin.y), Mth.floor(origin.z + Math.sin(ang) * dist));
            if (candBp == null) continue;
            Vec3 cand = new Vec3(candBp.getX() + 0.5, candBp.getY(), candBp.getZ() + 0.5);
            double minE = 15.0;
            for (Mob e : enemies) {
                double d = cand.distanceTo(e.position());
                if (d < minE) minE = d;
            }
            double sc = minE * 2.2 + cand.distanceTo(threatPos) * 1.2;
            if (sc > bestScore) { bestScore = sc; best = cand; }
        }
        Vec3 dir;
        if (best != null) {
            dir = new Vec3(best.x - origin.x, 0.0, best.z - origin.z);
        } else {
            dir = new Vec3(origin.x - threatPos.x, 0.0, origin.z - threatPos.z);
        }
        double hLen = dir.horizontalDistance();
        if (hLen < 0.001) return false;
        dir = dir.scale(1.0 / hLen);

        boolean isStyle03 = mob.getTags().contains(SquadRosterManager.TAG_S3_ENDER);
        LivingEntityPatch<?> patch = CombatAiBrain.getPatch(mob);

        if (isStyle03) {
            // S3: WOM-style Ender Step — instant safe blink (~3.2-4.4 blocks), portal particles,
            // zero roll animation lock, immediately interrupts any current action!
            Vec3 dest = (best != null) ? best : origin.add(dir.scale(3.6));
            BlockPos destBp = findSafeY(level, Mth.floor(dest.x), Mth.floor(origin.y), Mth.floor(dest.z));
            if (destBp != null) {
                // Real Ender Step silhouette (WHITE_AFTERIMAGE) with zero extra root-motion drift after teleportTo
                SquadNetwork.sendAfterimage(level, mob.getId(), origin.x, origin.y, origin.z);
                level.playSound(null, mob.blockPosition(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.NEUTRAL, 0.8f, 1.2f);
                mob.teleportTo(destBp.getX() + 0.5, destBp.getY(), destBp.getZ() + 0.5);
                if (patch != null) {
                    CombatAiBrain.playAnim(patch, "epicfight:biped/living/idle");
                }
                mob.getNavigation().stop();
                st.steps++;
                st.hitDealtThisSwing = false;
                st.stepIframeTicks = isTntEvade ? 10 : 6; // 0.3s normal Ender Step i-frame, 0.5s TNT
                st.stepCd = isTntEvade ? 20 : 60;         // 3.0s normal Ender Step CD, 1.0s TNT
                return true;
            }
        }

        // S2 (or S3 fallback): Snappy step_backward (cancels cleanly to idle when stepIframeTicks reaches 0)
        CombatAiBrain.playAnim(patch, "epicfight:biped/skill/step_backward");
        double rollSpeed = 0.22;
        double rx = dir.x * rollSpeed;
        double ry = Math.max(mob.getDeltaMovement().y, 0.05);
        double rz = dir.z * rollSpeed;
        if (Double.isFinite(rx) && Double.isFinite(ry) && Double.isFinite(rz)) {
            mob.setDeltaMovement(rx, Math.min(0.4, ry), rz);
            mob.hasImpulse = true;
            mob.hurtMarked = true;
        }
        mob.getNavigation().stop();

        level.sendParticles(ParticleTypes.POOF, origin.x, origin.y + 0.3, origin.z, 6, 0.25, 0.1, 0.25, 0.04);
        level.playSound(null, mob.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.NEUTRAL, 0.45f, 1.35f);
        st.steps++;
        st.stepIframeTicks = 10; // 0.5s clean evade window
        boolean isS2Only = mob.getTags().contains(SquadRosterManager.TAG_STYLE_02)
                && !mob.getTags().contains(SquadRosterManager.TAG_STYLE_03);
        st.stepCd = (!isTntEvade && isS2Only) ? 45 : 20; // S2 normal: 2.25s, TNT/S3: 1.0s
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
                double lx = bp.getX() + 0.5;
                double lz = bp.getZ() + 0.5;
                mob.teleportTo(lx, bp.getY(), lz);
                mob.getNavigation().stop();
                mob.getMoveControl().setWantedPosition(lx, bp.getY(), lz, 0.0);
                mob.setDeltaMovement(Vec3.ZERO);
                mob.setZza(0.0f);
                mob.setXxa(0.0f);
                level.sendParticles(ParticleTypes.PORTAL, lx, bp.getY() + 1.0, lz, 8, 0.25, 0.4, 0.25, 0.08);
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
                if (attacker instanceof Mob m && m.isAlive() && !SquadCoordinator.isSameSquad(mob, m)) {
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
                    && !feet.is(Blocks.SOUL_FIRE)
                    && !SquadPathing.isHazardBlock(level, bp)
                    && !SquadPathing.isHazardBlock(level, bp.below())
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
