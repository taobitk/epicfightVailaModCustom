package com.taobitk.originstats.stats;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.InputStreamReader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class ElementalEffectConfigLoader {
    private static final Gson GSON = new Gson();
    private static List<ElementalEffectDefinition> effects = new ArrayList<>();

    public static void loadConfig() {
        File configDir = FMLPaths.CONFIGDIR.get().resolve("originstats").toFile();
        if (!configDir.exists()) {
            configDir.mkdirs();
        }
        File configFile = new File(configDir, "elemental_effects.json");

        if (!configFile.exists()) {
            try (var is = ElementalEffectConfigLoader.class.getResourceAsStream("/data/originstats/elemental_effects.json")) {
                if (is != null) {
                    try (var reader = new InputStreamReader(is, StandardCharsets.UTF_8);
                         var writer = new FileWriter(configFile, StandardCharsets.UTF_8)) {
                        reader.transferTo(writer);
                    }
                }
            } catch (Exception ignored) {}
        }

        if (configFile.exists()) {
            try (FileReader reader = new FileReader(configFile, StandardCharsets.UTF_8)) {
                Type type = new TypeToken<List<ElementalEffectDefinition>>() {}.getType();
                List<ElementalEffectDefinition> loaded = GSON.fromJson(reader, type);
                if (loaded != null) {
                    effects = loaded;
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    public static List<ElementalEffectDefinition> getEffects() {
        return effects;
    }

    public static ElementalEffectDefinition getEffect(String id) {
        for (ElementalEffectDefinition effect : effects) {
            if (effect.getId().equalsIgnoreCase(id)) {
                return effect;
            }
        }
        return null;
    }
}
