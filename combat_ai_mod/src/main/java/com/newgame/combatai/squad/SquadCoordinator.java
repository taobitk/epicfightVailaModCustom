package com.newgame.combatai.squad;

import com.newgame.combatai.roster.SoldierRecord;
import com.newgame.combatai.roster.SquadRosterManager;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ambient.AmbientCreature;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.registries.ForgeRegistries;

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

    /**
     * Exact edge-to-edge Euclidean distance between two entities' AABB hitboxes.
     * Returns 0.0 when hitboxes overlap so large bosses (dragon, giant modded mobs) are never missed.
     */
    public static double edgeDistance(Entity a, Entity b) {
        if (a == null || b == null) return Double.MAX_VALUE;
        AABB ba = a.getBoundingBox();
        AABB bb = b.getBoundingBox();
        double dx = Math.max(0.0, Math.max(ba.minX - bb.maxX, bb.minX - ba.maxX));
        double dy = Math.max(0.0, Math.max(ba.minY - bb.maxY, bb.minY - ba.maxY));
        double dz = Math.max(0.0, Math.max(ba.minZ - bb.maxZ, bb.minZ - ba.maxZ));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** Returns true for peaceful/friendly creatures excluded by HOSTILES_ONLY scope. */
    public static boolean isPeacefulEntity(Mob mob) {
        if (mob == null) return true;
        if (mob instanceof AbstractVillager || mob instanceof IronGolem) return true;
        if (mob instanceof Animal || mob instanceof WaterAnimal || mob instanceof AmbientCreature) return true;
        if (mob instanceof TamableAnimal ta && ta.isTame()) return true;
        ResourceLocation typeId = ForgeRegistries.ENTITY_TYPES.getKey(mob.getType());
        if (typeId != null) {
            String ns = typeId.getNamespace();
            if ("guardvillagers".equals(ns) || "easy_npc".equals(ns)) return true;
        }
        return false;
    }

    public static SoldierRecord.TargetScope getTargetScope(Entity npc) {
        if (npc == null) return SoldierRecord.TargetScope.HOSTILES_ONLY;
        var tags = npc.getTags();
        if (tags.contains(SquadRosterManager.TAG_SCOPE_ALL)) return SoldierRecord.TargetScope.ALL;
        if (tags.contains(SquadRosterManager.TAG_SCOPE_DEFENSIVE)) return SoldierRecord.TargetScope.DEFENSIVE;
        return SoldierRecord.TargetScope.HOSTILES_ONLY;
    }

    /**
     * Central target filter for all 3 TargetScope modes:
     *   ALL:           any alive Mob except owner & same squad.
     *   HOSTILES_ONLY: any alive Mob except owner, same squad, and peaceful/tamed creatures.
     *   DEFENSIVE:     only Mobs currently targeting/hurting the NPC, targeting/hurting owner,
     *                  or marked as owner's focusTarget.
     */
    public static boolean isValidTargetForScope(
            Entity npc,
            LivingEntity owner,
            Mob candidate,
            SoldierRecord.TargetScope scope,
            long nowTick
    ) {
        if (candidate == null || !candidate.isAlive() || candidate == npc) return false;
        if (isSameSquad(npc, candidate)) return false;
        if (scope == SoldierRecord.TargetScope.ALL) return true;
        if (scope == SoldierRecord.TargetScope.HOSTILES_ONLY) {
            return !isPeacefulEntity(candidate);
        }
        // DEFENSIVE:
        if (candidate.getTarget() == npc) return true;
        if (owner != null && candidate.getTarget() == owner) return true;
        if (npc instanceof LivingEntity ln && ln.getLastHurtByMob() == candidate && (ln.tickCount - ln.getLastHurtByMobTimestamp()) <= 160) {
            return true;
        }
        if (owner != null && owner.getLastHurtByMob() == candidate && (owner.tickCount - owner.getLastHurtByMobTimestamp()) <= 160) {
            return true;
        }
        if (userTargetId != null && nowTick <= userTargetUntilTick && userTargetId.equals(candidate.getUUID())) {
            return true;
        }
        return false;
    }

    /**
     * Derives Epic Fight playSpeed from the NPC's main-hand ATTACK_SPEED modifiers
     * (base 4.0, iron sword = 1.6 -> 1.30f), clamped to [0.75f, 1.45f].
     */
    public static float calcWeaponPlaySpeed(LivingEntity entity) {
        ItemStack stack = entity.getMainHandItem();
        if (stack.isEmpty()) return 1.30f;
        double base = 4.0;
        double add = 0.0;
        double mulBase = 0.0;
        double mulTotal = 1.0;
        for (AttributeModifier mod : stack.getAttributeModifiers(EquipmentSlot.MAINHAND).get(Attributes.ATTACK_SPEED)) {
            switch (mod.getOperation()) {
                case ADDITION -> add += mod.getAmount();
                case MULTIPLY_BASE -> mulBase += mod.getAmount();
                case MULTIPLY_TOTAL -> mulTotal *= (1.0 + mod.getAmount());
            }
        }
        double weaponSpeed = (base + add) * (1.0 + mulBase) * mulTotal;
        if (!Double.isFinite(weaponSpeed) || weaponSpeed <= 0.1) return 1.30f;
        float scaled = (float) (1.30 * (weaponSpeed / 1.6));
        return Math.max(0.75f, Math.min(1.45f, scaled));
    }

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

    // Cached reflection handles for optional FTB Teams compatibility
    private static boolean ftbTeamsChecked = false;
    private static java.lang.reflect.Method ftbApiMethod = null;
    private static java.lang.reflect.Method ftbGetManagerMethod = null;
    private static java.lang.reflect.Method ftbAreSameTeamMethod = null;

    /** True when two player UUIDs are identical or belong to the same FTB Team (if FTB Teams is loaded). */
    public static boolean areSameOwnerOrFtbTeam(UUID a, UUID b) {
        if (a == null || b == null) return false;
        if (a.equals(b)) return true;
        if (!ftbTeamsChecked) {
            ftbTeamsChecked = true;
            try {
                Class<?> apiCls = Class.forName("dev.ftb.mods.ftbteams.api.FTBTeamsAPI");
                ftbApiMethod = apiCls.getMethod("api");
                Class<?> apiInner = Class.forName("dev.ftb.mods.ftbteams.api.FTBTeamsAPI$API");
                ftbGetManagerMethod = apiInner.getMethod("getManager");
                Class<?> mgrCls = Class.forName("dev.ftb.mods.ftbteams.api.TeamManager");
                ftbAreSameTeamMethod = mgrCls.getMethod("arePlayersInSameTeam", UUID.class, UUID.class);
            } catch (Throwable ignored) {
                ftbApiMethod = null;
                ftbGetManagerMethod = null;
                ftbAreSameTeamMethod = null;
            }
        }
        if (ftbApiMethod != null && ftbGetManagerMethod != null && ftbAreSameTeamMethod != null) {
            try {
                Object api = ftbApiMethod.invoke(null);
                if (api == null) return false;
                Object mgr = ftbGetManagerMethod.invoke(api);
                if (mgr == null) return false;
                Object res = ftbAreSameTeamMethod.invoke(mgr, a, b);
                return Boolean.TRUE.equals(res);
            } catch (Throwable ignored) {
                return false;
            }
        }
        return false;
    }

    /** True when two entities belong to the same squad or same FTB Team (supports real Player owners & sim benchmarks). */
    public static boolean isSameSquad(Entity a, Entity b) {
        if (a == null || b == null) return false;
        if (a.getUUID().equals(b.getUUID())) return true;
        if (isAlly(a) && isAlly(b)) {
            UUID oa = getOwnerUUID(a);
            UUID ob = getOwnerUUID(b);
            return oa == null || ob == null || areSameOwnerOrFtbTeam(oa, ob);
        }
        if (a instanceof Player && b.getTags().contains(TAG_ALLY)) {
            UUID ob = getOwnerUUID(b);
            return ob != null && areSameOwnerOrFtbTeam(a.getUUID(), ob);
        }
        if (b instanceof Player && a.getTags().contains(TAG_ALLY)) {
            UUID oa = getOwnerUUID(a);
            return oa != null && areSameOwnerOrFtbTeam(oa, b.getUUID());
        }
        if (a instanceof Player && b instanceof Player) {
            return areSameOwnerOrFtbTeam(a.getUUID(), b.getUUID());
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
