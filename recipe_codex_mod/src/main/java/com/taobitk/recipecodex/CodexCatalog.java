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

public class CodexCatalog {
    private static final List<CodexEntry> ENTRIES = new ArrayList<>();

    public static void load() {
        ENTRIES.clear();
        try (InputStream is = CodexCatalog.class.getResourceAsStream("/assets/recipe_codex/data/codex_entries.json")) {
            if (is == null) return;
            Type type = new TypeToken<List<CodexEntry>>() {}.getType();
            List<CodexEntry> loaded = new Gson().fromJson(new InputStreamReader(is, StandardCharsets.UTF_8), type);
            if (loaded != null) {
                ENTRIES.addAll(loaded);
            }
        } catch (Throwable t) {
            System.err.println("[RecipeCodex] Failed to load codex_entries.json: " + t);
        }
    }

    public static List<CodexEntry> getAll() {
        return Collections.unmodifiableList(ENTRIES);
    }

    public static List<CodexEntry> getByTab(String tab) {
        List<CodexEntry> out = new ArrayList<>();
        for (CodexEntry e : ENTRIES) {
            if (tab.equals(e.tab)) out.add(e);
        }
        return out;
    }
}
