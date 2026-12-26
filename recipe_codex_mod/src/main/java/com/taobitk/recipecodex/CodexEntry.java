package com.taobitk.recipecodex;

public class CodexEntry {
    public String id;
    public String tab;
    public String stage;
    public String source;
    public double an;
    public double imp;
    public int ms;
    public String note;

    public boolean requiresStage() {
        return stage != null && !stage.isEmpty();
    }
}
