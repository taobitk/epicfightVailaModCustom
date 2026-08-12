package com.taobitk.originstats.stats;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.io.FileReader;
import java.io.InputStreamReader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

public class QuestConfigLoader {
    private static final Logger LOGGER = LogManager.getLogger();
    private static List<QuestDefinition> loadedQuests = new ArrayList<>();

    public static void loadConfig() {
        Path configPath = FMLPaths.CONFIGDIR.get().resolve("originstats/quests.json");
        File configFile = configPath.toFile();

        Gson gson = new Gson();
        Type listType = new TypeToken<List<QuestDefinition>>() {}.getType();

        if (configFile.exists()) {
            try (FileReader reader = new FileReader(configFile, StandardCharsets.UTF_8)) {
                loadedQuests = gson.fromJson(reader, listType);
                LOGGER.info("OriginStats: Loaded {} quests from quests.json", loadedQuests.size());
            } catch (Exception e) {
                LOGGER.error("OriginStats: Failed to load quests.json from config dir", e);
            }
        } else {
            try (InputStreamReader reader = new InputStreamReader(
                    QuestConfigLoader.class.getResourceAsStream("/assets/originstats/quests.json"), StandardCharsets.UTF_8)) {
                loadedQuests = gson.fromJson(reader, listType);
                LOGGER.info("OriginStats: Loaded default quests from jar resources");
            } catch (Exception e) {
                LOGGER.error("OriginStats: Failed to load default quests.json", e);
            }
        }

        if (loadedQuests == null) {
            loadedQuests = new ArrayList<>();
        }
    }

    public static List<QuestDefinition> getAllQuests() {
        if (loadedQuests == null || loadedQuests.isEmpty()) {
            loadConfig();
        }
        return loadedQuests;
    }

    public static QuestDefinition getQuestById(String questId) {
        if (questId == null || questId.isEmpty()) return null;
        return getAllQuests().stream()
                .filter(q -> q.getId().equalsIgnoreCase(questId))
                .findFirst()
                .orElse(null);
    }

    public static List<QuestDefinition> getQuestsForClass(String activeClass) {
        if (activeClass == null || activeClass.isEmpty()) {
            return getAllQuests();
        }
        return getAllQuests().stream()
                .filter(q -> q.isAllowedForClass(activeClass))
                .collect(Collectors.toList());
    }
}
