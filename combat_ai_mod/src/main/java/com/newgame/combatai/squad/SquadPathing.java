package com.newgame.combatai.squad;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import java.util.List;
import java.util.Locale;

/**
 * Lightweight pathfinding & steering controller for custom squad NPCs:
 *  - Configures native GroundPathNavigation (doors, float, hazard maluses).
 *  - Throttles repaths to save CPU.
 *  - Detects & blacklists unreachable targets (high ledges, flying mobs, sealed walls)
 *    so melee NPCs immediately switch to reachable targets instead of freezing.
 *  - Applies gentle horizontal ally separation so squads don't jam narrow doorways.
 */
public final class SquadPathing {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final long UNREACHABLE_BLACKLIST_TICKS = 120L; // 6.0s
    private static final int NO_REACH_THRESHOLD_TICKS = 16;      // 0.8s without valid path -> drop target
    private static final int STUCK_DROP_TARGET_TICKS = 35;       // 1.75s stuck approaching enemy -> drop target

    private SquadPathing() {}

    /** One-time hazard avoidance & door traversal setup on the NPC's native GroundPathNavigation. */
    public static void configureHazardAvoidance(PathfinderMob mob, SquadMemberState st) {
        if (st.pathingConfigured) return;
        st.pathingConfigured = true;
        mob.setPathfindingMalus(BlockPathTypes.LAVA, -1.0f);
        mob.setPathfindingMalus(BlockPathTypes.DANGER_FIRE, 16.0f);
        mob.setPathfindingMalus(BlockPathTypes.DAMAGE_FIRE, 16.0f);
        mob.setPathfindingMalus(BlockPathTypes.DANGER_OTHER, 12.0f);
        mob.setPathfindingMalus(BlockPathTypes.DAMAGE_OTHER, 12.0f);
        mob.setPathfindingMalus(BlockPathTypes.DANGER_POWDER_SNOW, 8.0f);
        mob.setPathfindingMalus(BlockPathTypes.DOOR_WOOD_CLOSED, 0.0f);
        mob.setPathfindingMalus(BlockPathTypes.DOOR_OPEN, 0.0f);
        if (mob.getNavigation() instanceof GroundPathNavigation gn) {
            gn.setCanOpenDoors(true);
            gn.setCanPassDoors(true);
            gn.setCanFloat(true);
            if (gn.getNodeEvaluator() != null) {
                gn.getNodeEvaluator().setCanOpenDoors(true);
                gn.getNodeEvaluator().setCanPassDoors(true);
            }
        }
    }

    /** True if the mob is a flying/hovering threat that a melee NPC cannot reach on foot. */
    public static boolean isFlyingUnreachable(PathfinderMob mob, Mob target, boolean isRanged) {
        if (isRanged || target == null) return false;
        double dy = target.getY() - mob.getY();
        if (dy <= 2.2) return false;
        if (target instanceof Phantom || target instanceof Ghast || target instanceof Vex) return true;
        if (target instanceof Blaze && dy > 2.8) return true;
        if (target.isNoGravity() && dy > 2.6) return true;
        if (!target.onGround() && dy > 3.2) {
            BlockPos below = target.blockPosition().below();
            ServerLevel sl = (ServerLevel) mob.level();
            if (sl.getBlockState(below).isAir() && sl.getBlockState(below.below()).isAir()) {
                return true;
            }
        }
        return false;
    }

    /** Checks if the current path actually ends near the target (XZ/Y tolerance). */
    public static boolean pathReachesTarget(Path path, Mob target) {
        if (path == null) return false;
        if (path.canReach()) return true;
        var end = path.getEndNode();
        if (end == null) return false;
        double dx = (end.x + 0.5) - target.getX();
        double dy = end.y - target.getY();
        double dz = (end.z + 0.5) - target.getZ();
        return (dx * dx + dz * dz) <= 6.25 && Math.abs(dy) <= 1.8;
    }

    /** True if the current path passes through or ends directly adjacent to a closed hand-openable door. */
    public static boolean pathHasClosedWoodenDoor(ServerLevel level, Path path) {
        if (path == null) return false;
        int idx = path.getNextNodeIndex();
        int max = Math.min(path.getNodeCount(), idx + 4);
        for (int i = Math.max(0, idx - 1); i < max; i++) {
            BlockPos bp = path.getNode(i).asBlockPos();
            if (isClosedHandDoor(level, bp) || isClosedHandDoor(level, bp.above())) return true;
        }
        var end = path.getEndNode();
        if (end != null) {
            BlockPos ep = end.asBlockPos();
            int[][] dirs = {{1,0},{-1,0},{0,1},{0,-1}};
            for (int[] d : dirs) {
                if (isClosedHandDoor(level, ep.offset(d[0], 0, d[1]))) return true;
            }
        }
        return false;
    }

    /** True if there is a closed hand-openable wooden door within radius blocks horizontally. */
    public static boolean hasClosedWoodenDoorNearby(PathfinderMob mob, ServerLevel level, int radius) {
        BlockPos base = mob.blockPosition();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (isClosedHandDoor(level, base.offset(dx, 0, dz))
                        || isClosedHandDoor(level, base.offset(dx, 1, dz))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isClosedHandDoor(ServerLevel level, BlockPos bp) {
        BlockState bs = level.getBlockState(bp);
        return bs.getBlock() instanceof DoorBlock db && db.type().canOpenByHand() && !bs.getValue(DoorBlock.OPEN);
    }

    /** Proactively opens any closed hand-openable wooden door right along the NPC's path or within 2 blocks. */
    public static void tryOpenNearbyDoor(PathfinderMob mob, ServerLevel level) {
        Path path = mob.getNavigation().getPath();
        if (path != null) {
            int idx = path.getNextNodeIndex();
            int end = Math.min(path.getNodeCount(), idx + 4);
            for (int i = Math.max(0, idx - 1); i < end; i++) {
                BlockPos np = path.getNode(i).asBlockPos();
                if (np.distToCenterSqr(mob.position()) <= 9.0) {
                    openDoorIfClosed(mob, level, np);
                    openDoorIfClosed(mob, level, np.above());
                }
            }
        }
        BlockPos base = mob.blockPosition();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (dx == 0 && dz == 0) continue;
                openDoorIfClosed(mob, level, base.offset(dx, 0, dz));
                openDoorIfClosed(mob, level, base.offset(dx, 1, dz));
            }
        }
    }

    private static void openDoorIfClosed(PathfinderMob mob, ServerLevel level, BlockPos bp) {
        BlockState bs = level.getBlockState(bp);
        if (bs.getBlock() instanceof DoorBlock db && db.type().canOpenByHand() && !bs.getValue(DoorBlock.OPEN)) {
            db.setOpen(mob, level, bs, bp, true);
        }
    }

    /** Smart throttled pathing toward the selected target, with flanking offset for lone enemies. */
    public static void moveSmart(PathfinderMob mob, Mob target, int slotIndex, int enemyCount,
                                 double dist, double targetDy, SquadMemberState st, long nowTick) {
        if (mob.level() instanceof ServerLevel sl) {
            tryOpenNearbyDoor(mob, sl);
        }
        if (dist <= 2.4 && targetDy <= 2.2) return;
        boolean needRepath = (st.lastNavTargetPos == null)
                || (target.position().distanceToSqr(st.lastNavTargetPos) >= 2.25)
                || mob.getNavigation().isDone()
                || (nowTick % 12 == 0);
        if (needRepath) {
            st.lastNavTargetPos = target.position();
            boolean moved;
            if (enemyCount == 1 && !st.isPlayerSim && dist <= 6.0 && targetDy <= 1.5 && mob.hasLineOfSight(target)) {
                double ang = slotIndex * (2.0 * Math.PI / 3.0);
                moved = mob.getNavigation().moveTo(
                        target.getX() + Math.cos(ang) * 2.0,
                        target.getY(),
                        target.getZ() + Math.sin(ang) * 2.0,
                        1.25
                );
                if (!moved) {
                    moved = mob.getNavigation().moveTo(target, 1.25);
                }
            } else {
                moved = mob.getNavigation().moveTo(target, 1.25);
            }
            if (!moved && dist > 3.2) {
                st.noReachTicks += 4;
            }
        }
        // Anti-freeze nudge ONLY with direct LoS & same floor (never ram into walls!)
        if (dist > 2.6 && dist <= 8.0 && targetDy <= 1.0 && mob.hasLineOfSight(target)
                && mob.onGround() && mob.getDeltaMovement().horizontalDistanceSqr() < 0.015) {
            Vec3 dir = new Vec3(target.getX() - mob.getX(), 0.0, target.getZ() - mob.getZ());
            double hLen = dir.horizontalDistance();
            if (hLen > 0.01) {
                mob.setDeltaMovement((dir.x / hLen) * 0.20, mob.getDeltaMovement().y, (dir.z / hLen) * 0.20);
            }
        }
    }

    /**
     * Checks if the active target is unreachable (flying, high ledge, or sealed wall).
     * Returns true if the target was blacklisted & cleared this tick so caller can immediately switch.
     */
    public static boolean dropIfUnreachable(PathfinderMob mob, Mob target, SquadMemberState st,
                                            long nowTick, boolean isRanged) {
        if (isRanged) {
            st.noReachTicks = 0;
            return false;
        }
        if (st.lastNoReachTargetId == null || !st.lastNoReachTargetId.equals(target.getUUID())) {
            st.lastNoReachTargetId = target.getUUID();
            st.noReachTicks = 0;
        }

        double dist = SquadCoordinator.edgeDistance(mob, target);
        double dy = target.getY() - mob.getY();
        boolean hasLos = mob.hasLineOfSight(target);

        // Fast-drop flying mobs hovering out of melee reach
        if (isFlyingUnreachable(mob, target, false)) {
            return blacklist(mob, target, st, nowTick, dist, dy, "flying");
        }

        // Only treat target as safely in melee range when there is NO solid wall blocking LoS!
        if (hasLos && dist <= 3.2 && Math.abs(dy) <= 2.2) {
            st.noReachTicks = 0;
            return false;
        }

        Path navPath = mob.getNavigation().getPath();
        boolean doorNear = (mob.level() instanceof ServerLevel slDoor)
                && (pathHasClosedWoodenDoor(slDoor, navPath) || hasClosedWoodenDoorNearby(mob, slDoor, 2));
        boolean reachable = pathReachesTarget(navPath, target) && (hasLos || dist > 3.2 || doorNear);
        if (reachable || doorNear) {
            st.noReachTicks = Math.max(0, st.noReachTicks - 2);
        } else {
            if (nowTick % 4 == 0) {
                st.noReachTicks += 4;
            }
            // Fast-track when pathing is already finished/empty while target is elevated or behind a solid wall
            if (mob.getNavigation().isDone() && (dy > 2.5 || !hasLos)) {
                st.noReachTicks = Math.max(st.noReachTicks, NO_REACH_THRESHOLD_TICKS);
            }
        }

        boolean failedNoReach = st.noReachTicks >= NO_REACH_THRESHOLD_TICKS;
        boolean failedStuck = st.stuckTicks >= STUCK_DROP_TARGET_TICKS;
        if (failedNoReach || failedStuck) {
            String reason = (dy > 2.8) ? "high_ledge" : (failedNoReach ? "no_path" : "stuck_wall");
            return blacklist(mob, target, st, nowTick, dist, dy, reason);
        }
        return false;
    }

    private static boolean blacklist(PathfinderMob mob, Mob target, SquadMemberState st,
                                     long nowTick, double dist, double dy, String reason) {
        st.markUnreachable(target.getUUID(), nowTick, UNREACHABLE_BLACKLIST_TICKS);
        st.noReachTicks = 0;
        st.stuckTicks = 0;
        st.lastNavTargetPos = null;
        st.pathSkips++;
        SquadCoordinator.claimTarget(mob.getUUID(), st.claimedTargetId, null);
        st.claimedTargetId = null;
        mob.setTarget(null);
        mob.getNavigation().stop();
        LOGGER.debug(String.format(Locale.ROOT,
                "[PATH_SKIP] npc=%s target=%s dy=%.1f dist=%.1f reason=%s",
                mob.getName().getString(), target.getType().toShortString(), dy, dist, reason));
        return true;
    }

    /** Gentle horizontal separation steering so squad allies don't jam narrow doors or corridors. */
    public static void applyAllySeparation(PathfinderMob mob, ServerLevel level) {
        if (!mob.onGround()) return;
        List<LivingEntity> nearby = level.getEntitiesOfClass(LivingEntity.class,
                mob.getBoundingBox().inflate(1.15, 0.6, 1.15),
                e -> e.isAlive() && e != mob && SquadCoordinator.isSameSquad(mob, e) && !(e instanceof net.minecraft.world.entity.player.Player));
        if (nearby.isEmpty()) return;
        double pushX = 0.0, pushZ = 0.0;
        for (LivingEntity other : nearby) {
            double dx = mob.getX() - other.getX();
            double dz = mob.getZ() - other.getZ();
            double dSq = dx * dx + dz * dz;
            if (dSq > 0.0001 && dSq < 1.32) {
                double d = Math.sqrt(dSq);
                double w = (1.15 - d) / 1.15;
                pushX += (dx / d) * w;
                pushZ += (dz / d) * w;
            }
        }
        double len = Math.sqrt(pushX * pushX + pushZ * pushZ);
        if (len > 0.01) {
            double strength = Math.min(0.065, len * 0.05);
            Vec3 cur = mob.getDeltaMovement();
            double nx = cur.x + (pushX / len) * strength;
            double nz = cur.z + (pushZ / len) * strength;
            if (Double.isFinite(nx) && Double.isFinite(nz)) {
                mob.setDeltaMovement(nx, cur.y, nz);
            }
        }
    }
}
