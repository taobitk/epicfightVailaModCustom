package com.taobitk.originstats.stats;

import java.util.List;

public class QuestDefinition {
    private String id;
    private String name;
    private String description;
    private String type; // "SUBMIT_ITEM" or "KILL_MOB"
    private String item; // e.g. "minecraft:copper_ingot"
    private String targetMob; // e.g. "minecraft:zombie"
    private int requiredAmount;
    private int rewardPoints;
    private List<String> allowedClasses;

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public String getType() {
        return type;
    }

    public String getItem() {
        return item != null ? item : "";
    }

    public String getTargetMob() {
        return targetMob != null ? targetMob : "";
    }

    public int getRequiredAmount() {
        return requiredAmount;
    }

    public int getRewardPoints() {
        return rewardPoints;
    }

    public List<String> getAllowedClasses() {
        return allowedClasses;
    }

    public boolean isAllowedForClass(String activeClass) {
        if (allowedClasses == null || allowedClasses.isEmpty())
            return activeClass == null || (!activeClass.toLowerCase().contains("lord") && !activeClass.toLowerCase().startsWith("tier2_"));
        if (allowedClasses.contains("all")) {
            if (activeClass != null) {
                String lower = activeClass.toLowerCase();
                // Nhiệm vụ "CHUNG CHO TẤT CẢ CLASS" ('all') chỉ áp dụng cho TIER 1
                if (lower.startsWith("tier2_") || lower.contains("lord")) {
                    return false;
                }
            }
            return true;
        }
        return allowedClasses.stream().anyMatch(c -> c.equalsIgnoreCase(activeClass));
    }
}
