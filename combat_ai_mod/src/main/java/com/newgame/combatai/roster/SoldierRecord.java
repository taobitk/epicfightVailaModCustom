package com.newgame.combatai.roster;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Persistent record for a single soldier owned by a player.
 * Tracks role, lifecycle state (ACTIVE / RECALLED / DEAD_CD), offline HP regen timestamp,
 * revive cooldown epoch, 4 upgrade tracks, and deposited consumable stacks.
 */
public class SoldierRecord {
    public enum SoldierState { ACTIVE, RECALLED, DEAD_CD }
    public enum SoldierRole { BODYGUARD, FRONTLINE }

    public UUID id;
    public String name;
    public SoldierRole role = SoldierRole.BODYGUARD;
    public SoldierState state = SoldierState.RECALLED;
    public UUID entityUuid = null;

    public float hp = 24.0f;
    public float maxHp = 24.0f;
    public long lastUpdateTick = 0L;
    public long reviveReadyEpochSec = 0L;

    public int armorTier = 0;
    public int weaponTier = 0;
    public int protLevel = 0;
    public int sharpLevel = 0;

    // itemId -> count (deposited directly from player's real inventory)
    public final Map<String, Integer> foods = new LinkedHashMap<>();
    public final Map<String, Integer> drinks = new LinkedHashMap<>();
    public final Map<String, Integer> splashes = new LinkedHashMap<>();

    public SoldierRecord(UUID id, String name, SoldierRole role) {
        this.id = id;
        this.name = name;
        this.role = role;
        this.maxHp = SquadConfigLoader.ROSTER.baseMaxHp;
        this.hp = this.maxHp;
    }

    public int totalCount(Map<String, Integer> map) {
        int s = 0;
        for (int v : map.values()) s += Math.max(0, v);
        return s;
    }

    /** Picks the highest-heal deposited item from the specified map (without consuming). */
    public SquadConfigLoader.ConsumableEntry peekBest(Map<String, Integer> map) {
        SquadConfigLoader.ConsumableEntry best = null;
        for (Map.Entry<String, Integer> e : map.entrySet()) {
            if (e.getValue() <= 0) continue;
            SquadConfigLoader.ConsumableEntry cfg = SquadConfigLoader.findConsumable(e.getKey());
            if (cfg == null) continue;
            if (best == null || cfg.healAmount > best.healAmount) best = cfg;
        }
        return best;
    }

    /** Consumes 1 unit of the best available item from the map and returns its config entry. */
    public SquadConfigLoader.ConsumableEntry consumeBest(Map<String, Integer> map) {
        SquadConfigLoader.ConsumableEntry best = peekBest(map);
        if (best == null) return null;
        int cur = map.getOrDefault(best.item, 0);
        if (cur <= 1) map.remove(best.item);
        else map.put(best.item, cur - 1);
        return best;
    }

    public void addItem(String type, String itemId, int qty) {
        Map<String, Integer> target = mapForType(type);
        if (target == null || qty <= 0) return;
        target.put(itemId, target.getOrDefault(itemId, 0) + qty);
    }

    public Map<String, Integer> mapForType(String type) {
        if ("food".equals(type)) return foods;
        if ("drink".equals(type)) return drinks;
        if ("splash".equals(type)) return splashes;
        return null;
    }

    public void recalcMaxHp() {
        float bonus = 0.0f;
        for (SquadConfigLoader.ArmorTier t : SquadConfigLoader.UPGRADES.armorTiers) {
            if (t.tier == armorTier) { bonus = t.bonusMaxHp; break; }
        }
        this.maxHp = SquadConfigLoader.ROSTER.baseMaxHp + bonus;
        if (this.hp > this.maxHp) this.hp = this.maxHp;
    }

    public float calcAttackDamage() {
        float bonus = 0.0f;
        for (SquadConfigLoader.WeaponTier t : SquadConfigLoader.UPGRADES.weaponTiers) {
            if (t.tier == weaponTier) { bonus = t.bonusDamage; break; }
        }
        float sharpBonus = sharpLevel > 0 ? (0.5f * sharpLevel + 0.5f) : 0.0f;
        return SquadConfigLoader.ROSTER.baseDamage + bonus + sharpBonus;
    }

    public void applyOfflineRegen(long nowTick) {
        if (state != SoldierState.RECALLED || lastUpdateTick <= 0L || nowTick <= lastUpdateTick) {
            lastUpdateTick = nowTick;
            return;
        }
        long dt = nowTick - lastUpdateTick;
        float heal = dt * SquadConfigLoader.ROSTER.offlineRegenHpPerTick;
        if (heal > 0.0f && hp < maxHp) {
            hp = Math.min(maxHp, hp + heal);
        }
        lastUpdateTick = nowTick;
    }

    public long reviveSecondsLeft(long nowEpochSec) {
        if (state != SoldierState.DEAD_CD) return 0L;
        return Math.max(0L, reviveReadyEpochSec - nowEpochSec);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", id);
        tag.putString("name", name != null ? name : "Lính");
        tag.putString("role", role.name());
        tag.putString("state", state.name());
        if (entityUuid != null) tag.putUUID("entityUuid", entityUuid);
        tag.putFloat("hp", hp);
        tag.putFloat("maxHp", maxHp);
        tag.putLong("lastTick", lastUpdateTick);
        tag.putLong("reviveAt", reviveReadyEpochSec);
        tag.putInt("armor", armorTier);
        tag.putInt("weapon", weaponTier);
        tag.putInt("prot", protLevel);
        tag.putInt("sharp", sharpLevel);
        tag.put("foods", saveMap(foods));
        tag.put("drinks", saveMap(drinks));
        tag.put("splashes", saveMap(splashes));
        return tag;
    }

    public static SoldierRecord load(CompoundTag tag) {
        UUID id = tag.hasUUID("id") ? tag.getUUID("id") : UUID.randomUUID();
        String name = tag.getString("name");
        SoldierRole role = SoldierRole.BODYGUARD;
        try { role = SoldierRole.valueOf(tag.getString("role")); } catch (Exception ignored) {}
        SoldierRecord r = new SoldierRecord(id, name.isEmpty() ? "Lính" : name, role);
        try { r.state = SoldierState.valueOf(tag.getString("state")); } catch (Exception ignored) {}
        if (tag.hasUUID("entityUuid")) r.entityUuid = tag.getUUID("entityUuid");
        r.armorTier = tag.getInt("armor");
        r.weaponTier = tag.getInt("weapon");
        r.protLevel = tag.getInt("prot");
        r.sharpLevel = tag.getInt("sharp");
        r.recalcMaxHp();
        r.hp = Math.min(r.maxHp, tag.contains("hp") ? tag.getFloat("hp") : r.maxHp);
        r.lastUpdateTick = tag.getLong("lastTick");
        r.reviveReadyEpochSec = tag.getLong("reviveAt");
        loadMap(tag.getList("foods", Tag.TAG_COMPOUND), r.foods);
        loadMap(tag.getList("drinks", Tag.TAG_COMPOUND), r.drinks);
        loadMap(tag.getList("splashes", Tag.TAG_COMPOUND), r.splashes);
        return r;
    }

    private static ListTag saveMap(Map<String, Integer> map) {
        ListTag list = new ListTag();
        for (Map.Entry<String, Integer> e : map.entrySet()) {
            if (e.getValue() <= 0) continue;
            CompoundTag t = new CompoundTag();
            t.putString("k", e.getKey());
            t.putInt("v", e.getValue());
            list.add(t);
        }
        return list;
    }

    private static void loadMap(ListTag list, Map<String, Integer> out) {
        out.clear();
        for (int i = 0; i < list.size(); i++) {
            CompoundTag t = list.getCompound(i);
            int v = t.getInt("v");
            if (v > 0) out.put(t.getString("k"), v);
        }
    }
}
