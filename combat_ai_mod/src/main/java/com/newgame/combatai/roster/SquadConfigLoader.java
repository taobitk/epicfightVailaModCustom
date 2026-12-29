package com.newgame.combatai.roster;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Data-driven JSON loader for config/combat_ai_mod/{roster_rules,upgrade_tracks,consumables}.json.
 * Auto-generates readable defaults on first launch and supports hot reload via /squad reload.
 */
public class SquadConfigLoader {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static RosterRules ROSTER = RosterRules.defaults();
    public static UpgradeTracks UPGRADES = UpgradeTracks.defaults();
    public static ConsumablesConfig CONSUMABLES = ConsumablesConfig.defaults();
    public static RangedWeaponsConfig RANGED = RangedWeaponsConfig.defaults();

    public static Path configDir() {
        return FMLPaths.CONFIGDIR.get().resolve("combat_ai_mod");
    }

    public static void loadAll() {
        try {
            Path dir = configDir();
            Files.createDirectories(dir);
            ROSTER = loadOrCreate(dir.resolve("roster_rules.json"), RosterRules.class, RosterRules.defaults());
            UPGRADES = loadOrCreate(dir.resolve("upgrade_tracks.json"), UpgradeTracks.class, UpgradeTracks.defaults());
            CONSUMABLES = loadOrCreate(dir.resolve("consumables.json"), ConsumablesConfig.class, ConsumablesConfig.defaults());
            RANGED = loadOrCreate(dir.resolve("ranged_weapons.json"), RangedWeaponsConfig.class, RangedWeaponsConfig.defaults());
            LOGGER.info("[SquadConfig] Loaded data-driven configs (baseMax={}, reviveCd={}s, consumables={}, ranged={})",
                    ROSTER.baseMaxSoldiers, ROSTER.reviveCooldownSeconds, CONSUMABLES.entries.size(), RANGED.entries.size());
        } catch (Throwable t) {
            LOGGER.error("[SquadConfig] Failed to load configs, using defaults: {}", t.toString());
            ROSTER = RosterRules.defaults();
            UPGRADES = UpgradeTracks.defaults();
            CONSUMABLES = ConsumablesConfig.defaults();
            RANGED = RangedWeaponsConfig.defaults();
        }
    }

    private static <T> T loadOrCreate(Path file, Class<T> cls, T fallback) throws Exception {
        if (!Files.exists(file)) {
            Files.writeString(file, GSON.toJson(fallback), StandardCharsets.UTF_8);
            return fallback;
        }
        String raw = Files.readString(file, StandardCharsets.UTF_8);
        T parsed = GSON.fromJson(raw, cls);
        return parsed != null ? parsed : fallback;
    }

    public static ConsumableEntry findConsumable(String itemId) {
        for (ConsumableEntry e : CONSUMABLES.entries) {
            if (e.item.equals(itemId)) return e;
        }
        ResourceLocation rl = ResourceLocation.tryParse(itemId);
        if (rl != null) {
            Item item = ForgeRegistries.ITEMS.getValue(rl);
            if (item != null && item != Items.AIR) {
                FoodProperties fp = item.getFoodProperties();
                if (fp != null) {
                    return new ConsumableEntry("food", itemId, Math.max(4.0f, fp.getNutrition() * 1.1f), 32);
                }
            }
        }
        return null;
    }

    public static RangedWeaponEntry findRangedWeapon(String itemId) {
        for (RangedWeaponEntry e : RANGED.entries) {
            if (e.item.equals(itemId)) return e;
        }
        return null;
    }

    public static class RosterRules {
        public int baseMaxSoldiers = 2;
        public int reviveCooldownSeconds = 180;
        public float offlineRegenHpPerTick = 0.05f; // +1 HP / 20 ticks (1 HP/s)
        public float baseMaxHp = 24.0f;
        public float baseDamage = 5.0f;
        public float baseMoveSpeed = 0.34f;
        public List<SlotUnlockRule> slotUnlockRules = new ArrayList<>();

        public static RosterRules defaults() {
            RosterRules r = new RosterRules();
            r.slotUnlockRules.add(new SlotUnlockRule("tag", "squad_rank_1", 1));
            r.slotUnlockRules.add(new SlotUnlockRule("tag", "squad_rank_2", 2));
            r.slotUnlockRules.add(new SlotUnlockRule("xp_level", "30", 1));
            return r;
        }
    }

    public static class SlotUnlockRule {
        public String type; // "tag", "xp_level", "advancement"
        public String value;
        public int bonusSlots;
        public SlotUnlockRule() {}
        public SlotUnlockRule(String type, String value, int bonusSlots) {
            this.type = type; this.value = value; this.bonusSlots = bonusSlots;
        }
    }

    public static class UpgradeTracks {
        public List<ArmorTier> armorTiers = new ArrayList<>();
        public List<WeaponTier> weaponTiers = new ArrayList<>();
        public List<EnchantStep> protectionLevels = new ArrayList<>();
        public List<EnchantStep> sharpnessLevels = new ArrayList<>();

        public static UpgradeTracks defaults() {
            UpgradeTracks u = new UpgradeTracks();
            u.armorTiers.add(new ArmorTier(0, "Giáp Da", 0.0f, 0, Map.of(),
                    "minecraft:leather_helmet", "minecraft:leather_chestplate",
                    "minecraft:leather_leggings", "minecraft:leather_boots"));
            u.armorTiers.add(new ArmorTier(1, "Giáp Sắt", 6.0f, 3, Map.of("minecraft:iron_ingot", 8),
                    "minecraft:iron_helmet", "minecraft:iron_chestplate",
                    "minecraft:iron_leggings", "minecraft:iron_boots"));
            u.armorTiers.add(new ArmorTier(2, "Giáp Kim Cương", 14.0f, 6, Map.of("minecraft:diamond", 8),
                    "minecraft:diamond_helmet", "minecraft:diamond_chestplate",
                    "minecraft:diamond_leggings", "minecraft:diamond_boots"));
            u.armorTiers.add(new ArmorTier(3, "Giáp Netherite", 24.0f, 10, Map.of("minecraft:netherite_ingot", 2),
                    "minecraft:netherite_helmet", "minecraft:netherite_chestplate",
                    "minecraft:netherite_leggings", "minecraft:netherite_boots"));

            u.weaponTiers.add(new WeaponTier(0, "Kiếm Đá", 0.0f, 0, Map.of(), "minecraft:stone_sword"));
            u.weaponTiers.add(new WeaponTier(1, "Kiếm Sắt", 2.0f, 2, Map.of("minecraft:iron_ingot", 4), "minecraft:iron_sword"));
            u.weaponTiers.add(new WeaponTier(2, "Kiếm Kim Cương", 4.5f, 5, Map.of("minecraft:diamond", 4), "minecraft:diamond_sword"));
            u.weaponTiers.add(new WeaponTier(3, "Kiếm Netherite", 7.0f, 9, Map.of("minecraft:netherite_ingot", 1), "minecraft:netherite_sword"));

            u.protectionLevels.add(new EnchantStep(0, 0, Map.of()));
            u.protectionLevels.add(new EnchantStep(1, 3, Map.of("minecraft:lapis_lazuli", 6)));
            u.protectionLevels.add(new EnchantStep(2, 5, Map.of("minecraft:gold_ingot", 4)));
            u.protectionLevels.add(new EnchantStep(3, 8, Map.of("minecraft:diamond", 3)));
            u.protectionLevels.add(new EnchantStep(4, 12, Map.of("minecraft:diamond", 6)));

            u.sharpnessLevels.add(new EnchantStep(0, 0, Map.of()));
            u.sharpnessLevels.add(new EnchantStep(1, 3, Map.of("minecraft:quartz", 6)));
            u.sharpnessLevels.add(new EnchantStep(2, 5, Map.of("minecraft:iron_ingot", 6)));
            u.sharpnessLevels.add(new EnchantStep(3, 8, Map.of("minecraft:diamond", 3)));
            u.sharpnessLevels.add(new EnchantStep(4, 12, Map.of("minecraft:diamond", 6)));
            return u;
        }
    }

    public static class ArmorTier {
        public int tier;
        public String name;
        public float bonusMaxHp;
        public float armorPoints;
        public int costXpLevels;
        public Map<String, Integer> costItems = new LinkedHashMap<>();
        public String helmet, chestplate, leggings, boots;
        public ArmorTier() {}
        public ArmorTier(int tier, String name, float bonusMaxHp, int costXpLevels, Map<String, Integer> costItems,
                         String helmet, String chestplate, String leggings, String boots) {
            this(tier, name, bonusMaxHp, 0.0f, costXpLevels, costItems, helmet, chestplate, leggings, boots);
        }
        public ArmorTier(int tier, String name, float bonusMaxHp, float armorPoints, int costXpLevels, Map<String, Integer> costItems,
                         String helmet, String chestplate, String leggings, String boots) {
            this.tier = tier; this.name = name; this.bonusMaxHp = bonusMaxHp; this.armorPoints = armorPoints;
            this.costXpLevels = costXpLevels;
            this.costItems = new LinkedHashMap<>(costItems);
            this.helmet = helmet; this.chestplate = chestplate; this.leggings = leggings; this.boots = boots;
        }
    }

    public static class WeaponTier {
        public int tier;
        public String name;
        public float bonusDamage;
        public int costXpLevels;
        public Map<String, Integer> costItems = new LinkedHashMap<>();
        public String item;
        public String itemStyle02;
        public WeaponTier() {}
        public WeaponTier(int tier, String name, float bonusDamage, int costXpLevels, Map<String, Integer> costItems, String item) {
            this.tier = tier; this.name = name; this.bonusDamage = bonusDamage; this.costXpLevels = costXpLevels;
            this.costItems = new LinkedHashMap<>(costItems); this.item = item;
        }
        public String resolveItem(boolean isStyle02Only) {
            if (isStyle02Only && itemStyle02 != null && !itemStyle02.isBlank()) return itemStyle02;
            return item;
        }
    }

    public static class EnchantStep {
        public int level;
        public int costXpLevels;
        public Map<String, Integer> costItems = new LinkedHashMap<>();
        public EnchantStep() {}
        public EnchantStep(int level, int costXpLevels, Map<String, Integer> costItems) {
            this.level = level; this.costXpLevels = costXpLevels; this.costItems = new LinkedHashMap<>(costItems);
        }
    }

    public static class ConsumablesConfig {
        public List<ConsumableEntry> entries = new ArrayList<>();
        public static ConsumablesConfig defaults() {
            ConsumablesConfig c = new ConsumablesConfig();
            c.entries.add(new ConsumableEntry("food", "minecraft:bread", 4.0f, 40));
            c.entries.add(new ConsumableEntry("food", "minecraft:cooked_beef", 7.0f, 36));
            c.entries.add(new ConsumableEntry("food", "minecraft:golden_carrot", 10.0f, 32));
            c.entries.add(new ConsumableEntry("food", "minecraft:golden_apple", 14.0f, 28));
            c.entries.add(new ConsumableEntry("drink", "minecraft:potion", 8.0f, 24));
            c.entries.add(new ConsumableEntry("drink", "minecraft:honey_bottle", 5.0f, 28));
            c.entries.add(new ConsumableEntry("splash", "minecraft:splash_potion", 8.0f, 0));
            return c;
        }
    }

    public static class ConsumableEntry {
        public String type; // "food", "drink", "splash"
        public String item;
        public float healAmount;
        public int channelTicks;
        public ConsumableEntry() {}
        public ConsumableEntry(String type, String item, float healAmount, int channelTicks) {
            this.type = type; this.item = item; this.healAmount = healAmount; this.channelTicks = channelTicks;
        }
    }

    public static class RangedWeaponsConfig {
        public List<RangedWeaponEntry> entries = new ArrayList<>();
        public static RangedWeaponsConfig defaults() {
            RangedWeaponsConfig c = new RangedWeaponsConfig();
            c.entries.add(new RangedWeaponEntry("minecraft:bow",
                    List.of("p1nero_bow:biped/bow_auto1", "p1nero_bow:biped/bow_auto2", "p1nero_bow:biped/bow_auto3"),
                    18.0f, 6.0f, 20, 5.5f, 2.2f));
            c.entries.add(new RangedWeaponEntry("aquaculture:neptunium_bow",
                    List.of("p1nero_bow:biped/bow_auto1", "p1nero_bow:biped/bow_auto2", "p1nero_bow:biped/bow_dash_attack"),
                    22.0f, 7.0f, 16, 8.0f, 2.6f));
            return c;
        }
    }

    public static class RangedWeaponEntry {
        public String item;
        public List<String> animations = new ArrayList<>();
        public float range;
        public float preferredMinDist;
        public int attackCdTicks;
        public float arrowDamage;
        public float arrowVelocity;
        public RangedWeaponEntry() {}
        public RangedWeaponEntry(String item, List<String> animations, float range, float preferredMinDist,
                                 int attackCdTicks, float arrowDamage, float arrowVelocity) {
            this.item = item;
            this.animations = new ArrayList<>(animations);
            this.range = range;
            this.preferredMinDist = preferredMinDist;
            this.attackCdTicks = attackCdTicks;
            this.arrowDamage = arrowDamage;
            this.arrowVelocity = arrowVelocity;
        }
    }
}
