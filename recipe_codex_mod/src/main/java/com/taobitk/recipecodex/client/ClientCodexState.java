package com.taobitk.recipecodex.client;

import com.taobitk.recipecodex.CodexEntry;
import com.taobitk.recipecodex.jei.CodexJeiPlugin;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

public class ClientCodexState {
    private static Set<String> UNLOCKED_STAGES = new HashSet<>();

    public static void updateStages(Set<String> stages) {
        UNLOCKED_STAGES = (stages == null) ? new HashSet<>() : new HashSet<>(stages);
        try {
            CodexJeiPlugin.syncHiddenItems();
        } catch (Throwable ignored) {}
    }

    public static Set<String> getStages() {
        return Collections.unmodifiableSet(UNLOCKED_STAGES);
    }

    public static boolean isUnlocked(CodexEntry entry) {
        if (entry == null || !entry.requiresStage()) return true;
        return UNLOCKED_STAGES.contains(entry.stage);
    }
}
