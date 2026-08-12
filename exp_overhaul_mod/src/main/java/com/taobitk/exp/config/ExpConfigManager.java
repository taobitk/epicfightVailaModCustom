package com.taobitk.exp.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import net.minecraft.world.entity.Entity;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.ForgeRegistries;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class ExpConfigManager {
    private static final Logger LOGGER = LogManager.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Set<String> IGNORED_MOBS = new HashSet<>();

    public static class ConfigData {
        public List<String> ignored_mobs = new ArrayList<>();
    }

    public static void loadConfig() {
        try {
            Path configPath = FMLPaths.CONFIGDIR.get().resolve("exp_overhaul_config.json");
            File configFile = configPath.toFile();

            if (!configFile.exists()) {
                ConfigData defaultConfig = createDefaultConfig();
                try (FileWriter writer = new FileWriter(configFile)) {
                    GSON.toJson(defaultConfig, writer);
                }
                LOGGER.info("[ExpOverhaul] Created default config at {}", configFile.getAbsolutePath());
                IGNORED_MOBS.clear();
                IGNORED_MOBS.addAll(defaultConfig.ignored_mobs);
            } else {
                try (FileReader reader = new FileReader(configFile)) {
                    ConfigData config = GSON.fromJson(reader, ConfigData.class);
                    IGNORED_MOBS.clear();
                    if (config != null && config.ignored_mobs != null) {
                        IGNORED_MOBS.addAll(config.ignored_mobs);
                    }
                }
                LOGGER.info("[ExpOverhaul] Loaded {} ignored mob types from config.", IGNORED_MOBS.size());
            }
        } catch (Exception e) {
            LOGGER.error("[ExpOverhaul] Failed to load config file: ", e);
        }
    }

    private static ConfigData createDefaultConfig() {
        ConfigData config = new ConfigData();
        config.ignored_mobs.add("minecraft:cow");
        config.ignored_mobs.add("minecraft:pig");
        config.ignored_mobs.add("minecraft:sheep");
        config.ignored_mobs.add("minecraft:chicken");
        config.ignored_mobs.add("minecraft:horse");
        config.ignored_mobs.add("minecraft:donkey");
        config.ignored_mobs.add("minecraft:mule");
        config.ignored_mobs.add("minecraft:llama");
        config.ignored_mobs.add("minecraft:rabbit");
        config.ignored_mobs.add("minecraft:turtle");
        config.ignored_mobs.add("minecraft:villager");
        config.ignored_mobs.add("minecraft:wandering_trader");
        config.ignored_mobs.add("minecraft:bat");
        config.ignored_mobs.add("minecraft:squid");
        config.ignored_mobs.add("minecraft:glow_squid");
        config.ignored_mobs.add("minecraft:cat");
        config.ignored_mobs.add("minecraft:wolf");
        config.ignored_mobs.add("minecraft:fox");
        config.ignored_mobs.add("minecraft:axolotl");
        config.ignored_mobs.add("minecraft:frog");
        config.ignored_mobs.add("minecraft:bee");
        config.ignored_mobs.add("minecraft:camel");
        config.ignored_mobs.add("minecraft:sniffer");
        config.ignored_mobs.add("minecraft:tadpole");
        config.ignored_mobs.add("minecraft:strider");
        config.ignored_mobs.add("minecraft:allay");
        config.ignored_mobs.add("minecraft:iron_golem");
        config.ignored_mobs.add("minecraft:snow_golem");
        return config;
    }

    public static boolean isIgnoredMob(Entity entity) {
        if (entity == null) return false;
        var key = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
        if (key == null) return false;
        return IGNORED_MOBS.contains(key.toString());
    }
}
