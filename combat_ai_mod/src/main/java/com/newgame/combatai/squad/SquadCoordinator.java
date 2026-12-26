package com.newgame.combatai.squad;

import com.newgame.combatai.roster.SoldierRecord;
import com.newgame.combatai.roster.SquadRosterManager;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lightweight shared coordinator for Player + Companion NPC squad.
 * Handles target claims, focus target, single-writer splash potion reservation, and friendly-fire tags.
 */
public class SquadCoordinator {
    public static final String TAG_PLAYER_SIM = "squad_player";
    public static final String TAG_ALLY = "squad_ally";
    public static final String NBT_OWNER = "CombatAiOwner";
    public static final String NBT_SLOT = "CombatAiSlot";

    public enum AlgoMode {
        NAIVE_CLOSEST,
        COORD_BALANCED,
        COORD_TACTICAL
    }

    private static volatile AlgoMode activeMode = AlgoMode.COORD_TACTICAL;
    private static final Map<UUID, SquadMemberState> STATES = new ConcurrentHashMap<>();
    private static final Map<UUID, UUID> TARGET_CLAIMS = new ConcurrentHashMap<>(); // enemyId -> npcId
    private static volatile UUID userTargetId = null;
    private static volatile long userTargetUntilTick = 0L;
    private static volatile UUID splashReservedFor = null;
    private static volatile UUID splashReservedBy = null;
    private static volatile long splashReserveUntilTick = 0L;
    private static volatile int doubleThrowEvents = 0;
    private static volatile int friendlyFireBlocked = 0;
    private static volatile int splashToPlayer = 0;
    private static volatile int splashToAlly = 0;
    private static volatile long lastSplashThrowTick = -1000L;

    public static void reset(String modeName) {
        activeMode = AlgoMode.valueOf(modeName);
        STATES.clear();
        TARGET_CLAIMS.clear();
        userTargetId = null;
        userTargetUntilTick = 0L;
        splashReservedFor = null;
        splashReservedBy = null;
        splashReserveUntilTick = 0L;
        doubleThrowEvents = 0;
        friendlyFireBlocked = 0;
        splashToPlayer = 0;
        splashToAlly = 0;
        lastSplashThrowTick = -1000L;
    }

    public static AlgoMode getMode() {
        return activeMode;
    }

    public static boolean isAlly(Entity e) {
        if (e == null) return false;
        return e.getTags().contains(TAG_ALLY) || e.getTags().contains(TAG_PLAYER_SIM);
    }

    public static boolean isPlayerSim(Entity e) {
        return e != null && e.getTags().contains(TAG_PLAYER_SIM);
    }

    public static boolean isPlayerLeader(Entity e) {
        return e instanceof Player || isPlayerSim(e);
    }

    /** Persists the owning player UUID and role slot (0 = Bodyguard, 1+ = Flanker) on the NPC NBT. */
    public static void setOwner(LivingEntity npc, UUID ownerId, int slotIndex) {
        CompoundTag data = npc.getPersistentData();
        if (ownerId != null) data.putUUID(NBT_OWNER, ownerId);
        data.putInt(NBT_SLOT, Math.max(0, slotIndex));
        registerMember(npc, false, Math.max(0, slotIndex));
    }

    public static UUID getOwnerUUID(Entity e) {
        if (e == null) return null;
        CompoundTag data = e.getPersistentData();
        return data.hasUUID(NBT_OWNER) ? data.getUUID(NBT_OWNER) : null;
    }

    public static int getSlotIndex(Entity e) {
        if (e == null) return 0;
        CompoundTag data = e.getPersistentData();
        return data.contains(NBT_SLOT) ? data.getInt(NBT_SLOT) : 0;
    }

    /** True when two entities belong to the same squad (supports real Player owners & sim benchmarks). */
    public static boolean isSameSquad(Entity a, Entity b) {
        if (a == null || b == null) return false;
        if (a.getUUID().equals(b.getUUID())) return true;
        if (isAlly(a) && isAlly(b)) {
            UUID oa = getOwnerUUID(a);
            UUID ob = getOwnerUUID(b);
            return oa == null || ob == null || oa.equals(ob);
        }
        if (a instanceof Player && b.getTags().contains(TAG_ALLY)) {
            UUID ob = getOwnerUUID(b);
            return ob != null && ob.equals(a.getUUID());
        }
        if (b instanceof Player && a.getTags().contains(TAG_ALLY)) {
            UUID oa = getOwnerUUID(a);
            return oa != null && oa.equals(b.getUUID());
        }
        return false;
    }

    public static void registerMember(LivingEntity entity, boolean isPlayerSim, int slotIndex) {
        STATES.put(entity.getUUID(), new SquadMemberState(isPlayerSim, slotIndex));
    }

    public static SquadMemberState getState(LivingEntity entity) {
        return STATES.computeIfAbsent(entity.getUUID(),
                id -> new SquadMemberState(isPlayerSim(entity), getSlotIndex(entity)));
    }

    /** Records the enemy the User is currently fighting so NPCs avoid stealing it. */
    public static void setFocusTarget(UUID enemyId, long nowTick) {
        userTargetId = enemyId;
        userTargetUntilTick = nowTick + 60L;
    }

    public static boolean isUserTarget(UUID enemyId, long nowTick) {
        return userTargetId != null && nowTick <= userTargetUntilTick && userTargetId.equals(enemyId);
    }

    public static void claimTarget(UUID npcId, UUID prevTargetId, UUID newTargetId) {
        if (prevTargetId != null) {
            TARGET_CLAIMS.remove(prevTargetId, npcId);
        }
        if (newTargetId != null) {
            TARGET_CLAIMS.put(newTargetId, npcId);
        }
    }

    public static boolean isClaimedByOther(UUID npcId, UUID enemyId) {
        UUID owner = TARGET_CLAIMS.get(enemyId);
        return owner != null && !owner.equals(npcId);
    }

    public static boolean tryAcquireSplashThrow(UUID npcId, UUID targetAllyId, boolean isPlayerTarget, long nowTick) {
        if (activeMode == AlgoMode.NAIVE_CLOSEST) {
            if (nowTick - lastSplashThrowTick <= 25L && targetAllyId.equals(splashReservedFor)) {
                doubleThrowEvents++;
            }
            splashReservedFor = targetAllyId;
            lastSplashThrowTick = nowTick;
            if (isPlayerTarget) splashToPlayer++; else splashToAlly++;
            return true;
        }
        if (splashReservedBy != null && nowTick < splashReserveUntilTick
                && targetAllyId.equals(splashReservedFor) && !splashReservedBy.equals(npcId)) {
            return false;
        }
        splashReservedBy = npcId;
        splashReservedFor = targetAllyId;
        splashReserveUntilTick = nowTick + 45L;
        lastSplashThrowTick = nowTick;
        if (isPlayerTarget) splashToPlayer++; else splashToAlly++;
        return true;
    }

    public record RoleInfo(boolean isFrontline, double maxLeash, double scanRadius, double idleTpDist, int rank) {}

    private static final Map<UUID, Long> ROLE_CACHE_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Map<UUID, Integer>> OWNER_RANKS = new ConcurrentHashMap<>();

    public static void invalidateOwnerRoles(UUID ownerId) {
        if (ownerId != null) {
            ROLE_CACHE_TICK.remove(ownerId);
        }
    }

    /** Uses explicit SoldierRecord role for roster soldiers; falls back to distance rank for benchmark entities. */
    public static RoleInfo resolveRole(Mob mob, ServerPlayer owner) {
        SquadPlayerConfig cfg = SquadPlayerConfig.load(owner);
        SoldierRecord rec = SquadRosterManager.findByEntity(owner, mob);
        if (rec != null) {
            boolean isFrontline = (rec.role == SoldierRecord.SoldierRole.FRONTLINE);
            double maxLeash = isFrontline ? cfg.frontlineRange : cfg.bodyguardRange;
            double scanRadius = isFrontline ? Math.min(cfg.frontlineRange + 6.0, 106.0) : 18.0;
            double idleTpDist = isFrontline ? Math.max(48.0, cfg.frontlineRange + 12.0) : Math.max(24.0, cfg.bodyguardRange + 14.0);
            return new RoleInfo(isFrontline, maxLeash, scanRadius, idleTpDist, isFrontline ? 1 : 0);
        }
        UUID ownerId = owner.getUUID();
        long nowTick = owner.serverLevel().getGameTime();
        Long lastTick = ROLE_CACHE_TICK.get(ownerId);
        Map<UUID, Integer> ranks = OWNER_RANKS.get(ownerId);
        if (ranks == null || lastTick == null || nowTick - lastTick >= 10L) {
            ServerLevel sl = owner.serverLevel();
            List<Mob> owned = new ArrayList<>(sl.getEntitiesOfClass(Mob.class,
                    owner.getBoundingBox().inflate(128.0),
                    m -> m.isAlive() && m.getTags().contains(TAG_ALLY) && ownerId.equals(getOwnerUUID(m))));
            owned.sort(Comparator.comparingDouble(m -> m.distanceToSqr(owner)));
            Map<UUID, Integer> newRanks = new HashMap<>();
            for (int i = 0; i < owned.size(); i++) {
                newRanks.put(owned.get(i).getUUID(), i);
            }
            OWNER_RANKS.put(ownerId, newRanks);
            ROLE_CACHE_TICK.put(ownerId, nowTick);
            ranks = newRanks;
        }
        int rank = ranks.getOrDefault(mob.getUUID(), 0);
        boolean isFrontline = rank >= cfg.bodyguardCount;
        double maxLeash = isFrontline ? cfg.frontlineRange : cfg.bodyguardRange;
        double scanRadius = isFrontline ? Math.min(cfg.frontlineRange + 6.0, 106.0) : 18.0;
        double idleTpDist = isFrontline ? Math.max(48.0, cfg.frontlineRange + 12.0) : Math.max(24.0, cfg.bodyguardRange + 14.0);
        return new RoleInfo(isFrontline, maxLeash, scanRadius, idleTpDist, rank);
    }

    public static void recordFriendlyFireBlocked() {
        friendlyFireBlocked++;
    }

    public static String getMemberJson(LivingEntity entity) {
        SquadMemberState st = STATES.get(entity.getUUID());
        return st == null ? "{}" : st.toJson();
    }

    public static String getSquadMetaJson() {
        return String.format(Locale.ROOT,
                "{\"mode\":\"%s\",\"double_throws\":%d,\"ff_blocked\":%d,\"splash_player\":%d,\"splash_ally\":%d}",
                activeMode.name(), doubleThrowEvents, friendlyFireBlocked, splashToPlayer, splashToAlly);
    }
}
