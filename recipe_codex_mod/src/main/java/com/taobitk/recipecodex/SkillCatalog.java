package com.taobitk.recipecodex;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class SkillCatalog {
    private static final List<SkillEntry> SKILLS = new ArrayList<>();

    public static void load() {
        SKILLS.clear();
        try (InputStream is = SkillCatalog.class.getResourceAsStream("/assets/recipe_codex/data/codex_skills.json")) {
            if (is == null) return;
            Type type = new TypeToken<List<SkillEntry>>() {}.getType();
            List<SkillEntry> loaded = new Gson().fromJson(new InputStreamReader(is, StandardCharsets.UTF_8), type);
            if (loaded != null) {
                SKILLS.addAll(loaded);
            }
        } catch (Throwable t) {
            System.err.println("[RecipeCodex] Failed to load codex_skills.json: " + t);
        }
    }

    public static List<SkillEntry> getAll() {
        if (SKILLS.isEmpty()) load();
        return Collections.unmodifiableList(SKILLS);
    }
}
