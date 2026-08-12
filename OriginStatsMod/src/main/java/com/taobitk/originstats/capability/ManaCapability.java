package com.taobitk.originstats.capability;

import net.minecraft.nbt.CompoundTag;

import java.util.HashMap;
import java.util.Map;

public class ManaCapability {
    private float currentMana = 100.0f;
    private float maxMana = 100.0f;
    private float manaRegenRate = 2.0f; // +2 Mana / sec

    private final Map<String, Integer> elementWeights = new HashMap<>();

    public ManaCapability() {
        // Trọng số mặc định ban đầu = 1
        elementWeights.put("fire", 1);
        elementWeights.put("wither", 1);
        elementWeights.put("slowness", 1);
    }

    public float getCurrentMana() { return currentMana; }
    public void setCurrentMana(float currentMana) {
        this.currentMana = Math.max(0.0f, Math.min(maxMana, currentMana));
    }

    public float getMaxMana() { return maxMana; }
    public void setMaxMana(float maxMana) { this.maxMana = maxMana; }

    public float getManaRegenRate() { return manaRegenRate; }
    public void setManaRegenRate(float manaRegenRate) { this.manaRegenRate = manaRegenRate; }

    public Map<String, Integer> getElementWeights() {
        return elementWeights;
    }

    public int getWeight(String elementId) {
        return elementWeights.getOrDefault(elementId.toLowerCase(), 0);
    }

    public void setWeight(String elementId, int weight) {
        elementWeights.put(elementId.toLowerCase(), Math.max(0, weight));
    }

    public boolean consumeMana(float amount) {
        if (currentMana >= amount) {
            currentMana -= amount;
            return true;
        }
        return false;
    }

    public void regen(float deltaSec) {
        if (currentMana < maxMana) {
            currentMana = Math.min(maxMana, currentMana + manaRegenRate * deltaSec);
        }
    }

    public void copyFrom(ManaCapability source) {
        this.currentMana = source.currentMana;
        this.maxMana = source.maxMana;
        this.manaRegenRate = source.manaRegenRate;
        this.elementWeights.clear();
        this.elementWeights.putAll(source.elementWeights);
    }

    public void saveNBTData(CompoundTag nbt) {
        nbt.putFloat("currentMana", currentMana);
        nbt.putFloat("maxMana", maxMana);
        nbt.putFloat("manaRegenRate", manaRegenRate);

        CompoundTag weightsNbt = new CompoundTag();
        for (Map.Entry<String, Integer> entry : elementWeights.entrySet()) {
            weightsNbt.putInt(entry.getKey(), entry.getValue());
        }
        nbt.put("elementWeights", weightsNbt);
    }

    public void loadNBTData(CompoundTag nbt) {
        if (nbt.contains("currentMana")) currentMana = nbt.getFloat("currentMana");
        if (nbt.contains("maxMana")) maxMana = nbt.getFloat("maxMana");
        if (nbt.contains("manaRegenRate")) manaRegenRate = nbt.getFloat("manaRegenRate");

        if (nbt.contains("elementWeights")) {
            CompoundTag weightsNbt = nbt.getCompound("elementWeights");
            elementWeights.clear();
            for (String key : weightsNbt.getAllKeys()) {
                elementWeights.put(key, weightsNbt.getInt(key));
            }
        }
    }
}
