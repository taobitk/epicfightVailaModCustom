package com.newgame.combatai.mobai;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrownEnderpearl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

/**
 * Modular Forge Goals replacing Improved Mobs + Epic Siege without overriding vanilla navigation.
 * Covers: Awareness/Xray, Ladder, BlockDig, PillarBuild, JumpAtTarget, ItemAI (safe TNT,
 * Fishing Rod pull, Ender Pearl blink), AvoidExplosion/Strafe, EnhancedSwim, VillagerAvoid, Wander.
 */
public final class MobAiGoals {
    private MobAiGoals() {}

    /** AI-01 / AI-02: Extended 48-block awareness & 64-block Xray player targeting (staggered scan). */
    public static class AwarenessXrayTargetGoal extends Goal {
        private final Mob mob;
        private int scanCd;

        public AwarenessXrayTargetGoal(Mob mob) {
            this.mob = mob;
            this.scanCd = Math.abs(mob.getId() * 7) % 20;
        }

        @Override
        public boolean canUse() {
            if (mob.getTarget() != null && mob.getTarget().isAlive()) return false;
            if (--scanCd > 0) return false;
            scanCd = 20;
            return findPlayer() != null;
        }

        @Override
        public boolean canContinueToUse() {
            return false; // One-shot target acquisition; vanilla target keeps chasing
        }

        @Override
        public void start() {
            Player p = findPlayer();
            if (p != null) {
                mob.setTarget(p);
            }
        }

        private Player findPlayer() {
            Level lv = mob.level();
            double maxR = MobAiConfig.XRAY_DISTANCE;
            Player nearest = lv.getNearestPlayer(mob.getX(), mob.getY(), mob.getZ(), maxR,
                    e -> e instanceof Player pl && pl.isAlive() && !pl.isCreative() && !pl.isSpectator());
            if (nearest == null || !lv.isLoaded(nearest.blockPosition())) return null;
            double dist = mob.distanceTo(nearest);
            boolean los = mob.getSensing().hasLineOfSight(nearest);
            double losMax = (mob instanceof net.minecraft.world.entity.monster.AbstractSkeleton)
                    ? MobAiConfig.SKELETON_FIRE_DISTANCE : MobAiConfig.AWARENESS_RADIUS;
            if (los && dist <= losMax) return nearest;
            if (!los && dist <= MobAiConfig.XRAY_DISTANCE) return nearest;
            return null;
        }
    }

    /** AI-09: Climb ladders smoothly toward target located above. */
    public static class LadderClimbGoal extends Goal {
        private final Mob mob;

        public LadderClimbGoal(Mob mob) {
            this.mob = mob;
        }

        @Override
        public boolean canUse() {
            LivingEntity t = mob.getTarget();
            return t != null && t.isAlive() && t.getY() > mob.getY() + 0.6 && mob.onClimbable();
        }

        @Override
        public void tick() {
            Vec3 dm = mob.getDeltaMovement();
            mob.setDeltaMovement(dm.x * 0.85, Math.max(dm.y, 0.22), dm.z * 0.85);
            mob.hasImpulse = true;
        }
    }

    /** AI-10: Undead dig through blocking walls (virtual tool swap, vertical 1x2 pairing, sapper quota, strict blacklist). */
    public static class BlockDigGoal extends Goal {
        private record DigBlockKey(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim, long pos) {}
        private record DigClaim(int mobId, long expiresAt) {}

        private static final long CLAIM_TTL_TICKS = 30L;
        // Dimension-scoped map with TTL so dead/unloaded mobs never leak claims or collide across dimensions.
        private static final java.util.Map<DigBlockKey, DigClaim> ACTIVE_DIG_BLOCKS = new java.util.concurrent.ConcurrentHashMap<>();

        private final Mob mob;
        private BlockPos targetBlock = null;
        private int breakProgress = 0;
        private int maxTicks = 60;
        private int scanCd = 0;

        public BlockDigGoal(Mob mob) {
            this.mob = mob;
            this.scanCd = Math.abs(mob.getId() * 5) % MobAiConfig.DIG_SCAN_INTERVAL;
        }

        private DigBlockKey keyFor(BlockPos pos) {
            return new DigBlockKey(mob.level().dimension(), pos.asLong());
        }

        private boolean isClaimedByOther(BlockPos pos, long now) {
            DigBlockKey k = keyFor(pos);
            DigClaim claim = ACTIVE_DIG_BLOCKS.get(k);
            if (claim == null) return false;
            if (now >= claim.expiresAt()) {
                ACTIVE_DIG_BLOCKS.remove(k, claim);
                return false;
            }
            return claim.mobId() != mob.getId();
        }

        private void claimBlock(BlockPos pos, long now) {
            ACTIVE_DIG_BLOCKS.put(keyFor(pos), new DigClaim(mob.getId(), now + CLAIM_TTL_TICKS));
        }

        private void releaseActiveBlock() {
            if (targetBlock != null) {
                DigBlockKey k = keyFor(targetBlock);
                DigClaim claim = ACTIVE_DIG_BLOCKS.get(k);
                if (claim != null && claim.mobId() == mob.getId()) {
                    ACTIVE_DIG_BLOCKS.remove(k, claim);
                }
            }
        }

        /** Immediately frees any active dig claim held by a dying mob (safety net even if Goal.stop() is skipped). */
        public static void releaseAllForMob(Mob mob) {
            if (mob == null) return;
            var dim = mob.level().dimension();
            int id = mob.getId();
            ACTIVE_DIG_BLOCKS.entrySet().removeIf(e ->
                    e.getKey().dim().equals(dim) && e.getValue().mobId() == id);
        }

        @Override
        public boolean canUse() {
            if (!(mob.level() instanceof ServerLevel sl)) return false;
            LivingEntity t = mob.getTarget();
            if (t == null || !t.isAlive()) return false;
            if (mob.getSensing().hasLineOfSight(t) && !mob.horizontalCollision) return false;
            if (--scanCd > 0) return false;
            scanCd = MobAiConfig.DIG_SCAN_INTERVAL;
            BlockPos bp = findBlockingBlock(t, sl.getGameTime());
            if (bp == null) return false;
            if (!SiegeClusterCoordinator.tryAcquireSapper(sl, mob, t)) return false;
            targetBlock = bp;
            claimBlock(bp, sl.getGameTime());
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            if (targetBlock == null || mob.getTarget() == null || !mob.getTarget().isAlive()) return false;
            if (mob.distanceToSqr(Vec3.atCenterOf(targetBlock)) > 16.0) return false;
            return !MobAiBlacklist.isUndiggable(mob.level(), targetBlock, mob.level().getBlockState(targetBlock));
        }

        @Override
        public void start() {
            breakProgress = 0;
            BlockState st = mob.level().getBlockState(targetBlock);
            float hardness = Math.max(0.5f, st.getDestroySpeed(mob.level(), targetBlock));
            maxTicks = Mth.clamp(Math.round(hardness * 18.0f), 16, 120);
            claimBlock(targetBlock, mob.level().getGameTime());
            // Only swap a virtual tool if the mob isn't already holding a pickaxe in offhand/mainhand.
            if (!mob.getOffhandItem().is(net.minecraft.world.item.Items.IRON_PICKAXE)
                    && !mob.getMainHandItem().is(net.minecraft.world.item.Items.IRON_PICKAXE)) {
                MobLoadoutHelper.swapIn(mob, MobLoadoutHelper.pickDigTool(st), maxTicks + 10);
            }
        }

        @Override
        public void stop() {
            if (targetBlock != null) {
                mob.level().destroyBlockProgress(mob.getId(), targetBlock, -1);
                releaseActiveBlock();
            }
            if (mob.level() instanceof ServerLevel sl) {
                SiegeClusterCoordinator.releaseSapper(sl, mob, mob.getTarget());
            }
            MobLoadoutHelper.restore(mob);
            targetBlock = null;
            breakProgress = 0;
        }

        @Override
        public void tick() {
            if (targetBlock == null) return;
            claimBlock(targetBlock, mob.level().getGameTime());
            mob.getLookControl().setLookAt(Vec3.atCenterOf(targetBlock));
            breakProgress++;
            if (breakProgress % 8 == 0) {
                InteractionHand hand = mob.getOffhandItem().is(net.minecraft.world.item.Items.IRON_PICKAXE)
                        ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
                mob.swing(hand);
                mob.level().playSound(null, targetBlock,
                        mob.level().getBlockState(targetBlock).getSoundType().getHitSound(),
                        SoundSource.HOSTILE, 0.5f, 0.9f);
            }
            int stage = Math.min(9, (breakProgress * 10) / Math.max(1, maxTicks));
            mob.level().destroyBlockProgress(mob.getId(), targetBlock, stage);
            if (breakProgress >= maxTicks) {
                mob.level().destroyBlock(targetBlock, true, mob);
                mob.level().destroyBlockProgress(mob.getId(), targetBlock, -1);
                releaseActiveBlock();
                targetBlock = null;
                breakProgress = 0;
            }
        }

        private BlockPos findBlockingBlock(LivingEntity t, long now) {
            Vec3 dir = t.position().subtract(mob.position());
            double h = dir.horizontalDistance();
            if (h < 0.01) return null;
            Direction facing = Direction.getNearest(dir.x, 0, dir.z);
            BlockPos eyeFront = mob.blockPosition().above().relative(facing);
            BlockPos footFront = mob.blockPosition().relative(facing);
            boolean eyeOk = !MobAiBlacklist.isUndiggable(mob.level(), eyeFront, mob.level().getBlockState(eyeFront));
            boolean footOk = !MobAiBlacklist.isUndiggable(mob.level(), footFront, mob.level().getBlockState(footFront));
            if (!eyeOk && !footOk) return null;

            boolean eyeTaken = isClaimedByOther(eyeFront, now);
            boolean footTaken = isClaimedByOther(footFront, now);

            // Pair vertically into a 1x2 doorway: if the upper block is taken, dig the lower block directly beneath it.
            if (eyeOk && footOk) {
                if (eyeTaken && !footTaken) return footFront;
                if (footTaken && !eyeTaken) return eyeFront;
                if (eyeTaken && footTaken) return null;
                return eyeFront;
            }
            if (eyeOk && !eyeTaken) return eyeFront;
            if (footOk && !footTaken) return footFront;
            return null;
        }
    }

    /** True only when current pathfinding actually reaches close to the target's height and position. */
    static boolean hasReachablePathToTarget(Mob mob, LivingEntity t) {
        net.minecraft.world.level.pathfinder.Path path = mob.getNavigation().getPath();
        if (mob.getNavigation().isDone() || path == null || !path.canReach()) return false;
        BlockPos pathTarget = path.getTarget();
        double pDx = (pathTarget.getX() + 0.5) - t.getX();
        double pDz = (pathTarget.getZ() + 0.5) - t.getZ();
        double pDy = Math.abs(pathTarget.getY() - t.getY());
        return pDy <= 2.0 && Math.hypot(pDx, pDz) <= 3.0;
    }

    /** True when a low solid ceiling blocks immediate upward pillaring/stepping (y+2..y+3). */
    static boolean isLowCeilingBlocked(ServerLevel lv, BlockPos feet, double targetY) {
        int topY = Math.min(feet.getY() + 3, Mth.ceil(targetY) - 1);
        for (int y = feet.getY() + 2; y <= topY; y++) {
            BlockPos check = new BlockPos(feet.getX(), y, feet.getZ());
            if (!lv.isLoaded(check)) return true;
            if (!lv.getBlockState(check).getCollisionShape(lv, check).isEmpty()) return true;
        }
        return false;
    }

    /** True when any solid ceiling/overhang sits directly between the mob and targetY. */
    static boolean isOverheadBlocked(ServerLevel lv, BlockPos feet, double targetY) {
        int topY = Math.min(feet.getY() + 10, Mth.ceil(targetY) - 1);
        for (int y = feet.getY() + 2; y <= topY; y++) {
            BlockPos check = new BlockPos(feet.getX(), y, feet.getZ());
            if (!lv.isLoaded(check)) return true;
            if (!lv.getBlockState(check).getCollisionShape(lv, check).isEmpty()) return true;
        }
        return false;
    }

    /** Finds a nearby open-sky standing spot outside an overhang/roof blocking direct climb. */
    static BlockPos findOverhangEscapePos(ServerLevel lv, Mob mob, LivingEntity t) {
        BlockPos base = mob.blockPosition();
        BlockPos best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (int r = 1; r <= 6; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    BlockPos cand = base.offset(dx, 0, dz);
                    if (!lv.isLoaded(cand)) continue;
                    if (lv.getBlockState(cand.below()).getCollisionShape(lv, cand.below()).isEmpty()) continue;
                    if (!lv.getBlockState(cand).getCollisionShape(lv, cand).isEmpty()) continue;
                    if (!lv.getBlockState(cand.above()).getCollisionShape(lv, cand.above()).isEmpty()) continue;
                    if (isOverheadBlocked(lv, cand, t.getY())) continue;
                    double distToTarget = Math.hypot((cand.getX() + 0.5) - t.getX(), (cand.getZ() + 0.5) - t.getZ());
                    double score = -r * 2.0 - distToTarget * 0.5;
                    if (score > bestScore) {
                        bestScore = score;
                        best = cand;
                    }
                }
            }
            if (best != null) return best;
        }
        return null;
    }

    /** Finds the standable air block immediately in front of a solid wall standing between mob and target. */
    static BlockPos findDirectWallFace(ServerLevel lv, Mob mob, LivingEntity t) {
        double dx = t.getX() - mob.getX();
        double dz = t.getZ() - mob.getZ();
        double h = Math.hypot(dx, dz);
        if (h < 1.2 || h > 12.0) return null;
        double nx = dx / h;
        double nz = dz / h;
        int steps = Math.min(10, Mth.ceil(h));
        BlockPos prevAir = mob.blockPosition();
        for (int i = 1; i <= steps; i++) {
            double px = mob.getX() + nx * i;
            double pz = mob.getZ() + nz * i;
            BlockPos foot = BlockPos.containing(px, mob.getY() + 0.3, pz);
            BlockPos chest = BlockPos.containing(px, mob.getY() + 1.2, pz);
            if (!lv.isLoaded(foot) || !lv.isLoaded(chest)) return null;
            boolean solid = !lv.getBlockState(foot).getCollisionShape(lv, foot).isEmpty()
                    || !lv.getBlockState(chest).getCollisionShape(lv, chest).isEmpty();
            if (solid) {
                if (prevAir.equals(mob.blockPosition())) return null;
                if (!lv.getBlockState(prevAir.below()).getCollisionShape(lv, prevAir.below()).isEmpty()
                        && !isOverheadBlocked(lv, prevAir, t.getY())) {
                    return prevAir;
                }
                return null;
            }
            prevAir = foot;
        }
        return null;
    }

    /** Shared wall probe so WallClimbGoal and PillarBuildGoal agree on when to climb vs pillar. */
    static boolean hasWallToward(Mob mob, LivingEntity t) {
        if (mob.horizontalCollision) return true;
        double dx = t.getX() - mob.getX();
        double dz = t.getZ() - mob.getZ();
        double h = Math.hypot(dx, dz);
        if (h < 0.05) return false;
        double nx = dx / h;
        double nz = dz / h;
        Level lv = mob.level();
        BlockPos fPos = BlockPos.containing(mob.getX() + nx * 0.72, mob.getY() + 0.3, mob.getZ() + nz * 0.72);
        BlockPos cPos = BlockPos.containing(mob.getX() + nx * 0.72, mob.getY() + 1.2, mob.getZ() + nz * 0.72);
        if (lv.isLoaded(fPos) && !lv.getBlockState(fPos).getCollisionShape(lv, fPos).isEmpty()) return true;
        if (lv.isLoaded(cPos) && !lv.getBlockState(cPos).getCollisionShape(lv, cPos).isEmpty()) return true;
        Direction dir = Direction.getNearest(dx, 0, dz);
        BlockPos adj = mob.blockPosition().relative(dir);
        return lv.isLoaded(adj) && !lv.getBlockState(adj).getCollisionShape(lv, adj).isEmpty();
    }

    /** Siege v2: Straight vertical wall/pillar climbing without needing ladders (lightweight CPU). */
    public static class WallClimbGoal extends Goal {
        private final Mob mob;
        private double lastY = 0.0;
        private int stuckTicks = 0;
        private int ceilingTicks = 0;
        private UUID leasedTargetId = null;

        public WallClimbGoal(Mob mob) {
            this.mob = mob;
            this.setFlags(EnumSet.of(Flag.MOVE, Flag.JUMP));
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public boolean canUse() {
            if (!(mob.level() instanceof ServerLevel sl)) return false;
            LivingEntity t = mob.getTarget();
            if (t == null || !t.isAlive()) return false;
            double dy = t.getY() - mob.getY();
            double hDist = Math.hypot(t.getX() - mob.getX(), t.getZ() - mob.getZ());
            if (dy < 0.8 || hDist > 12.0) return false;
            if (!hasWallToward(mob, t)) return false;
            return SiegeClusterCoordinator.tryAcquireClimber(sl, mob, t);
        }

        @Override
        public boolean canContinueToUse() {
            if (!(mob.level() instanceof ServerLevel sl)) return false;
            LivingEntity t = mob.getTarget();
            if (t == null || !t.isAlive()) return false;
            if (leasedTargetId != null && !leasedTargetId.equals(t.getUUID())) return false;
            if (ceilingTicks >= MobAiConfig.WALL_CLIMB_CEILING_TICKS) return false;
            if (stuckTicks >= MobAiConfig.WALL_CLIMB_STUCK_TICKS) return false;
            double dy = t.getY() - mob.getY();
            double hDist = Math.hypot(t.getX() - mob.getX(), t.getZ() - mob.getZ());
            if (dy < -0.2 || hDist > 12.5) return false;
            if (!hasWallToward(mob, t)) return false;
            return SiegeClusterCoordinator.tryAcquireClimber(sl, mob, t);
        }

        @Override
        public void start() {
            lastY = mob.getY();
            stuckTicks = 0;
            ceilingTicks = 0;
            LivingEntity t = mob.getTarget();
            leasedTargetId = t != null ? t.getUUID() : null;
            mob.getNavigation().stop();
        }

        @Override
        public void tick() {
            LivingEntity t = mob.getTarget();
            if (t == null) return;
            mob.getNavigation().stop();
            mob.getLookControl().setLookAt(t, 30.0f, 30.0f);
            double dx = t.getX() - mob.getX();
            double dz = t.getZ() - mob.getZ();
            double dy = t.getY() - mob.getY();
            double h = Math.max(0.1, Math.hypot(dx, dz));
            if (dy <= 0.5 && dy >= -0.2) {
                // Mantle cleanly onto the top lip of the wall/platform
                mob.setDeltaMovement(dx / h * 0.22, 0.36, dz / h * 0.22);
            } else {
                // Steady upward climb with slight inward pressure against the wall face
                mob.setDeltaMovement(dx / h * 0.13, MobAiConfig.WALL_CLIMB_SPEED, dz / h * 0.13);
            }
            mob.hasImpulse = true;
            mob.fallDistance = 0.0f;

            if (mob.verticalCollision && !mob.verticalCollisionBelow) {
                ceilingTicks++;
            } else {
                ceilingTicks = 0;
            }

            if (mob.getY() > lastY + 0.03) {
                lastY = mob.getY();
                stuckTicks = 0;
            } else {
                stuckTicks++;
            }
        }

        @Override
        public void stop() {
            if (mob.level() instanceof ServerLevel sl) {
                boolean stalled = stuckTicks >= MobAiConfig.WALL_CLIMB_STUCK_TICKS
                        || ceilingTicks >= MobAiConfig.WALL_CLIMB_CEILING_TICKS;
                int cd = stalled ? 60 : 0;
                UUID releaseId = leasedTargetId != null ? leasedTargetId
                        : (mob.getTarget() != null ? mob.getTarget().getUUID() : null);
                SiegeClusterCoordinator.releaseClimberById(sl, mob, releaseId, cd);
            }
            stuckTicks = 0;
            ceilingTicks = 0;
            leasedTargetId = null;
        }
    }

    /** Guides undead siegers directly to a climbable wall face instead of detouring under an overhang. */
    public static class WallApproachGoal extends Goal {
        private final Mob mob;
        private BlockPos wallStandPos = null;
        private int activeTicks = 0;
        private int cd = 0;

        public WallApproachGoal(Mob mob) {
            this.mob = mob;
            this.setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (--cd > 0) return false;
            if (!(mob.level() instanceof ServerLevel sl)) return false;
            LivingEntity t = mob.getTarget();
            if (t == null || !t.isAlive()) return false;
            double dy = t.getY() - mob.getY();
            double hDist = Math.hypot(t.getX() - mob.getX(), t.getZ() - mob.getZ());
            if (dy < 2.0 || hDist > 12.0 || !mob.onGround()) return false;
            if (hasWallToward(mob, t)) return false;
            if (hasReachablePathToTarget(mob, t)) return false;
            BlockPos face = findDirectWallFace(sl, mob, t);
            if (face == null) return false;
            wallStandPos = face;
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            if (wallStandPos == null || activeTicks >= 45) return false;
            LivingEntity t = mob.getTarget();
            if (t == null || !t.isAlive()) return false;
            if (hasWallToward(mob, t)) return false;
            if (hasReachablePathToTarget(mob, t)) return false;
            return mob.distanceToSqr(Vec3.atCenterOf(wallStandPos)) > 1.2;
        }

        @Override
        public void start() {
            activeTicks = 0;
            if (wallStandPos != null) {
                mob.getNavigation().moveTo(wallStandPos.getX() + 0.5, wallStandPos.getY(), wallStandPos.getZ() + 0.5, 1.15);
            }
        }

        @Override
        public void tick() {
            activeTicks++;
            if (wallStandPos != null && mob.getNavigation().isDone()) {
                mob.getNavigation().moveTo(wallStandPos.getX() + 0.5, wallStandPos.getY(), wallStandPos.getZ() + 0.5, 1.15);
            }
        }

        @Override
        public void stop() {
            wallStandPos = null;
            activeTicks = 0;
            cd = 30;
        }
    }

    /** AI-11 / Siege v2: Elected single-builder vertical cobblestone column with lease & fail handoff. */
    public static class PillarBuildGoal extends Goal {
        private final Mob mob;
        private int cd = 15;
        private int placed = 0;
        private int failCount = 0;
        private long unreachableSinceTick = -1L;
        private BlockPos lastPlacedPos = null;
        private int escapeCd = 0;

        public PillarBuildGoal(Mob mob) {
            this.mob = mob;
        }

        @Override
        public boolean canUse() {
            if (escapeCd > 0) escapeCd--;
            if (!(mob.level() instanceof ServerLevel sl)) return false;
            if (placed >= MobAiConfig.PILLAR_MAX_PLACED_PER_MOB) return false;
            if (--cd > 0) return false;
            LivingEntity t = mob.getTarget();
            if (t == null || !t.isAlive()) {
                unreachableSinceTick = -1L;
                return false;
            }
            double dy = t.getY() - mob.getY();
            double hDist = Math.hypot(t.getX() - mob.getX(), t.getZ() - mob.getZ());
            boolean continuingOwnPillar = lastPlacedPos != null
                    && mob.blockPosition().below().equals(lastPlacedPos);
            double minDy = continuingOwnPillar ? MobAiConfig.PILLAR_CONTINUE_DY : MobAiConfig.PILLAR_MIN_DY;

            if (dy < minDy || hDist > 10.0 || !mob.onGround()) {
                unreachableSinceTick = -1L;
                return false;
            }
            // Prefer WallClimbGoal whenever a solid wall is already available toward the target
            if (hasWallToward(mob, t)) {
                unreachableSinceTick = -1L;
                return false;
            }
            // Do not stack cobblestone if normal walking pathfinding actually reaches the target
            if (hasReachablePathToTarget(mob, t)) {
                unreachableSinceTick = -1L;
                return false;
            }
            // Do not waste cobblestone stacking directly into a low ceiling; step out instead!
            if (isLowCeilingBlocked(sl, mob.blockPosition(), t.getY())) {
                unreachableSinceTick = -1L;
                if (escapeCd <= 0) {
                    BlockPos escape = findOverhangEscapePos(sl, mob, t);
                    if (escape != null) {
                        mob.getNavigation().moveTo(escape.getX() + 0.5, escape.getY(), escape.getZ() + 0.5, 1.15);
                    }
                    escapeCd = 20;
                }
                return false;
            }

            long now = sl.getGameTime();
            if (!continuingOwnPillar) {
                if (unreachableSinceTick < 0L) {
                    unreachableSinceTick = now;
                    return false;
                }
                if (now - unreachableSinceTick < MobAiConfig.PILLAR_UNREACHABLE_TICKS) {
                    return false;
                }
            }
            return SiegeClusterCoordinator.tryAcquireBuilder(sl, mob, t);
        }

        @Override
        public boolean canContinueToUse() {
            return false;
        }

        @Override
        public void start() {
            if (!(mob.level() instanceof ServerLevel sl)) return;
            LivingEntity t = mob.getTarget();
            BlockPos feet = mob.blockPosition();
            BlockPos head = feet.above(2);
            if (!mob.level().getBlockState(head).isAir() || !mob.level().getBlockState(feet).isAir()) {
                failCount++;
                cd = MobAiConfig.PILLAR_COOLDOWN_TICKS;
                if (failCount >= 2) {
                    SiegeClusterCoordinator.releaseBuilder(sl, mob, t, true);
                    failCount = 0;
                    unreachableSinceTick = -1L;
                }
                return;
            }
            failCount = 0;
            MobLoadoutHelper.swapIn(mob, new ItemStack(Items.COBBLESTONE), MobAiConfig.SWAP_HOLD_TICKS);
            mob.getPersistentData().putLong("hs_pillar_until", mob.level().getGameTime() + MobAiConfig.BUILDER_LEASE_TICKS);
            mob.setPos(feet.getX() + 0.5, feet.getY() + 1.05, feet.getZ() + 0.5);
            mob.level().setBlock(feet, Blocks.COBBLESTONE.defaultBlockState(), 3);
            SiegeClusterCoordinator.registerTempBlock(sl, feet);
            lastPlacedPos = feet.immutable();
            mob.level().playSound(null, feet, SoundEvents.STONE_PLACE, SoundSource.HOSTILE, 0.7f, 1.0f);
            if (t != null) {
                SiegeClusterCoordinator.renewBuilder(sl, mob, t, feet);
            }
            placed++;
            cd = MobAiConfig.PILLAR_COOLDOWN_TICKS;
        }
    }

    /** AI-12: Jump/leap toward target across low ledges/gaps. */
    public static class JumpAtTargetGoal extends Goal {
        private final Mob mob;
        private int cd = 0;

        public JumpAtTargetGoal(Mob mob) {
            this.mob = mob;
        }

        @Override
        public boolean canUse() {
            if (--cd > 0 || !mob.onGround()) return false;
            LivingEntity t = mob.getTarget();
            if (t == null || !t.isAlive()) return false;
            double d = mob.distanceTo(t);
            return d >= 2.2 && d <= 5.0 && (mob.horizontalCollision || t.getY() > mob.getY() + 0.8);
        }

        @Override
        public boolean canContinueToUse() {
            return false;
        }

        @Override
        public void start() {
            LivingEntity t = mob.getTarget();
            if (t == null) return;
            Vec3 dir = t.position().subtract(mob.position()).normalize();
            mob.setDeltaMovement(dir.x * 0.35, MobAiConfig.JUMP_HEIGHT, dir.z * 0.35);
            mob.hasImpulse = true;
            cd = 45;
        }
    }

    /**
     * AI-08 / Siege v2: Utility-scored ItemAI with real hand-swap (OFFHAND for Skeletons) & cluster quotas.
     * Supports curved Lobbed Flank Pearl, Fishing Rod pull-down, and dynamic Safe AI TNT (0 block damage!).
     */
    public static class ItemUseAiGoal extends Goal {
        private final Mob mob;
        private int cd;
        private SiegeClusterCoordinator.ActionType lastAction = SiegeClusterCoordinator.ActionType.NONE;

        public ItemUseAiGoal(Mob mob) {
            this.mob = mob;
            this.cd = 20 + Math.abs(mob.getId() * 13) % 30;
        }

        @Override
        public boolean canUse() {
            if (!mob.getTags().contains(MobAiBlacklist.TAG_AI_ITEM_USER)) return false;
            if (--cd > 0) return false;
            LivingEntity t = mob.getTarget();
            return t != null && t.isAlive() && mob.level() instanceof ServerLevel;
        }

        @Override
        public boolean canContinueToUse() {
            return false;
        }

        @Override
        public void start() {
            LivingEntity t = mob.getTarget();
            if (t == null || !(mob.level() instanceof ServerLevel sl)) return;
            double dist = mob.distanceTo(t);
            double dy = t.getY() - mob.getY();

            // Tier-0 reflex: melee close same-level -> skip gadgets!
            if (Math.abs(dy) < 1.2 && dist <= 3.0 && mob.getSensing().hasLineOfSight(t)) {
                MobLoadoutHelper.restore(mob);
                cd = 20;
                return;
            }

            boolean overhang = SiegeClusterCoordinator.hasOverhangCeiling(sl, t);
            double hys = MobAiConfig.UTILITY_HYSTERESIS;

            // Score candidate actions via Utility AI
            double sPearl = 0.0;
            SiegeClusterCoordinator.PearlShot pearlShot = null;
            if (dy >= 2.5 && dist >= 4.0 && dist <= MobAiConfig.ITEM_PEARL_RANGE) {
                sPearl = SiegeClusterCoordinator.scoreFlankPearl(sl, mob, t, dist, dy);
                if (lastAction == SiegeClusterCoordinator.ActionType.FLANK_PEARL) sPearl += hys;
                if (sPearl > 0.0 && SiegeClusterCoordinator.tryAcquirePearler(sl, mob, t)) {
                    pearlShot = SiegeClusterCoordinator.solveFlankPearl(sl, mob, t);
                    if (pearlShot == null) sPearl = 0.0;
                } else {
                    sPearl = 0.0;
                }
            }

            double sRod = 0.0;
            if (dy >= 2.0 && dist <= MobAiConfig.ITEM_ROD_RANGE && mob.getSensing().hasLineOfSight(t)) {
                sRod = 0.72 + (lastAction == SiegeClusterCoordinator.ActionType.FISHING_PULL ? hys : 0.0);
            }

            double sTnt = 0.0;
            Vec3 tntVel = null;
            long worldDay = Math.max(0L, (sl.getServer() != null ? sl.getServer().overworld().getDayTime() : sl.getDayTime()) / 24000L);
            double tntMult = MobAiConfig.getTntChanceMultiplierForDay(worldDay);
            if (tntMult > 0.0 && (tntMult >= 1.0 || mob.getRandom().nextDouble() < tntMult)
                    && (dy >= 2.0 || (dist >= 4.5 && mob.getSensing().hasLineOfSight(t))) && dist <= MobAiConfig.ITEM_TNT_RANGE) {
                Vec3 candVel = SiegeClusterCoordinator.solveTntVelocity(mob.getEyePosition(), t.position());
                if (SiegeClusterCoordinator.isTntArcClear(sl, mob, mob.getEyePosition(), candVel, t.position())) {
                    tntVel = candVel;
                    sTnt = (overhang ? 0.82 : 0.68) + (lastAction == SiegeClusterCoordinator.ActionType.SAFE_TNT ? hys : 0.0);
                }
            }

            // Pick highest-utility action
            if (sPearl > 0.0 && sPearl >= sRod && sPearl >= sTnt && pearlShot != null) {
                throwFlankPearl(pearlShot, sl);
                SiegeClusterCoordinator.markPearlThrown(sl, mob, t);
                lastAction = SiegeClusterCoordinator.ActionType.FLANK_PEARL;
                cd = MobAiConfig.ITEM_AI_COOLDOWN_TICKS;
                return;
            }
            if (sRod >= sTnt && sRod > 0.0 && SiegeClusterCoordinator.tryAcquireDisruptor(sl, mob, t)) {
                pullTargetDown(t, sl);
                SiegeClusterCoordinator.markDisruptorUsed(sl, mob, t);
                lastAction = SiegeClusterCoordinator.ActionType.FISHING_PULL;
                cd = MobAiConfig.ITEM_AI_COOLDOWN_TICKS;
                return;
            }
            if (sTnt > 0.0 && tntVel != null && SiegeClusterCoordinator.tryAcquireDisruptor(sl, mob, t)) {
                throwSafeTnt(t, sl, tntVel);
                SiegeClusterCoordinator.markDisruptorUsed(sl, mob, t);
                lastAction = SiegeClusterCoordinator.ActionType.SAFE_TNT;
                cd = MobAiConfig.ITEM_AI_COOLDOWN_TICKS + 20;
                return;
            }
            cd = 25;
        }

        private void throwSafeTnt(LivingEntity t, ServerLevel sl, Vec3 vel) {
            MobLoadoutHelper.swapIn(mob, new ItemStack(Items.TNT), MobAiConfig.SWAP_HOLD_TICKS);
            PrimedTnt tnt = new PrimedTnt(sl, mob.getX(), mob.getEyeY(), mob.getZ(), mob);
            tnt.addTag(MobAiBlacklist.TAG_AI_TNT);
            tnt.setFuse(52);
            tnt.setDeltaMovement(vel);
            sl.addFreshEntity(tnt);
            sl.playSound(null, mob.blockPosition(), SoundEvents.TNT_PRIMED, SoundSource.HOSTILE, 0.8f, 1.1f);
            mob.swing(MobLoadoutHelper.chooseSwapSlot(mob) == net.minecraft.world.entity.EquipmentSlot.OFFHAND
                    ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        }

        private void pullTargetDown(LivingEntity t, ServerLevel sl) {
            MobLoadoutHelper.swapIn(mob, new ItemStack(Items.FISHING_ROD), MobAiConfig.SWAP_HOLD_TICKS);
            Vec3 pull = mob.position().subtract(t.position());
            double len = Math.max(0.1, pull.horizontalDistance());
            t.setDeltaMovement(pull.x / len * 0.75, Math.min(-0.25, t.getDeltaMovement().y - 0.15), pull.z / len * 0.75);
            t.hurtMarked = true;
            sl.playSound(null, mob.blockPosition(), SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.HOSTILE, 0.9f, 0.9f);
            mob.swing(MobLoadoutHelper.chooseSwapSlot(mob) == net.minecraft.world.entity.EquipmentSlot.OFFHAND
                    ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        }

        private void throwFlankPearl(SiegeClusterCoordinator.PearlShot shot, ServerLevel sl) {
            MobLoadoutHelper.swapIn(mob, new ItemStack(Items.ENDER_PEARL), MobAiConfig.SWAP_HOLD_TICKS);
            ThrownEnderpearl pearl = new ThrownEnderpearl(sl, mob);
            pearl.setDeltaMovement(shot.velocity());
            sl.addFreshEntity(pearl);
            sl.playSound(null, mob.blockPosition(), SoundEvents.ENDER_PEARL_THROW, SoundSource.HOSTILE, 0.9f, 1.0f);
            mob.swing(MobLoadoutHelper.chooseSwapSlot(mob) == net.minecraft.world.entity.EquipmentSlot.OFFHAND
                    ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        }
    }

    /** Siege v2: Anti-escape ring for excess mobs waiting around the base of an elevated target. */
    public static class RingCatcherGoal extends Goal {
        private final PathfinderMob mob;
        private int repathCd = 20;

        public RingCatcherGoal(PathfinderMob mob) {
            this.mob = mob;
        }

        @Override
        public boolean canUse() {
            if (!(mob.level() instanceof ServerLevel sl)) return false;
            LivingEntity t = mob.getTarget();
            if (t == null || !t.isAlive()) return false;
            double dy = t.getY() - mob.getY();
            if (dy < 2.5 || mob.horizontalCollision) return false;
            if (--repathCd > 0) return false;
            SiegeClusterCoordinator.SiegeCluster c = SiegeClusterCoordinator.getCluster(sl, t.getUUID());
            if (c == null) return false;
            UUID id = mob.getUUID();
            return !id.equals(c.primaryBuilderId) && !id.equals(c.backupBuilderId)
                    && !c.activeClimbers.containsKey(id) && !c.activeSappers.containsKey(id);
        }

        @Override
        public boolean canContinueToUse() {
            return false;
        }

        @Override
        public void start() {
            LivingEntity t = mob.getTarget();
            if (t == null) return;
            repathCd = 35;
            double angle = ((mob.getId() * 137.508) % 360.0) * (Math.PI / 180.0);
            double radius = 4.5 + (Math.abs(mob.getId()) % 3);
            double tx = t.getX() + Math.cos(angle) * radius;
            double tz = t.getZ() + Math.sin(angle) * radius;
            mob.getNavigation().moveTo(tx, mob.getY(), tz, 1.0);
        }
    }

    /** AI-07: Flee imminent dangerous TNT (ignores safe allied hs_ai_tnt). */
    public static class AvoidExplosionStrafeGoal extends Goal {
        private final PathfinderMob mob;
        private Vec3 fleeTarget = null;

        public AvoidExplosionStrafeGoal(PathfinderMob mob) {
            this.mob = mob;
            this.setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            List<PrimedTnt> tnts = mob.level().getEntitiesOfClass(PrimedTnt.class, mob.getBoundingBox().inflate(7.0),
                    tnt -> !(tnt.getTags().contains(MobAiBlacklist.TAG_AI_TNT)
                            && MobAiBlacklist.isManagedHostile(tnt.getOwner())));
            if (tnts.isEmpty()) return false;
            PrimedTnt nearest = tnts.get(0);
            Vec3 away = mob.position().subtract(nearest.position());
            if (away.lengthSqr() < 0.01) away = new Vec3(1, 0, 0);
            fleeTarget = mob.position().add(away.normalize().scale(8.0));
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            return fleeTarget != null && !mob.level().getEntitiesOfClass(PrimedTnt.class, mob.getBoundingBox().inflate(7.5),
                    tnt -> !(tnt.getTags().contains(MobAiBlacklist.TAG_AI_TNT)
                            && MobAiBlacklist.isManagedHostile(tnt.getOwner()))).isEmpty();
        }

        @Override
        public void tick() {
            if (fleeTarget != null) {
                if (mob.getNavigation().isDone()) {
                    mob.getNavigation().moveTo(fleeTarget.x, fleeTarget.y, fleeTarget.z, 1.35);
                }
                Vec3 dir = fleeTarget.subtract(mob.position());
                double h = dir.horizontalDistance();
                if (h > 0.1) {
                    mob.getMoveControl().setWantedPosition(fleeTarget.x, fleeTarget.y, fleeTarget.z, 1.35);
                }
            }
        }

        @Override
        public void stop() {
            fleeTarget = null;
        }
    }

    /** AI-04: Keep chasing mobs buoyant & steering cleanly across deep water. */
    public static class EnhancedSwimGoal extends Goal {
        private final Mob mob;

        public EnhancedSwimGoal(Mob mob) {
            this.mob = mob;
        }

        @Override
        public boolean canUse() {
            return mob.isInWater() && mob.getTarget() != null && mob.getTarget().isAlive();
        }

        @Override
        public void tick() {
            LivingEntity t = mob.getTarget();
            if (t == null) return;
            Vec3 dm = mob.getDeltaMovement();
            Vec3 dir = t.position().subtract(mob.position()).normalize();
            double up = (mob.isUnderWater() || t.getY() >= mob.getY()) ? 0.06 : 0.02;
            mob.setDeltaMovement(dm.x + dir.x * 0.035, Math.min(0.18, dm.y + up), dm.z + dir.z * 0.035);
            mob.hasImpulse = true;
        }
    }

    /** AI-06: Villagers actively flee nearby hostile undead mobs. */
    public static class VillagerAvoidHostileGoal extends Goal {
        private final Villager villager;
        private Monster threat;

        public VillagerAvoidHostileGoal(Villager villager) {
            this.villager = villager;
            this.setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            List<Monster> near = villager.level().getEntitiesOfClass(Monster.class, villager.getBoundingBox().inflate(10.0),
                    m -> m.isAlive() && !MobAiBlacklist.isExcluded(m));
            if (near.isEmpty()) return false;
            threat = near.get(0);
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            return threat != null && threat.isAlive() && villager.distanceTo(threat) < 13.0;
        }

        @Override
        public void tick() {
            if (threat == null) return;
            if (villager.getNavigation().isDone()) {
                Vec3 pos = DefaultRandomPos.getPosAway(villager, 12, 5, threat.position());
                if (pos != null) {
                    villager.getNavigation().moveTo(pos.x, pos.y, pos.z, 0.85);
                } else {
                    Vec3 away = villager.position().subtract(threat.position()).normalize().scale(8.0);
                    villager.getNavigation().moveTo(villager.getX() + away.x, villager.getY(), villager.getZ() + away.z, 0.85);
                }
            }
        }
    }

    /** AI-05: Low-cost extended wandering so idle mobs do not stand frozen. */
    public static class ExtendedWanderGoal extends Goal {
        private final PathfinderMob mob;
        private int cd;

        public ExtendedWanderGoal(PathfinderMob mob) {
            this.mob = mob;
            this.cd = 40 + Math.abs(mob.getId() * 11) % 60;
        }

        @Override
        public boolean canUse() {
            if (mob.getTarget() != null) return false;
            if (--cd > 0) return false;
            cd = 60 + mob.getRandom().nextInt(60);
            return mob.getNavigation().isDone();
        }

        @Override
        public boolean canContinueToUse() {
            return false;
        }

        @Override
        public void start() {
            Vec3 pos = DefaultRandomPos.getPos(mob, 14, 5);
            if (pos != null) {
                mob.getNavigation().moveTo(pos.x, pos.y, pos.z, 0.9);
            }
        }
    }
}
