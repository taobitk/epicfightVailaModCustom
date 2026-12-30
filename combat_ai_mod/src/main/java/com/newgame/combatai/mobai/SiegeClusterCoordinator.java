package com.newgame.combatai.mobai;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Tier-1 Blackboard + deterministic Utility AI coordinator for Siege v2.
 * Prevents duplicate block-building, caps concurrent climbers/pearlers/disruptors/sappers,
 * and computes curved Flank Pearl & dynamic TNT arcs cleanly.
 */
public final class SiegeClusterCoordinator {
    private SiegeClusterCoordinator() {}

    public enum ActionType {
        NONE,
        MELEE_CLOSE,
        FLANK_PEARL,
        BUILD_PILLAR,
        WALL_CLIMB,
        FISHING_PULL,
        SAFE_TNT,
        SAP_BASE,
        RING_CATCHER
    }

    public static final class SiegeCluster {
        public final UUID targetId;
        public BlockPos pillarBase = null;
        public UUID primaryBuilderId = null;
        public UUID backupBuilderId = null;
        public long builderLeaseUntil = 0L;
        public long backupLeaseUntil = 0L;
        public final Map<UUID, Long> activeClimbers = new HashMap<>();
        public final Map<UUID, Long> activePearlers = new HashMap<>();
        public long clusterPearlCdUntil = 0L;
        public final Map<UUID, Long> activeDisruptors = new HashMap<>();
        public long clusterDisruptorCdUntil = 0L;
        public final Map<UUID, Long> activeSappers = new HashMap<>();
        public final List<BlockPos> placedBlocks = new ArrayList<>();
        public long lastActiveTick = 0L;

        public SiegeCluster(UUID targetId, long now) {
            this.targetId = targetId;
            this.lastActiveTick = now;
        }

        public void pruneMembers(ServerLevel level, long now) {
            activeClimbers.entrySet().removeIf(e -> e.getValue() <= now || !isAliveInCluster(level, e.getKey()));
            activePearlers.entrySet().removeIf(e -> e.getValue() <= now || !isAliveInCluster(level, e.getKey()));
            activeDisruptors.entrySet().removeIf(e -> e.getValue() <= now || !isAliveInCluster(level, e.getKey()));
            activeSappers.entrySet().removeIf(e -> e.getValue() <= now || !isAliveInCluster(level, e.getKey()));
            if (primaryBuilderId != null && (builderLeaseUntil <= now || !isAliveInCluster(level, primaryBuilderId))) {
                primaryBuilderId = null;
                builderLeaseUntil = 0L;
            }
            if (backupBuilderId != null && (backupLeaseUntil <= now || !isAliveInCluster(level, backupBuilderId))) {
                backupBuilderId = null;
                backupLeaseUntil = 0L;
            }
            // Promote backup immediately if primary dropped out
            if (primaryBuilderId == null && backupBuilderId != null) {
                primaryBuilderId = backupBuilderId;
                builderLeaseUntil = backupLeaseUntil;
                backupBuilderId = null;
                backupLeaseUntil = 0L;
            }
        }

        public boolean hasActiveFrontClimber() {
            return primaryBuilderId != null || !activeClimbers.isEmpty();
        }
    }

    public record PearlShot(Vec3 landing, Vec3 velocity) {}

    private static final Map<ResourceKey<Level>, Map<UUID, SiegeCluster>> CLUSTERS = new HashMap<>();
    private static final Map<ResourceKey<Level>, Long> LAST_PRUNE_TICK = new HashMap<>();
    private static final Map<ResourceKey<Level>, Map<BlockPos, Long>> TEMP_PILLAR_BLOCKS = new HashMap<>();
    private static final Map<ResourceKey<Level>, Long> LAST_DECAY_TICK = new HashMap<>();
    private static final ThreadLocal<Boolean> SUPPRESS_UNTRACK = ThreadLocal.withInitial(() -> Boolean.FALSE);

    public static void clearAll() {
        CLUSTERS.clear();
        LAST_PRUNE_TICK.clear();
        TEMP_PILLAR_BLOCKS.clear();
        LAST_DECAY_TICK.clear();
    }

    /** Records a temporary cobblestone block placed by PillarBuildGoal so it decays when idle. */
    public static void registerTempBlock(ServerLevel level, BlockPos pos) {
        long expireAt = level.getGameTime() + MobAiConfig.PILLAR_DECAY_TICKS;
        TEMP_PILLAR_BLOCKS
                .computeIfAbsent(level.dimension(), k -> new HashMap<>())
                .put(pos.immutable(), expireAt);
    }

    public static boolean hasTempBlocks(ServerLevel level) {
        Map<BlockPos, Long> blocks = TEMP_PILLAR_BLOCKS.get(level.dimension());
        return blocks != null && !blocks.isEmpty();
    }

    public static boolean isSuppressingUntrack() {
        return Boolean.TRUE.equals(SUPPRESS_UNTRACK.get());
    }

    public static void untrackTempBlock(ServerLevel level, BlockPos pos) {
        ResourceKey<Level> dim = level.dimension();
        Map<BlockPos, Long> blocks = TEMP_PILLAR_BLOCKS.get(dim);
        if (blocks == null) return;
        if (blocks.remove(pos) != null) {
            removeDecayedFromClusters(dim, pos);
            if (blocks.isEmpty()) TEMP_PILLAR_BLOCKS.remove(dim);
        }
    }

    public static long getTempBlockExpire(ServerLevel level, BlockPos pos) {
        Map<BlockPos, Long> blocks = TEMP_PILLAR_BLOCKS.get(level.dimension());
        if (blocks == null) return -1L;
        Long v = blocks.get(pos);
        return v != null ? v : -1L;
    }

    public static int getTempBlockCount(ServerLevel level) {
        Map<BlockPos, Long> blocks = TEMP_PILLAR_BLOCKS.get(level.dimension());
        return blocks != null ? blocks.size() : 0;
    }

    /** Decays expired temporary cobblestone blocks if nobody is standing on top of them. */
    public static void tickTempBlockDecay(ServerLevel level, long now) {
        ResourceKey<Level> dim = level.dimension();
        Long prev = LAST_DECAY_TICK.get(dim);
        if (prev == null) {
            LAST_DECAY_TICK.put(dim, now);
            return;
        }
        if (now - prev < 20L) return;
        LAST_DECAY_TICK.put(dim, now);
        Map<BlockPos, Long> blocks = TEMP_PILLAR_BLOCKS.get(dim);
        if (blocks == null || blocks.isEmpty()) return;

        List<BlockPos> toDecay = new ArrayList<>();
        Iterator<Map.Entry<BlockPos, Long>> it = blocks.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, Long> entry = it.next();
            if (now < entry.getValue()) continue;
            BlockPos pos = entry.getKey();
            if (!level.isLoaded(pos)) {
                entry.setValue(now + MobAiConfig.PILLAR_DECAY_EXTEND_TICKS);
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (!state.is(Blocks.COBBLESTONE)) {
                removeDecayedFromClusters(dim, pos);
                it.remove();
                continue;
            }
            AABB onTop = new AABB(pos.getX(), pos.getY() + 1.0, pos.getZ(),
                    pos.getX() + 1.0, pos.getY() + 2.2, pos.getZ() + 1.0);
            List<LivingEntity> standing = level.getEntitiesOfClass(LivingEntity.class, onTop, Entity::isAlive);
            if (!standing.isEmpty()) {
                entry.setValue(now + MobAiConfig.PILLAR_DECAY_EXTEND_TICKS);
                continue;
            }
            toDecay.add(pos);
            it.remove();
        }
        if (!toDecay.isEmpty()) {
            SUPPRESS_UNTRACK.set(Boolean.TRUE);
            try {
                for (BlockPos pos : toDecay) {
                    BlockState state = level.getBlockState(pos);
                    if (state.is(Blocks.COBBLESTONE)) {
                        level.levelEvent(2001, pos, Block.getId(state));
                        level.removeBlock(pos, false);
                    }
                    removeDecayedFromClusters(dim, pos);
                }
            } finally {
                SUPPRESS_UNTRACK.set(Boolean.FALSE);
            }
        }
        if (blocks.isEmpty()) TEMP_PILLAR_BLOCKS.remove(dim);
    }

    private static void removeDecayedFromClusters(ResourceKey<Level> dim, BlockPos pos) {
        Map<UUID, SiegeCluster> byTarget = CLUSTERS.get(dim);
        if (byTarget == null) return;
        for (SiegeCluster c : byTarget.values()) {
            c.placedBlocks.remove(pos);
        }
    }

    public static void tickPrune(ServerLevel level, long now) {
        ResourceKey<Level> dim = level.dimension();
        Long prev = LAST_PRUNE_TICK.get(dim);
        if (prev == null) {
            LAST_PRUNE_TICK.put(dim, now);
            return;
        }
        if (now - prev < 100L) return;
        LAST_PRUNE_TICK.put(dim, now);
        Map<UUID, SiegeCluster> byTarget = CLUSTERS.get(dim);
        if (byTarget == null) return;
        Iterator<Map.Entry<UUID, SiegeCluster>> it = byTarget.entrySet().iterator();
        while (it.hasNext()) {
            SiegeCluster c = it.next().getValue();
            c.pruneMembers(level, now);
            Entity t = level.getEntity(c.targetId);
            boolean dead = (t != null && !t.isAlive());
            boolean expired = (now - c.lastActiveTick > MobAiConfig.CLUSTER_PRUNE_TICKS);
            boolean missingLong = (t == null && now - c.lastActiveTick > 100L);
            if (dead || expired || missingLong) {
                it.remove();
            }
        }
        if (byTarget.isEmpty()) CLUSTERS.remove(dim);
    }

    public static SiegeCluster getCluster(ServerLevel level, UUID targetId) {
        Map<UUID, SiegeCluster> byTarget = CLUSTERS.get(level.dimension());
        return byTarget != null ? byTarget.get(targetId) : null;
    }

    public static SiegeCluster getOrCreate(ServerLevel level, LivingEntity target) {
        long now = level.getGameTime();
        Map<UUID, SiegeCluster> byTarget = CLUSTERS.computeIfAbsent(level.dimension(), k -> new HashMap<>());
        SiegeCluster c = byTarget.computeIfAbsent(target.getUUID(), id -> new SiegeCluster(id, now));
        c.lastActiveTick = now;
        c.pruneMembers(level, now);
        return c;
    }

    private static boolean isAliveInCluster(ServerLevel level, UUID id) {
        Entity e = level.getEntity(id);
        return e instanceof Mob m && m.isAlive();
    }

    private static double builderScore(Mob m, LivingEntity target, BlockPos base) {
        double bx = base != null ? base.getX() + 0.5 : target.getX();
        double bz = base != null ? base.getZ() + 0.5 : target.getZ();
        double hDist = Math.hypot(m.getX() - bx, m.getZ() - bz);
        boolean headBlocked = !m.level().getBlockState(m.blockPosition().above(2)).isAir();
        double hpRatio = m.getMaxHealth() > 0 ? m.getHealth() / m.getMaxHealth() : 0.0;
        return -(hDist * 2.0) - (headBlocked ? 50.0 : 0.0) + (hpRatio * 3.0);
    }

    /** Deterministic single-builder election (plus optional backup when cluster >= 8 mobs). */
    public static boolean tryAcquireBuilder(ServerLevel level, Mob mob, LivingEntity target) {
        if (!MobAiBlacklist.isUndeadSieger(mob) || MobAiBlacklist.isBoss(mob)) return false;
        long now = level.getGameTime();
        if (mob.getPersistentData().getLong("hs_builder_cd_until") > now) return false;
        if (mob.horizontalCollision) return false; // Wall already available — prefer WallClimb!
        if (!level.getBlockState(mob.blockPosition().above(2)).isAir()) return false;

        SiegeCluster c = getOrCreate(level, target);
        if (c.placedBlocks.size() >= MobAiConfig.CLUSTER_MAX_BLOCKS) return false;

        // Validate existing primary & backup (must be alive, still targeting the same entity, and within range)
        if (c.primaryBuilderId != null) {
            Entity pEnt = level.getEntity(c.primaryBuilderId);
            if (!(pEnt instanceof Mob pm) || !pm.isAlive()
                    || !target.equals(pm.getTarget())
                    || pm.distanceTo(target) > MobAiConfig.CLUSTER_RADIUS
                    || (c.pillarBase != null && Math.hypot(pm.getX() - (c.pillarBase.getX() + 0.5),
                            pm.getZ() - (c.pillarBase.getZ() + 0.5)) > 6.0)) {
                c.primaryBuilderId = null;
                c.builderLeaseUntil = 0L;
            }
        }
        if (c.backupBuilderId != null) {
            Entity bEnt = level.getEntity(c.backupBuilderId);
            if (!(bEnt instanceof Mob bm) || !bm.isAlive()
                    || !target.equals(bm.getTarget())
                    || bm.distanceTo(target) > MobAiConfig.CLUSTER_RADIUS) {
                c.backupBuilderId = null;
                c.backupLeaseUntil = 0L;
            }
        }
        if (c.primaryBuilderId == null && c.backupBuilderId != null) {
            c.primaryBuilderId = c.backupBuilderId;
            c.builderLeaseUntil = c.backupLeaseUntil;
            c.backupBuilderId = null;
            c.backupLeaseUntil = 0L;
        }

        // Only return true for existing lease holders; DO NOT renew lease until renewBuilder() places a block!
        UUID myId = mob.getUUID();
        if (myId.equals(c.primaryBuilderId)) {
            return c.builderLeaseUntil > now;
        }
        if (myId.equals(c.backupBuilderId)) {
            if (c.backupLeaseUntil <= now) return false;
            return c.pillarBase != null && Math.hypot(mob.getX() - (c.pillarBase.getX() + 0.5),
                    mob.getZ() - (c.pillarBase.getZ() + 0.5)) >= 4.0;
        }

        List<Mob> candidates = level.getEntitiesOfClass(Mob.class,
                target.getBoundingBox().inflate(MobAiConfig.CLUSTER_RADIUS, 16.0, MobAiConfig.CLUSTER_RADIUS),
                m -> m.isAlive() && MobAiBlacklist.isUndeadSieger(m) && !MobAiBlacklist.isBoss(m)
                        && target.equals(m.getTarget()) && m.onGround()
                        && m.getPersistentData().getLong("hs_builder_cd_until") <= now
                        && !m.horizontalCollision
                        && level.getBlockState(m.blockPosition().above(2)).isAir());

        if (c.primaryBuilderId == null) {
            if (candidates.isEmpty()) return false;
            Mob winner = candidates.stream()
                    .max(Comparator.<Mob>comparingDouble(m -> builderScore(m, target, c.pillarBase))
                            .thenComparingInt(m -> -m.getId()))
                    .orElse(null);
            if (winner != null && winner.getUUID().equals(myId)) {
                c.primaryBuilderId = myId;
                c.builderLeaseUntil = now + MobAiConfig.BUILDER_LEASE_TICKS;
                if (c.pillarBase == null) c.pillarBase = mob.blockPosition();
                return true;
            }
            return false;
        }

        // Optional backup builder only when cluster >= 8 and spaced >= 4 blocks away
        if (c.backupBuilderId == null && candidates.size() >= 8) {
            double dBase = c.pillarBase != null
                    ? Math.hypot(mob.getX() - (c.pillarBase.getX() + 0.5), mob.getZ() - (c.pillarBase.getZ() + 0.5))
                    : 5.0;
            if (dBase >= 4.0) {
                c.backupBuilderId = myId;
                c.backupLeaseUntil = now + MobAiConfig.BUILDER_LEASE_TICKS;
                return true;
            }
        }
        return false;
    }

    public static void renewBuilder(ServerLevel level, Mob mob, LivingEntity target, BlockPos placed) {
        long now = level.getGameTime();
        SiegeCluster c = getOrCreate(level, target);
        if (mob.getUUID().equals(c.primaryBuilderId)) {
            c.builderLeaseUntil = now + MobAiConfig.BUILDER_LEASE_TICKS;
            if (c.pillarBase == null) c.pillarBase = placed;
        } else if (mob.getUUID().equals(c.backupBuilderId)) {
            c.backupLeaseUntil = now + MobAiConfig.BUILDER_LEASE_TICKS;
        }
        c.placedBlocks.add(placed);
    }

    public static void releaseBuilder(ServerLevel level, Mob mob, LivingEntity target, boolean applyFailCooldown) {
        if (target == null) return;
        SiegeCluster c = getCluster(level, target.getUUID());
        if (c != null) {
            if (mob.getUUID().equals(c.primaryBuilderId)) {
                c.primaryBuilderId = null;
                c.builderLeaseUntil = 0L;
            } else if (mob.getUUID().equals(c.backupBuilderId)) {
                c.backupBuilderId = null;
                c.backupLeaseUntil = 0L;
            }
        }
        if (applyFailCooldown) {
            mob.getPersistentData().putLong("hs_builder_cd_until",
                    level.getGameTime() + MobAiConfig.BUILDER_FAIL_COOLDOWN_TICKS);
        }
    }

    public static boolean tryAcquireClimber(ServerLevel level, Mob mob, LivingEntity target) {
        long now = level.getGameTime();
        if (mob.getPersistentData().getLong("hs_climber_cd_until") > now) return false;
        SiegeCluster c = getOrCreate(level, target);
        UUID id = mob.getUUID();
        if (c.activeClimbers.containsKey(id)) {
            c.activeClimbers.put(id, now + MobAiConfig.CLIMBER_LEASE_TICKS);
            return true;
        }
        if (c.activeClimbers.size() >= MobAiConfig.CLIMBER_CAP) return false;
        c.activeClimbers.put(id, now + MobAiConfig.CLIMBER_LEASE_TICKS);
        return true;
    }

    public static void releaseClimber(ServerLevel level, Mob mob, LivingEntity target, int cooldownTicks) {
        releaseClimberById(level, mob, target != null ? target.getUUID() : null, cooldownTicks);
    }

    public static void releaseClimberById(ServerLevel level, Mob mob, UUID targetId, int cooldownTicks) {
        if (targetId != null) {
            SiegeCluster c = getCluster(level, targetId);
            if (c != null) c.activeClimbers.remove(mob.getUUID());
        }
        if (cooldownTicks > 0) {
            mob.getPersistentData().putLong("hs_climber_cd_until", level.getGameTime() + cooldownTicks);
        }
    }

    public static boolean tryAcquirePearler(ServerLevel level, Mob mob, LivingEntity target) {
        long now = level.getGameTime();
        SiegeCluster c = getOrCreate(level, target);
        if (now < c.clusterPearlCdUntil) return false;
        UUID id = mob.getUUID();
        if (!c.activePearlers.containsKey(id) && c.activePearlers.size() >= MobAiConfig.PEARL_CAP) return false;
        c.activePearlers.put(id, now + 60L);
        return true;
    }

    public static void markPearlThrown(ServerLevel level, Mob mob, LivingEntity target) {
        long now = level.getGameTime();
        SiegeCluster c = getOrCreate(level, target);
        c.clusterPearlCdUntil = now + MobAiConfig.CLUSTER_PEARL_CD_TICKS;
        c.activePearlers.remove(mob.getUUID());
    }

    public static boolean tryAcquireDisruptor(ServerLevel level, Mob mob, LivingEntity target) {
        long now = level.getGameTime();
        SiegeCluster c = getOrCreate(level, target);
        if (now < c.clusterDisruptorCdUntil) return false;
        UUID id = mob.getUUID();
        if (!c.activeDisruptors.containsKey(id) && c.activeDisruptors.size() >= MobAiConfig.DISRUPTOR_CAP) return false;
        c.activeDisruptors.put(id, now + 40L);
        return true;
    }

    public static void markDisruptorUsed(ServerLevel level, Mob mob, LivingEntity target) {
        long now = level.getGameTime();
        SiegeCluster c = getOrCreate(level, target);
        c.clusterDisruptorCdUntil = now + MobAiConfig.CLUSTER_DISRUPTOR_CD_TICKS;
        c.activeDisruptors.remove(mob.getUUID());
    }

    public static boolean tryAcquireSapper(ServerLevel level, Mob mob, LivingEntity target) {
        long now = level.getGameTime();
        SiegeCluster c = getOrCreate(level, target);
        UUID id = mob.getUUID();
        if (c.activeSappers.containsKey(id)) {
            c.activeSappers.put(id, now + 60L);
            return true;
        }
        if (c.activeSappers.size() >= MobAiConfig.SAPPER_CAP) return false;
        c.activeSappers.put(id, now + 60L);
        return true;
    }

    public static void releaseSapper(ServerLevel level, Mob mob, LivingEntity target) {
        if (target == null) return;
        SiegeCluster c = getCluster(level, target.getUUID());
        if (c != null) c.activeSappers.remove(mob.getUUID());
    }

    /** True when the target stands directly beneath a solid overhang/roof. */
    public static boolean hasOverhangCeiling(ServerLevel level, LivingEntity target) {
        BlockPos p = target.blockPosition();
        return !level.getBlockState(p.above(2)).isAir() || !level.getBlockState(p.above(3)).isAir();
    }

    /**
     * Computes a curved lobbed Ender Pearl trajectory flanking the target's pillar.
     * Uses exact discrete Minecraft ThrownEnderpearl physics (pos += v; v *= 0.99; vy -= 0.03)
     * and simulates every step with block clip checks so thrown pearls actually land on target.
     */
    public static PearlShot solveFlankPearl(ServerLevel level, Mob mob, LivingEntity target) {
        // ThrownEnderpearl(level, owner) spawns at owner.getEyeY() - 0.1
        Vec3 start = new Vec3(mob.getX(), mob.getEyeY() - 0.1, mob.getZ());
        SiegeCluster c = getCluster(level, target.getUUID());

        // Flank direction: opposite the active primaryBuilder for pincer pressure, or angled side offset
        Vec3 frontVec;
        Entity builder = (c != null && c.primaryBuilderId != null) ? level.getEntity(c.primaryBuilderId) : null;
        if (builder != null && builder != mob) {
            frontVec = target.position().subtract(builder.position());
        } else {
            frontVec = mob.position().subtract(target.position());
        }
        double hLen = Math.hypot(frontVec.x, frontVec.z);
        double baseAngle = hLen > 0.05 ? Math.atan2(frontVec.z, frontVec.x) : mob.getRandom().nextDouble() * Math.PI * 2.0;
        double sideSign = (mob.getId() % 2 == 0) ? 1.0 : -1.0;

        double[] offsets = { 0.35 * sideSign, -0.35 * sideSign, 0.0, 1.1 * sideSign, -1.1 * sideSign };
        int[] flightTicks = { 24, 30, 36, 42, 48 };
        double g = 0.03;
        double drag = 0.99;

        for (double angOff : offsets) {
            double ang = baseAngle + angOff;
            double lx = target.getX() + Math.cos(ang) * 1.4;
            double lz = target.getZ() + Math.sin(ang) * 1.4;
            BlockPos landPos = findSafeLanding(level, BlockPos.containing(lx, target.getY(), lz));
            if (landPos == null) continue;
            Vec3 landing = new Vec3(landPos.getX() + 0.5, landPos.getY() + 0.2, landPos.getZ() + 0.5);

            for (int t : flightTicks) {
                // Exact discrete step coefficients for ThrowableProjectile.tick():
                // each tick: pos += v; v *= drag; v.y -= g;
                double cV = 0.0;
                double yGrav = 0.0;
                double vG = 0.0;
                double dPow = 1.0;
                for (int k = 0; k < t; k++) {
                    cV += dPow;
                    yGrav += vG;
                    vG = vG * drag - g;
                    dPow *= drag;
                }
                double vx = (landing.x - start.x) / cV;
                double vz = (landing.z - start.z) / cV;
                double vy = (landing.y - start.y - yGrav) / cV;
                double speed = Math.sqrt(vx * vx + vy * vy + vz * vz);
                if (vy < 0.25 || vy > 1.85 || speed > 2.2) continue;

                // Simulate full arc to verify zero premature collision with pillar walls/overhangs
                if (simulatePearlClear(level, mob, start, new Vec3(vx, vy, vz), landing, t)) {
                    return new PearlShot(landing, new Vec3(vx, vy, vz));
                }
            }
        }
        return null;
    }

    private static boolean simulatePearlClear(ServerLevel level, Mob mob, Vec3 start, Vec3 v0, Vec3 landing, int targetTicks) {
        Vec3 pos = start;
        Vec3 v = v0;
        for (int k = 0; k < targetTicks; k++) {
            Vec3 next = pos.add(v);
            if (!level.isLoaded(BlockPos.containing(next))) return false;
            BlockHitResult hit = level.clip(new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mob));
            if (hit.getType() == HitResult.Type.BLOCK) {
                // Acceptable only if final hit is right on top of the planned landing platform
                Vec3 hp = hit.getLocation();
                return k >= targetTicks - 4 && hp.distanceTo(landing) <= 1.8 && hp.y >= landing.y - 0.6;
            }
            // Avoid pickable entities (e.g., primed TNT or allies) right along the early flight segment
            if (k < targetTicks - 3) {
                net.minecraft.world.phys.AABB segBox = new net.minecraft.world.phys.AABB(pos, next).inflate(0.25);
                List<Entity> blockers = level.getEntities(mob, segBox,
                        e -> e.isAlive() && e.isPickable() && !e.isSpectator());
                if (!blockers.isEmpty()) return false;
            }
            pos = next;
            v = v.scale(0.99).add(0.0, -0.03, 0.0);
        }
        return pos.distanceTo(landing) <= 1.5;
    }

    private static BlockPos findSafeLanding(ServerLevel level, BlockPos approx) {
        for (int dy = 1; dy >= -2; dy--) {
            BlockPos p = approx.above(dy);
            if (!level.isLoaded(p)) continue;
            BlockState foot = level.getBlockState(p);
            BlockState head = level.getBlockState(p.above());
            BlockState below = level.getBlockState(p.below());
            if (!foot.getCollisionShape(level, p).isEmpty()) continue;
            if (!head.getCollisionShape(level, p.above()).isEmpty()) continue;
            if (below.isAir() || below.is(Blocks.LAVA) || below.is(Blocks.FIRE) || below.is(Blocks.SOUL_FIRE)) continue;
            if (below.getCollisionShape(level, p.below()).isEmpty()) continue;
            return p;
        }
        return null;
    }

    /** Returns true when a launched PrimedTnt clears overhangs and reaches near the target height. */
    public static boolean isTntArcClear(ServerLevel level, Mob mob, Vec3 start, Vec3 v0, Vec3 targetPos) {
        Vec3 pos = start;
        Vec3 v = v0;
        for (int k = 0; k < 44; k++) {
            v = v.add(0.0, -0.04, 0.0);
            Vec3 next = pos.add(v);
            if (!level.isLoaded(BlockPos.containing(next))) return false;
            BlockHitResult hit = level.clip(new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mob));
            if (hit.getType() == HitResult.Type.BLOCK) {
                return hit.getLocation().y >= targetPos.y - 0.8;
            }
            pos = next;
            v = v.scale(0.98);
            if (pos.y >= targetPos.y - 0.5 && pos.distanceTo(targetPos) <= 3.5) return true;
        }
        return pos.y >= targetPos.y - 0.8;
    }

    /** Dynamic drag-compensated ballistic velocity for Safe AI TNT reaching 12-15 block towers. */
    public static Vec3 solveTntVelocity(Vec3 start, Vec3 targetPos) {
        double dx = targetPos.x - start.x;
        double dy = (targetPos.y + 2.0) - start.y;
        double dz = targetPos.z - start.z;
        double h = Math.max(0.1, Math.hypot(dx, dz));
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        int t = Mth.clamp((int) Math.round(18.0 + dist * 1.1), 22, 42);
        double g = 0.04;
        double drag = 0.98;

        // Exact discrete Minecraft PrimedTnt step simulation:
        // each tick: vy -= g; pos += v; v *= drag;
        double vyCoeff = 0.0;
        double gravOffset = 0.0;
        double dPow = 1.0;
        double vG = 0.0;
        for (int k = 0; k < t; k++) {
            vG = vG - g;
            vyCoeff += dPow;
            gravOffset += vG;
            vG *= drag;
            dPow *= drag;
        }
        double vy = Mth.clamp((dy - gravOffset) / Math.max(1.0, vyCoeff), 0.35, 1.45);
        double vh = Mth.clamp(h / Math.max(1.0, vyCoeff), 0.15, 0.95);
        return new Vec3(dx / h * vh, vy, dz / h * vh);
    }

    /** Utility AI score helper for FlankPearl vs alternatives (used in ItemUseAiGoal). */
    public static double scoreFlankPearl(ServerLevel level, Mob mob, LivingEntity target, double dist, double dy) {
        if (dy < 2.5 || dist < 4.0 || dist > MobAiConfig.ITEM_PEARL_RANGE) return 0.0;
        SiegeCluster c = getCluster(level, target.getUUID());
        return (c != null && c.hasActiveFrontClimber()) ? 0.95 : 0.78;
    }
}
