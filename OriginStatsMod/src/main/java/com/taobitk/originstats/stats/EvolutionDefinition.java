package com.taobitk.originstats.stats;

import java.util.List;

public class EvolutionDefinition {
    private String baseClass;
    private String targetClass;
    private String name;
    private String description;
    private String icon;
    private boolean comingSoon;
    private List<String> requiredStatsMaxed;
    private List<ItemRequirement> requiredItems;
    private List<String> rewardSkills;
    private List<String> rewardCommands;
    private List<String> unlockedStats;
    private List<PassiveEffect> passiveEffects;
    private List<ExtraAttribute> extraAttributes;

    public static class ItemRequirement {
        private String item;
        private int count;

        public String getItem() { return item; }
        public int getCount() { return count; }
    }

    public static class PassiveEffect {
        private String effect;
        private int amplifier;
        private boolean ambient;
        private boolean visible;
        private boolean showIcon = true;

        public String getEffect() { return effect; }
        public int getAmplifier() { return amplifier; }
        public boolean isAmbient() { return ambient; }
        public boolean isVisible() { return visible; }
        public boolean isShowIcon() { return showIcon; }
    }

    public static class ExtraAttribute {
        private String attribute;
        private double amount;
        private String operation = "ADDITION";

        public String getAttribute() { return attribute; }
        public double getAmount() { return amount; }
        public String getOperation() { return operation; }

        public net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation getParsedOperation() {
            if ("MULTIPLY_BASE".equalsIgnoreCase(operation)) return net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.MULTIPLY_BASE;
            if ("MULTIPLY_TOTAL".equalsIgnoreCase(operation)) return net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.MULTIPLY_TOTAL;
            return net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADDITION;
        }
    }

    public String getBaseClass() { return baseClass; }
    public String getTargetClass() { return targetClass; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public String getIcon() { return icon; }
    public boolean isComingSoon() { return comingSoon; }
    public List<String> getRequiredStatsMaxed() { return requiredStatsMaxed; }
    public List<ItemRequirement> getRequiredItems() { return requiredItems; }
    public List<String> getRewardSkills() { return rewardSkills; }
    public List<String> getRewardCommands() { return rewardCommands; }
    public List<String> getUnlockedStats() { return unlockedStats; }
    public List<PassiveEffect> getPassiveEffects() { return passiveEffects; }
    public List<ExtraAttribute> getExtraAttributes() { return extraAttributes; }
}
