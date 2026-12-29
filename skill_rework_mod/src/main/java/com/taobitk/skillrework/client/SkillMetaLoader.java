package com.taobitk.skillrework.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Loads Vietnamese skill descriptions and tier metadata from recipe_codex:data/codex_skills.json
 * without creating a hard compile-time dependency on recipe_codex_mod.
 */
public final class SkillMetaLoader {
    private static final ResourceLocation CODEX_SKILLS_RL = new ResourceLocation("recipe_codex", "data/codex_skills.json");
    private static final Map<String, SkillMeta> CACHE = new HashMap<>();
    private static boolean loaded = false;

    public static final class SkillMeta {
        public final String id;
        public final String name;
        public final String tier;
        public final String category;
        public final String desc;
        public final String source;

        public SkillMeta(String id, String name, String tier, String category, String desc, String source) {
            this.id = id;
            this.name = name;
            this.tier = tier;
            this.category = category;
            this.desc = desc;
            this.source = source;
        }
    }

    private SkillMetaLoader() {}

    public static void ensureLoaded() {
        if (loaded) return;
        loaded = true;
        CACHE.clear();
        try {
            Optional<Resource> res = Minecraft.getInstance().getResourceManager().getResource(CODEX_SKILLS_RL);
            if (res.isEmpty()) return;
            try (InputStreamReader reader = new InputStreamReader(res.get().open(), StandardCharsets.UTF_8)) {
                JsonArray arr = JsonParser.parseReader(reader).getAsJsonArray();
                for (JsonElement el : arr) {
                    if (!el.isJsonObject()) continue;
                    JsonObject obj = el.getAsJsonObject();
                    String id = getStr(obj, "id");
                    if (id.isEmpty()) continue;
                    CACHE.put(id, new SkillMeta(
                            id,
                            getStr(obj, "name"),
                            getStr(obj, "tier"),
                            getStr(obj, "category"),
                            getStr(obj, "desc"),
                            getStr(obj, "source")
                    ));
                }
            }
        } catch (Throwable ignored) {
            // Gracefully fall back to Epic Fight native strings if resource is unavailable
        }
    }

    public static void invalidate() {
        loaded = false;
        CACHE.clear();
    }

    public static SkillMeta get(String skillId) {
        ensureLoaded();
        return CACHE.get(skillId);
    }

    private static String getStr(JsonObject obj, String key) {
        return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsString() : "";
    }
}
