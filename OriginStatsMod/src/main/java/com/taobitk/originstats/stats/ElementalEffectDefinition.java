package com.taobitk.originstats.stats;

public class ElementalEffectDefinition {
    private String id;
    private String name;
    private String colorHex;
    private String type; // "FIRE", "EFFECT", "LIGHTNING"
    private String potionId;
    private int durationSec;
    private int amplifier;
    private String particle;

    public String getId() { return id; }
    public String getName() { return name; }
    public String getColorHex() { return colorHex; }
    public String getType() { return type; }
    public String getPotionId() { return potionId; }
    public int getDurationSec() { return durationSec; }
    public int getAmplifier() { return amplifier; }
    public String getParticle() { return particle; }

    public int getColorInt() {
        if (colorHex == null || colorHex.isEmpty()) return 0xFFFFFF;
        try {
            String clean = colorHex.replace("#", "").replace("0x", "");
            return (int) Long.parseLong(clean, 16);
        } catch (Exception e) {
            return 0xFFFFFF;
        }
    }
}
