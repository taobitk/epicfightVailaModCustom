package com.taobitk.originstats.stats;

import net.minecraft.world.entity.ai.attributes.AttributeModifier;

import java.util.List;

public class StatDefinition {
    private String id;
    private String name;
    private String attribute;
    private double amountPerLevel;
    private String operation;
    private int costPerLevel;
    private int maxLevel;
    private String icon;
    private List<String> allowedClasses;
    private List<String> rewardSkills;
    private List<String> rewardCommands;
    private List<ExtraAttribute> extraAttributes;
    private List<PassiveEffect> passiveEffects;

    public static class ExtraAttribute {
        private String attribute;
        private double amountPerLevel;
        private String operation;

        public String getAttribute() { return attribute; }
        public double getAmountPerLevel() { return amountPerLevel; }
        public String getOperation() { return operation; }

        public AttributeModifier.Operation getParsedOperation() {
            if ("MULTIPLY_BASE".equalsIgnoreCase(operation)) {
                return AttributeModifier.Operation.MULTIPLY_BASE;
            } else if ("MULTIPLY_TOTAL".equalsIgnoreCase(operation)) {
                return AttributeModifier.Operation.MULTIPLY_TOTAL;
            }
            return AttributeModifier.Operation.ADDITION;
        }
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

    public StatDefinition() {}

    public StatDefinition(String id, String name, String attribute, double amountPerLevel, String operation, int costPerLevel, int maxLevel, String icon) {
        this(id, name, attribute, amountPerLevel, operation, costPerLevel, maxLevel, icon, null);
    }

    public StatDefinition(String id, String name, String attribute, double amountPerLevel, String operation, int costPerLevel, int maxLevel, String icon, List<String> allowedClasses) {
        this.id = id;
        this.name = name;
        this.attribute = attribute;
        this.amountPerLevel = amountPerLevel;
        this.operation = operation;
        this.costPerLevel = costPerLevel;
        this.maxLevel = maxLevel;
        this.icon = icon;
        this.allowedClasses = allowedClasses;
    }

    public String getId() { return id; }
    public String getName() { return name; }
    public String getAttribute() { return attribute; }
    public double getAmountPerLevel() { return amountPerLevel; }
    public String getOperation() { return operation; }
    public int getCostPerLevel() { return costPerLevel; }
    public int getMaxLevel() { return maxLevel; }
    public String getIcon() { return icon; }
    public List<String> getAllowedClasses() { return allowedClasses; }
    public List<String> getRewardSkills() { return rewardSkills; }
    public List<String> getRewardCommands() { return rewardCommands; }
    public List<ExtraAttribute> getExtraAttributes() { return extraAttributes; }
    public List<PassiveEffect> getPassiveEffects() { return passiveEffects; }

    public boolean isAllowedForClass(String currentClass) {
        if (allowedClasses == null || allowedClasses.isEmpty()) {
            return true;
        }
        if (currentClass == null || currentClass.isEmpty()) {
            return true;
        }
        for (String c : allowedClasses) {
            if (c.equalsIgnoreCase(currentClass) || c.equalsIgnoreCase("all") || c.equals("*")) {
                return true;
            }
            if (currentClass.toLowerCase().startsWith("tier2_") && currentClass.toLowerCase().contains(c.toLowerCase())) {
                return true;
            }
        }
        return false;
    }

    public AttributeModifier.Operation getParsedOperation() {
        if ("MULTIPLY_BASE".equalsIgnoreCase(operation)) {
            return AttributeModifier.Operation.MULTIPLY_BASE;
        } else if ("MULTIPLY_TOTAL".equalsIgnoreCase(operation)) {
            return AttributeModifier.Operation.MULTIPLY_TOTAL;
        }
        return AttributeModifier.Operation.ADDITION;
    }
}
