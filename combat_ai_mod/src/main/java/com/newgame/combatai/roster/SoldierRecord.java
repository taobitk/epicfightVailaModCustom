package com.newgame.combatai.roster;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Persistent record for a single soldier owned by a player.
 * Tracks role, combat style (STYLE_01 agile / STYLE_02 fixed 1.30f / STYLE_03 weapon attack speed),
 * lifecycle state (ACTIVE / RECALLED / DEAD_CD), offline HP regen timestamp,
 * revive cooldown epoch, 4 upgrade tracks, custom gear slots, and deposited consumable stacks.
 */
public class SoldierRecord {
    public enum SoldierState { ACTIVE, RECALLED, DEAD_CD }
    public enum SoldierRole { BODYGUARD, FRONTLINE }
    public enum CombatStyle { STYLE_01, STYLE_02, STYLE_03 }
    public enum TargetScope { ALL, HOSTILES_ONLY, DEFENSIVE }

    public UUID id;
    public String name;
    public SoldierRole role = SoldierRole.BODYGUARD;
    public CombatStyle combatStyle = CombatStyle.STYLE_01;
    public TargetScope targetScope = TargetScope.HOSTILES_ONLY;
    public SoldierState state = SoldierState.RECALLED;
    public UUID entityUuid = null;
    public String skinFile = "";
    // 4-bit visual hide mask (keeps full armor stats/enchants): bit0=HEAD, bit1=CHEST, bit2=LEGS, bit3=FEET
    public int armorHideMask = 0;

    public static int armorSlotBit(net.minecraft.world.entity.EquipmentSlot slot) {
        if (slot == null) return 0;
        return switch (slot) {
            case HEAD -> 1;
            case CHEST -> 2;
            case LEGS -> 4;
            case FEET -> 8;
            default -> 0;
        };
    }

    public boolean isArmorHidden(net.minecraft.world.entity.EquipmentSlot slot) {
        int bit = armorSlotBit(slot);
        return bit != 0 && (armorHideMask & bit) != 0;
    }

    // Custom gear for STYLE_02: 0=MAINHAND, 1=HEAD, 2=CHEST, 3=LEGS, 4=FEET
    public final ItemStack[] customGear = new ItemStack[5];

    public float hp = 24.0f;
    public float maxHp = 24.0f;
    public float savedMaxHp = 0.0f; // Live maxHp captured on recall (includes armor/buff modifiers)
    public long lastUpdateTick = 0L;
    public long effectSavedTick = 0L;
    public long reviveReadyEpochSec = 0L;
    public final List<CompoundTag> savedEffects = new ArrayList<>();

    public int armorTier = 0;
    public int weaponTier = 0;
    public int protLevel = 0;
    public int sharpLevel = 0;
    public int bonusHpLevels = 0; // +1 Max HP per level

    // S2 (Tinh Nhuệ) parry cooldown recovery upgrade (0=2.6s/1.8s, 1=2.2s/1.5s, 2=1.8s/1.2s)
    public int s2ParryLv = 0;

    // S3 (Độc Cô) gradual AI unlocks (unlocked by default so upgrades are available immediately)
    public boolean s3Unlocked = true;
    public int s3StepLv = 0;  // 0 = step_backward, 1 = Ender Step
    public int s3ParryLv = 0; // 0 = 1.4s, 1 = 1.2s, 2 = 1.0s, 3 = 0.5s (pressured parry CD)
    public int s3SpeedLv = 0; // 0 = 1.00x, 1 = 1.15x, 2 = 1.25x, 3 = 1.35x

    // itemId -> count (deposited directly from player's real inventory)
    public final Map<String, Integer> foods = new LinkedHashMap<>();
    public final Map<String, Integer> drinks = new LinkedHashMap<>();
    public final Map<String, Integer> splashes = new LinkedHashMap<>();

    public SoldierRecord(UUID id, String name, SoldierRole role) {
        this.id = id;
        this.name = name;
        this.role = role;
        Arrays.fill(this.customGear, ItemStack.EMPTY);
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
        float styleBaseHp = (combatStyle == CombatStyle.STYLE_02)
                ? 30.0f
                : (combatStyle == CombatStyle.STYLE_03 ? 25.0f : SquadConfigLoader.ROSTER.baseMaxHp);
        this.maxHp = styleBaseHp + bonus + bonusHpLevels;
        float cap = (savedMaxHp > this.maxHp) ? savedMaxHp : this.maxHp;
        if (this.hp > cap) this.hp = cap;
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
        float cap = (savedMaxHp > maxHp) ? savedMaxHp : maxHp;
        if (heal > 0.0f && hp < cap) {
            hp = Math.min(cap, hp + heal);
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
        tag.putString("style", combatStyle.name());
        tag.putString("scope", targetScope.name());
        tag.putString("state", state.name());
        if (entityUuid != null) tag.putUUID("entityUuid", entityUuid);
        if (skinFile != null && !skinFile.isBlank()) tag.putString("skinFile", skinFile);
        if (armorHideMask != 0) tag.putInt("armorHideMask", armorHideMask & 0xF);
        tag.putFloat("hp", hp);
        tag.putFloat("maxHp", maxHp);
        tag.putFloat("savedMaxHp", savedMaxHp);
        tag.putLong("lastTick", lastUpdateTick);
        tag.putLong("effectSavedTick", effectSavedTick);
        tag.putLong("reviveAt", reviveReadyEpochSec);
        ListTag effList = new ListTag();
        for (CompoundTag et : savedEffects) {
            if (et != null) effList.add(et.copy());
        }
        tag.put("savedEffects", effList);
        tag.putInt("armor", armorTier);
        tag.putInt("weapon", weaponTier);
        tag.putInt("prot", protLevel);
        tag.putInt("sharp", sharpLevel);
        tag.putInt("bonusHp", bonusHpLevels);
        tag.putInt("s2ParryLv", s2ParryLv);
        tag.putBoolean("s3Unlocked", s3Unlocked);
        tag.putInt("s3StepLv", s3StepLv);
        tag.putInt("s3ParryLv", s3ParryLv);
        tag.putInt("s3SpeedLv", s3SpeedLv);
        tag.put("foods", saveMap(foods));
        tag.put("drinks", saveMap(drinks));
        tag.put("splashes", saveMap(splashes));
        ListTag gearList = new ListTag();
        for (int i = 0; i < customGear.length; i++) {
            ItemStack st = (customGear[i] != null) ? customGear[i] : ItemStack.EMPTY;
            gearList.add(st.save(new CompoundTag()));
        }
        tag.put("customGear", gearList);
        return tag;
    }

    public static SoldierRecord load(CompoundTag tag) {
        UUID id = tag.hasUUID("id") ? tag.getUUID("id") : UUID.randomUUID();
        String name = tag.getString("name");
        SoldierRole role = SoldierRole.BODYGUARD;
        try { role = SoldierRole.valueOf(tag.getString("role")); } catch (Exception ignored) {}
        SoldierRecord r = new SoldierRecord(id, name.isEmpty() ? "Lính" : name, role);
        try {
            if (tag.contains("style")) r.combatStyle = CombatStyle.valueOf(tag.getString("style"));
        } catch (Exception ignored) {}
        try {
            if (tag.contains("scope")) r.targetScope = TargetScope.valueOf(tag.getString("scope"));
        } catch (Exception ignored) {}
        try { r.state = SoldierState.valueOf(tag.getString("state")); } catch (Exception ignored) {}
        if (tag.hasUUID("entityUuid")) r.entityUuid = tag.getUUID("entityUuid");
        r.skinFile = tag.contains("skinFile") ? tag.getString("skinFile") : "";
        r.armorHideMask = tag.getInt("armorHideMask") & 0xF;
        r.armorTier = tag.getInt("armor");
        r.weaponTier = tag.getInt("weapon");
        r.protLevel = tag.getInt("prot");
        r.sharpLevel = tag.getInt("sharp");
        r.bonusHpLevels = tag.getInt("bonusHp");
        r.s2ParryLv = Math.max(0, Math.min(2, tag.getInt("s2ParryLv")));
        r.s3Unlocked = (r.combatStyle == CombatStyle.STYLE_03) || tag.getBoolean("s3Unlocked");
        r.s3StepLv = Math.max(0, Math.min(1, tag.getInt("s3StepLv")));
        r.s3ParryLv = Math.max(0, Math.min(3, tag.getInt("s3ParryLv")));
        r.s3SpeedLv = Math.max(0, Math.min(3, tag.getInt("s3SpeedLv")));
        r.savedMaxHp = tag.contains("savedMaxHp") ? tag.getFloat("savedMaxHp") : 0.0f;
        r.recalcMaxHp();
        float cap = (r.savedMaxHp > r.maxHp) ? r.savedMaxHp : r.maxHp;
        r.hp = Math.min(cap, tag.contains("hp") ? tag.getFloat("hp") : r.maxHp);
        r.lastUpdateTick = tag.getLong("lastTick");
        r.effectSavedTick = tag.getLong("effectSavedTick");
        r.reviveReadyEpochSec = tag.getLong("reviveAt");
        r.savedEffects.clear();
        if (tag.contains("savedEffects", Tag.TAG_LIST)) {
            ListTag effList = tag.getList("savedEffects", Tag.TAG_COMPOUND);
            for (int i = 0; i < effList.size(); i++) {
                r.savedEffects.add(effList.getCompound(i).copy());
            }
        }
        loadMap(tag.getList("foods", Tag.TAG_COMPOUND), r.foods);
        loadMap(tag.getList("drinks", Tag.TAG_COMPOUND), r.drinks);
        loadMap(tag.getList("splashes", Tag.TAG_COMPOUND), r.splashes);
        if (tag.contains("customGear", Tag.TAG_LIST)) {
            ListTag gearList = tag.getList("customGear", Tag.TAG_COMPOUND);
            for (int i = 0; i < r.customGear.length && i < gearList.size(); i++) {
                r.customGear[i] = ItemStack.of(gearList.getCompound(i));
            }
        }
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
