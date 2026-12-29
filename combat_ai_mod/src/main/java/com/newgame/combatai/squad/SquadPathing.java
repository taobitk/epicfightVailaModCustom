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
        var followAttr = mob.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE);
        if (followAttr != null && followAttr.getBaseValue() < 32.0) {
            followAttr.setBaseValue(32.0);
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
                if (isClosedHandDoor(level, ep.offset(d[0], 0, d[1]))
                        || isClosedHandDoor(level, ep.offset(d[0], 1, d[1]))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** True if there is a closed hand-openable wooden door directly ahead toward target/movement (never behind solid walls). */
    public static boolean hasClosedWoodenDoorAhead(PathfinderMob mob, ServerLevel level, Vec3 targetPos) {
        BlockPos door = findAheadDoor(mob, level, targetPos, true);
        return door != null;
    }

    private static boolean isClosedHandDoor(ServerLevel level, BlockPos bp) {
        BlockState bs = level.getBlockState(bp);
        return bs.getBlock() instanceof DoorBlock db && db.type().canOpenByHand() && !bs.getValue(DoorBlock.OPEN);
    }

    private static boolean isAnyPassableOrHandDoor(ServerLevel level, BlockPos bp) {
        BlockState bs = level.getBlockState(bp);
        if (!(bs.getBlock() instanceof DoorBlock db)) return false;
        return db.type().canOpenByHand() || bs.getValue(DoorBlock.OPEN);
    }

    /**
     * Finds a door on the NPC's active path or directly ahead along the path-end / target vector,
     * supporting both lower/upper halves and 1-block-up thresholds without touching unrelated doors behind walls.
     */
    private static BlockPos findAheadDoor(PathfinderMob mob, ServerLevel level, Vec3 targetPos, boolean closedHandOnly) {
        Path path = mob.getNavigation().getPath();
        if (path != null) {
            int idx = path.getNextNodeIndex();
            int end = Math.min(path.getNodeCount(), idx + 4);
            for (int i = Math.max(0, idx - 1); i < end; i++) {
                BlockPos np = path.getNode(i).asBlockPos();
                if (np.distToCenterSqr(mob.position()) <= 9.0) {
                    for (int dy = 0; dy <= 1; dy++) {
                        BlockPos c = np.offset(0, dy, 0);
                        if (closedHandOnly ? isClosedHandDoor(level, c) : isAnyPassableOrHandDoor(level, c)) {
                            return normalizeDoorBase(level, c);
                        }
                    }
                }
            }
        }
        // If path ends short before a doorway (or is null), probe 1-2 blocks ahead along movement / target direction
        Vec3 aim = null;
        if (path != null && path.getEndNode() != null && !path.canReach()) {
            var en = path.getEndNode();
            if (targetPos != null) {
                aim = targetPos.subtract(en.x + 0.5, en.y, en.z + 0.5);
            }
        }
        if ((aim == null || aim.horizontalDistanceSqr() < 0.04) && targetPos != null) {
            aim = targetPos.subtract(mob.position());
        }
        if (aim == null || aim.horizontalDistanceSqr() < 0.01) return null;
        double hx = aim.x;
        double hz = aim.z;
        int stepX = Math.abs(hx) >= Math.abs(hz) * 0.5 ? (hx > 0 ? 1 : -1) : 0;
        int stepZ = Math.abs(hz) >= Math.abs(hx) * 0.5 ? (hz > 0 ? 1 : -1) : 0;
        BlockPos base = mob.blockPosition();
        int[][] offsets = {
                {stepX, 0, stepZ}, {stepX, 1, stepZ},
                {stepX, 0, 0}, {stepX, 1, 0},
                {0, 0, stepZ}, {0, 1, stepZ},
                {stepX * 2, 0, stepZ * 2}, {stepX * 2, 1, stepZ * 2}
        };
        for (int[] off : offsets) {
            if (off[0] == 0 && off[2] == 0) continue;
            BlockPos c = base.offset(off[0], off[1], off[2]);
            if (c.distToCenterSqr(mob.position()) > 6.25) continue;
            if (closedHandOnly ? isClosedHandDoor(level, c) : isAnyPassableOrHandDoor(level, c)) {
                BlockPos doorBase = normalizeDoorBase(level, c);
                if (canReachDoorWithoutWall(mob, level, doorBase)) {
                    return doorBase;
                }
            }
        }
        return null;
    }

    /** True if two collider rays (foot & head height) reach the door itself without hitting walls or 1-block slab gaps. */
    private static boolean canReachDoorWithoutWall(PathfinderMob mob, ServerLevel level, BlockPos doorBase) {
        double baseY = Math.max(mob.getY(), doorBase.getY());
        double[] offsets = {0.30, 1.50};
        for (double oy : offsets) {
            Vec3 start = new Vec3(mob.getX(), baseY + oy, mob.getZ());
            Vec3 end = new Vec3(doorBase.getX() + 0.5, baseY + oy, doorBase.getZ() + 0.5);
            var hit = level.clip(new net.minecraft.world.level.ClipContext(
                    start, end,
                    net.minecraft.world.level.ClipContext.Block.COLLIDER,
                    net.minecraft.world.level.ClipContext.Fluid.NONE,
                    mob));
            if (hit.getType() != net.minecraft.world.phys.HitResult.Type.MISS) {
                BlockPos hp = hit.getBlockPos();
                if (!hp.equals(doorBase) && !hp.equals(doorBase.above())) {
                    return false;
                }
            }
        }
        return true;
    }

    private static BlockPos normalizeDoorBase(ServerLevel level, BlockPos bp) {
        BlockState bs = level.getBlockState(bp);
        if (bs.getBlock() instanceof DoorBlock && bs.getValue(DoorBlock.HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER) {
            return bp.below();
        }
        return bp;
    }

    /** Proactively opens closed hand-openable doors along the NPC's route and assists stepping up 1-block thresholds. */
    public static void tryOpenNearbyDoor(PathfinderMob mob, ServerLevel level, Vec3 targetPos) {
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
        BlockPos aheadDoor = findAheadDoor(mob, level, targetPos, false);
        if (aheadDoor != null) {
            openDoorIfClosed(mob, level, aheadDoor);
            // Assist 1-block step-up and clearing narrow doorways (WalkNodeEvaluator treats open door on +1 block as 2m tall!)
            double dyDoor = aheadDoor.getY() - mob.getY();
            Vec3 safeCenter = openDoorSafeCenter(level, aheadDoor);
            double dx = safeCenter.x - mob.getX();
            double dz = safeCenter.z - mob.getZ();
            double hDistSq = dx * dx + dz * dz;
            Path curPath = mob.getNavigation().getPath();
            boolean pathBlocked = (curPath == null || !curPath.canReach());
            if (isDoorNowOpen(level, aheadDoor) && pathBlocked && dyDoor >= -0.25 && dyDoor <= 1.25 && hDistSq <= 3.2) {
                // Only assist while the door is still between NPC and target (never pull NPC backward past the door!)
                double toDoorX = safeCenter.x - mob.getX();
                double toDoorZ = safeCenter.z - mob.getZ();
                double aimX = toDoorX;
                double aimZ = toDoorZ;
                if (targetPos != null) {
                    double toTgtX = targetPos.x - mob.getX();
                    double toTgtZ = targetPos.z - mob.getZ();
                    double dot = toDoorX * toTgtX + toDoorZ * toTgtZ;
                    if (dot <= 0.05) {
                        return; // already passed the door toward target!
                    }
                    double dtX = targetPos.x - safeCenter.x;
                    double dtZ = targetPos.z - safeCenter.z;
                    double dtLen = Math.sqrt(dtX * dtX + dtZ * dtZ);
                    if (dtLen > 0.05) {
                        aimX = dtX / dtLen;
                        aimZ = dtZ / dtLen;
                    }
                } else {
                    double hLen = Math.sqrt(hDistSq);
                    if (hLen > 0.05) {
                        aimX = dx / hLen;
                        aimZ = dz / hLen;
                    }
                }
                double pastX = safeCenter.x + aimX * 0.85;
                double pastZ = safeCenter.z + aimZ * 0.85;
                mob.getMoveControl().setWantedPosition(pastX, aheadDoor.getY(), pastZ, 1.25);
                if (dyDoor >= 0.35 && mob.onGround() && hDistSq <= 2.25) {
                    mob.getJumpControl().jump();
                }
            }
        }
    }

    /** Computes a passable center inside an open doorway by inspecting its actual collision box. */
    private static Vec3 openDoorSafeCenter(ServerLevel level, BlockPos bp) {
        double cx = bp.getX() + 0.5;
        double cz = bp.getZ() + 0.5;
        BlockState bs = level.getBlockState(bp);
        if (bs.getBlock() instanceof DoorBlock && bs.getValue(DoorBlock.OPEN)) {
            var shape = bs.getCollisionShape(level, bp);
            if (!shape.isEmpty()) {
                var box = shape.bounds();
                double wx = box.maxX - box.minX;
                double wz = box.maxZ - box.minZ;
                if (wz < wx) {
                    cz = bp.getZ() + ((box.minZ + box.maxZ) * 0.5 < 0.5 ? 0.60 : 0.40);
                } else {
                    cx = bp.getX() + ((box.minX + box.maxX) * 0.5 < 0.5 ? 0.60 : 0.40);
                }
            }
        }
        return new Vec3(cx, bp.getY(), cz);
    }

    /** Overload kept for compatibility when no explicit targetPos is passed. */
    public static void tryOpenNearbyDoor(PathfinderMob mob, ServerLevel level) {
        LivingEntity t = mob.getTarget();
        tryOpenNearbyDoor(mob, level, t != null ? t.position() : null);
    }

    private static boolean isDoorNowOpen(ServerLevel level, BlockPos bp) {
        BlockState bs = level.getBlockState(bp);
        return bs.getBlock() instanceof DoorBlock && bs.getValue(DoorBlock.OPEN);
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
            tryOpenNearbyDoor(mob, sl, target.position());
        }
        // Only stop pathing at close range when we actually have direct LoS (never stop across a wall!)
        if (dist <= 1.25 && targetDy <= 2.2 && mob.hasLineOfSight(target)) return;
        Path curPath = mob.getNavigation().getPath();
        boolean hasActiveReachablePath = (curPath != null && curPath.canReach() && !mob.getNavigation().isDone());
        boolean needRepath = (st.lastNavTargetPos == null)
                || (target.position().distanceToSqr(st.lastNavTargetPos) >= 2.25)
                || mob.getNavigation().isDone()
                || (!hasActiveReachablePath && nowTick % 12 == 0);
        if (needRepath) {
            st.lastNavTargetPos = target.position();
            boolean moved;
            boolean hazardBetween = (mob.level() instanceof ServerLevel slHaz) && isHazardBetween(slHaz, mob.position(), target.position());
            if (enemyCount == 1 && !st.isPlayerSim && dist <= 6.0 && targetDy <= 1.5
                    && hasPhysicalLineOfSight(mob, target) && !hazardBetween) {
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
        // Prevent diagonal corner-cutting & drift across lava/fire edges (e.g. 1-block lava bridge!)
        if (hasActiveReachablePath && mob.level() instanceof ServerLevel slOrth && isNearHazard(slOrth, mob.blockPosition())) {
            Vec3 cur = mob.getDeltaMovement();
            double vx = cur.x;
            double vz = cur.z;
            boolean xPosHaz = isHazardAt(slOrth, mob.getX() + 0.55, mob.getY(), mob.getZ());
            boolean xNegHaz = isHazardAt(slOrth, mob.getX() - 0.55, mob.getY(), mob.getZ());
            boolean zPosHaz = isHazardAt(slOrth, mob.getX(), mob.getY(), mob.getZ() + 0.55);
            boolean zNegHaz = isHazardAt(slOrth, mob.getX(), mob.getY(), mob.getZ() - 0.55);
            if (xPosHaz && vx > 0.0) vx = -0.02;
            if (xNegHaz && vx < 0.0) vx = 0.02;
            if (zPosHaz && vz > 0.0) vz = -0.02;
            if (zNegHaz && vz < 0.0) vz = 0.02;
            Vec3 nextPos = curPath.getNextEntityPos(mob);
            double dx = nextPos.x - mob.getX();
            double dz = nextPos.z - mob.getZ();
            // Steer strictly along the safe axis until aligned with the bridge/safe tile!
            if (xPosHaz && dx > 0.1 && Math.abs(dz) > 0.15) {
                vz = Math.signum(dz) * 0.16;
                vx = Math.min(vx, -0.04);
                mob.getMoveControl().setWantedPosition(mob.getX() - 0.35, nextPos.y, nextPos.z, 1.1);
            } else if (xNegHaz && dx < -0.1 && Math.abs(dz) > 0.15) {
                vz = Math.signum(dz) * 0.16;
                vx = Math.max(vx, 0.04);
                mob.getMoveControl().setWantedPosition(mob.getX() + 0.35, nextPos.y, nextPos.z, 1.1);
            } else if (zPosHaz && dz > 0.1 && Math.abs(dx) > 0.15) {
                vx = Math.signum(dx) * 0.16;
                vz = Math.min(vz, -0.04);
                mob.getMoveControl().setWantedPosition(nextPos.x, nextPos.y, mob.getZ() - 0.35, 1.1);
            } else if (zNegHaz && dz < -0.1 && Math.abs(dx) > 0.15) {
                vx = Math.signum(dx) * 0.16;
                vz = Math.max(vz, 0.04);
                mob.getMoveControl().setWantedPosition(nextPos.x, nextPos.y, mob.getZ() + 0.35, 1.1);
            }
            if (vx != cur.x || vz != cur.z) {
                mob.setDeltaMovement(vx, cur.y, vz);
            }
        }
        // If a valid detour path is active and NPC stalls at a waypoint (e.g. near lava edge or wall corner), drive along next node
        if (hasActiveReachablePath && (st.stuckTicks >= 10 || mob.horizontalCollision)) {
            Vec3 nextPos = curPath.getNextEntityPos(mob);
            mob.getMoveControl().setWantedPosition(nextPos.x, nextPos.y, nextPos.z, 1.25);
            if (mob.onGround() && mob.getDeltaMovement().horizontalDistanceSqr() < 0.015) {
                Vec3 step = new Vec3(nextPos.x - mob.getX(), 0.0, nextPos.z - mob.getZ());
                // If clipping a wall corner while rounding an obstacle, bias along the dominant tangential axis first
                if (mob.horizontalCollision && Math.abs(step.x) > 0.05 && Math.abs(step.z) > 0.05) {
                    if (Math.abs(step.x) >= Math.abs(step.z)) {
                        step = new Vec3(0.0, 0.0, Math.signum(step.z));
                    } else {
                        step = new Vec3(Math.signum(step.x), 0.0, 0.0);
                    }
                }
                double hLen = step.horizontalDistance();
                if (hLen > 0.01) {
                    double vx = (step.x / hLen) * 0.22;
                    double vz = (step.z / hLen) * 0.22;
                    if (!(mob.level() instanceof ServerLevel slStep && isHazardAt(slStep, mob.getX() + vx * 2.5, mob.getY(), mob.getZ() + vz * 2.5))) {
                        mob.setDeltaMovement(vx, mob.getDeltaMovement().y, vz);
                    }
                }
            }
        }
        // Anti-freeze nudge ONLY with direct LoS, same floor, and NO hazard in between (never ram walls or step into lava/campfire!)
        if (dist > 2.6 && dist <= 8.0 && targetDy <= 1.0 && hasPhysicalLineOfSight(mob, target)
                && !(mob.level() instanceof ServerLevel slNudge && isHazardBetween(slNudge, mob.position(), target.position()))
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
        boolean hasLos = hasPhysicalLineOfSight(mob, target);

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
        boolean pathCanReach = (navPath != null && navPath.canReach());
        boolean doorNear = (mob.level() instanceof ServerLevel slDoor)
                && (pathHasClosedWoodenDoor(slDoor, navPath)
                    || hasClosedWoodenDoorAhead(mob, slDoor, target.position())
                    || (navPath != null && pathPassesThroughOpenDoor(slDoor, navPath)));
        boolean reachable = pathCanReach || (pathReachesTarget(navPath, target) && (hasLos || dist > 3.2 || doorNear));
        if (!reachable && mob.getNavigation().isDone() && !hasLos && dy <= 2.5) {
            Path detour = mob.getNavigation().createPath(target, 1);
            if (detour != null && detour.canReach()) {
                mob.getNavigation().moveTo(detour, 1.25);
                st.noReachTicks = 0;
                return false;
            }
        }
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
        boolean failedStuck = st.stuckTicks >= STUCK_DROP_TARGET_TICKS && !pathCanReach;
        if (failedNoReach || failedStuck) {
            String reason = (dy > 2.8) ? "high_ledge" : (failedNoReach ? "no_path" : "stuck_wall");
            return blacklist(mob, target, st, nowTick, dist, dy, reason);
        }
        return false;
    }

    /**
     * Periodically (every 12t) re-evaluates a blacklisted target when conditions may have changed
     * (e.g. iron door powered open or flying Vex landed). Returns true if cleared and reachable now.
     */
    public static boolean tryEarlyReacquire(PathfinderMob mob, Mob target, SquadMemberState st,
                                            long nowTick, boolean isRanged) {
        Long nextCheck = st.unreachableNextRecheck.get(target.getUUID());
        if (nextCheck != null && nowTick < nextCheck) {
            return false;
        }
        st.unreachableNextRecheck.put(target.getUUID(), nowTick + 12L);
        if (!isRanged && isFlyingUnreachable(mob, target, false)) {
            return false;
        }
        double dist = SquadCoordinator.edgeDistance(mob, target);
        double dy = Math.abs(target.getY() - mob.getY());
        if (hasPhysicalLineOfSight(mob, target) && dist <= 3.2 && dy <= 2.2) {
            st.clearUnreachable(target.getUUID());
            return true;
        }
        Path probe = mob.getNavigation().createPath(target, 1);
        if (probe != null && (probe.canReach()
                || (mob.level() instanceof ServerLevel sl && pathPassesThroughOpenDoor(sl, probe)))) {
            st.clearUnreachable(target.getUUID());
            return true;
        }
        return false;
    }

    /** Physical collider LoS check (blocks through solid glass/barriers that visual LoS ignores). */
    public static boolean hasPhysicalLineOfSight(LivingEntity from, LivingEntity to) {
        if (from == null || to == null || from.level() != to.level()) return false;
        Vec3 start = new Vec3(from.getX(), from.getEyeY(), from.getZ());
        Vec3 end = new Vec3(to.getX(), to.getEyeY(), to.getZ());
        if (end.distanceToSqr(start) > 128.0 * 128.0) return false;
        var hit = from.level().clip(new net.minecraft.world.level.ClipContext(
                start, end,
                net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE,
                from));
        return hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS;
    }

    public static boolean pathPassesThroughOpenDoor(ServerLevel level, Path path) {
        if (path == null || pathHasClosedIronDoor(level, path)) {
            return false;
        }
        int[][] dirs = {{0,0},{1,0},{-1,0},{0,1},{0,-1}};
        int start = Math.max(0, path.getNodeCount() - 2);
        for (int i = start; i < path.getNodeCount(); i++) {
            BlockPos bp = path.getNode(i).asBlockPos();
            for (int[] d : dirs) {
                BlockPos c = bp.offset(d[0], 0, d[1]);
                if (isDoorNowOpen(level, c) || isDoorNowOpen(level, c.above())) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean pathHasClosedIronDoor(ServerLevel level, Path path) {
        if (path == null || path.canReach()) return false;
        var end = path.getEndNode();
        if (end == null) return false;
        BlockPos ep = end.asBlockPos();
        int[][] dirs = {{0,0},{1,0},{-1,0},{0,1},{0,-1}};
        for (int[] d : dirs) {
            for (int dy = 0; dy <= 1; dy++) {
                BlockPos c = ep.offset(d[0], dy, d[1]);
                BlockState bs = level.getBlockState(c);
                if (bs.getBlock() instanceof DoorBlock db && !db.type().canOpenByHand() && !bs.getValue(DoorBlock.OPEN)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** True if the block at (x, y, z) or right beneath it is lava, fire, magma, or a lit campfire. */
    public static boolean isHazardAt(ServerLevel level, double x, double y, double z) {
        BlockPos bp = BlockPos.containing(x, y, z);
        return isHazardBlock(level, bp) || isHazardBlock(level, bp.below());
    }

    public static boolean isHazardBlock(ServerLevel level, BlockPos bp) {
        if (level.getFluidState(bp).is(net.minecraft.tags.FluidTags.LAVA)) return true;
        BlockState bs = level.getBlockState(bp);
        if (bs.is(net.minecraft.world.level.block.Blocks.FIRE)
                || bs.is(net.minecraft.world.level.block.Blocks.SOUL_FIRE)
                || bs.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)) {
            return true;
        }
        if ((bs.is(net.minecraft.world.level.block.Blocks.CAMPFIRE)
                || bs.is(net.minecraft.world.level.block.Blocks.SOUL_CAMPFIRE))
                && bs.getValue(net.minecraft.world.level.block.CampfireBlock.LIT)) {
            return true;
        }
        return false;
    }

    private static boolean isNearHazard(ServerLevel level, BlockPos base) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (isHazardBlock(level, base.offset(dx, 0, dz))
                        || isHazardBlock(level, base.offset(dx, -1, dz))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isHazardBetween(ServerLevel level, Vec3 from, Vec3 to) {
        double dist = from.distanceTo(to);
        int steps = Math.max(2, Math.min(16, (int) Math.ceil(dist * 2.0)));
        for (int i = 1; i < steps; i++) {
            double t = (double) i / (double) steps;
            double x = from.x + (to.x - from.x) * t;
            double y = from.y + (to.y - from.y) * t;
            double z = from.z + (to.z - from.z) * t;
            if (isHazardAt(level, x, y, z)) return true;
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

    /** Gentle horizontal separation steering so squad allies don't jam narrow doors — disabled near hazards like lava bridges! */
    public static void applyAllySeparation(PathfinderMob mob, ServerLevel level) {
        if (!mob.onGround()) return;
        if (isNearHazard(level, mob.blockPosition())) return;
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
            if (Double.isFinite(nx) && Double.isFinite(nz)
                    && !isHazardAt(level, mob.getX() + (pushX / len) * 0.6, mob.getY(), mob.getZ() + (pushZ / len) * 0.6)) {
                mob.setDeltaMovement(nx, cur.y, nz);
            }
        }
    }
}
