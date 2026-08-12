package com.taobitk.originstats.stats;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.taobitk.originstats.OriginStatsMod;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.File;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class EvolutionConfigLoader {
    private static final List<EvolutionDefinition> evolutions = new ArrayList<>();
    private static final Map<String, EvolutionDefinition> evolutionMap = new HashMap<>();

    public static void loadConfig() {
        evolutions.clear();
        evolutionMap.clear();

        File dir = FMLPaths.CONFIGDIR.get().resolve("originstats").toFile();
        if (!dir.exists()) {
            dir.mkdirs();
        }

        File file = new File(dir, "evolutions.json");
        if (!file.exists()) {
            OriginStatsMod.LOGGER.warn("evolutions.json not found in config/originstats/");
            return;
        }

        try (java.io.InputStreamReader reader = new java.io.InputStreamReader(new java.io.FileInputStream(file),
                java.nio.charset.StandardCharsets.UTF_8)) {
            Type listType = new TypeToken<ArrayList<EvolutionDefinition>>() {
            }.getType();
            List<EvolutionDefinition> loaded = new Gson().fromJson(reader, listType);
            if (loaded != null) {
                for (EvolutionDefinition evo : loaded) {
                    evolutions.add(evo);
                    evolutionMap.put(evo.getTargetClass(), evo);
                }
                OriginStatsMod.LOGGER.info("Loaded {} evolutions from evolutions.json", evolutions.size());
            }
        } catch (Exception e) {
            OriginStatsMod.LOGGER.error("Failed to load evolutions.json: ", e);
        }
    }

    public static List<EvolutionDefinition> getAllEvolutions() {
        return evolutions;
    }

    public static List<EvolutionDefinition> getEvolutionsForClass(String baseClass) {
        List<EvolutionDefinition> list = new ArrayList<>();
        for (EvolutionDefinition evo : evolutions) {
            if (evo.getBaseClass().equalsIgnoreCase(baseClass)) {
                list.add(evo);
            }
        }
        return list;
    }

    public static EvolutionDefinition getEvolution(String targetClass) {
        return evolutionMap.get(targetClass);
    }
}
