package com.taobitk.originstats.stats;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.taobitk.originstats.OriginStatsMod;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.*;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;

public class StatConfigLoader {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Map<String, StatDefinition> STAT_MAP = new java.util.concurrent.ConcurrentHashMap<>();

    public static void loadConfig() {
        STAT_MAP.clear();
        try {
            Path configDir = FMLPaths.CONFIGDIR.get().resolve("originstats");
            File folder = configDir.toFile();
            if (!folder.exists()) {
                folder.mkdirs();
            }

            File configFile = new File(folder, "stats.json");
            if (!configFile.exists()) {
                createDefaultConfig(configFile);
            }

            try (InputStreamReader reader = new InputStreamReader(new FileInputStream(configFile), StandardCharsets.UTF_8)) {
                Type type = new TypeToken<List<StatDefinition>>() {}.getType();
                List<StatDefinition> list = GSON.fromJson(reader, type);
                if (list != null) {
                    for (StatDefinition stat : list) {
                        STAT_MAP.put(stat.getId(), stat);
                    }
                }
            }
            OriginStatsMod.LOGGER.info("Loaded {} stats from stats.json", STAT_MAP.size());
        } catch (Exception e) {
            OriginStatsMod.LOGGER.error("Failed to load stats.json", e);
        }
    }

    private static void createDefaultConfig(File file) {
        List<StatDefinition> defaults = new ArrayList<>();
        defaults.add(new StatDefinition("health", "Máu (HP)", "minecraft:generic.max_health", 2.0, "ADDITION", 1, 50, "minecraft:red_dye"));
        defaults.add(new StatDefinition("attack_damage", "Sát Thương (ATK)", "minecraft:generic.attack_damage", 0.5, "ADDITION", 1, 50, "minecraft:iron_sword"));
        defaults.add(new StatDefinition("armor", "Giáp (Armor)", "minecraft:generic.armor", 1.0, "ADDITION", 1, 30, "minecraft:iron_chestplate"));
        defaults.add(new StatDefinition("speed", "Tốc Độ Di Chuyển", "minecraft:generic.movement_speed", 0.01, "ADDITION", 2, 20, "minecraft:feather"));
        defaults.add(new StatDefinition("stamina", "Thể Lực (Stamina)", "epicfight:stamina", 5.0, "ADDITION", 1, 40, "minecraft:sugar"));

        try (OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8)) {
            GSON.toJson(defaults, writer);
        } catch (Exception e) {
            OriginStatsMod.LOGGER.error("Failed to create default stats.json", e);
        }
    }

    public static Collection<StatDefinition> getAllStats() {
        return new ArrayList<>(STAT_MAP.values());
    }

    public static StatDefinition getStat(String id) {
        return STAT_MAP.get(id);
    }

    public static void setStatsFromServer(List<StatDefinition> stats) {
        STAT_MAP.clear();
        for (StatDefinition s : stats) {
            STAT_MAP.put(s.getId(), s);
        }
    }

    public static String toJson(Collection<StatDefinition> stats) {
        return GSON.toJson(stats);
    }

    public static List<StatDefinition> fromJson(String json) {
        Type type = new TypeToken<List<StatDefinition>>() {}.getType();
        return GSON.fromJson(json, type);
    }
}
