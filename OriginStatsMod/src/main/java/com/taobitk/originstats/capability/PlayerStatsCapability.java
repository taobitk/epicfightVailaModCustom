package com.taobitk.originstats.capability;

import com.taobitk.originstats.OriginStatsMod;
import com.taobitk.originstats.stats.EvolutionConfigLoader;
import com.taobitk.originstats.stats.EvolutionDefinition;
import com.taobitk.originstats.stats.StatConfigLoader;
import com.taobitk.originstats.stats.StatDefinition;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraftforge.registries.ForgeRegistries;

import java.nio.charset.StandardCharsets;
import java.util.*;

public class PlayerStatsCapability {
    private final Map<String, Integer> statLevels = new HashMap<>();
    private int statPoints = 0;
    private String evolvedClass = "";

    // Cài đặt Triệu Hồi Ma Vương
    private int summonerTeleportDist = 15; // 8m - 35m
    private int summonerFollowMode = 0; // 0 = Follow, 1 = Stay
    private int summonerCombatStance = 1; // 0 = Aggressive, 1 = Defensive, 2 = Passive

    private int summonerZombieCount = 1;
    private int summonerSkeletonCount = 0;
    private int summonerWitherSkeletonCount = 0;
    private int summonerPiglinBruteCount = 0;

    private int summonerSelectedArmor = 0; // 0 = None, 1 = Iron, 2 = Gold, 3 = Diamond, 4 = Netherite
    private int summonerSelectedMainhand = 0; // 0 = Bare, 1 = Iron, 2 = Diamond, 3 = Star
    private int summonerSelectedOffhand = 0; // 0 = None, 1 = Shield, 2 = TNT

    public int getSummonerZombieCount() {
        return summonerZombieCount;
    }

    public void setSummonerZombieCount(int count) {
        this.summonerZombieCount = Math.max(0, count);
    }

    public int getSummonerSkeletonCount() {
        return summonerSkeletonCount;
    }

    public void setSummonerSkeletonCount(int count) {
        this.summonerSkeletonCount = Math.max(0, count);
    }

    public int getSummonerWitherSkeletonCount() {
        return summonerWitherSkeletonCount;
    }

    public void setSummonerWitherSkeletonCount(int count) {
        this.summonerWitherSkeletonCount = Math.max(0, count);
    }

    public int getSummonerPiglinBruteCount() {
        return summonerPiglinBruteCount;
    }

    public void setSummonerPiglinBruteCount(int count) {
        this.summonerPiglinBruteCount = Math.max(0, count);
    }

    public int getSummonerSelectedArmor() {
        return summonerSelectedArmor;
    }

    public void setSummonerSelectedArmor(int armor) {
        this.summonerSelectedArmor = Math.max(0, Math.min(4, armor));
    }

    public int getSummonerSelectedMainhand() {
        return summonerSelectedMainhand;
    }

    public void setSummonerSelectedMainhand(int mh) {
        this.summonerSelectedMainhand = Math.max(0, Math.min(3, mh));
    }

    public int getSummonerSelectedOffhand() {
        return summonerSelectedOffhand;
    }

    public void setSummonerSelectedOffhand(int oh) {
        this.summonerSelectedOffhand = Math.max(0, Math.min(2, oh));
    }

    // Cài đặt 2 Slot Chiêu Chủ Động cho Sát Thủ Ma Thuật
    private String activeSkill1 = "fire";
    private String activeSkill2 = "frost";

    // Cài đặt Passive Slots (Mặc định 1 slot, tối đa 3 slot)
    private int unlockedPassiveSlots = 1;
    private String passiveSkill1 = "fire";
    private String passiveSkill2 = "";
    private String passiveSkill3 = "";

    // --- Quest System Data (3 Active Quests) ---
    private String quest1Id = "";
    private int quest1Progress = 0;
    private boolean quest1Completed = false;

    private String quest2Id = "";
    private int quest2Progress = 0;
    private boolean quest2Completed = false;

    private String quest3Id = "";
    private int quest3Progress = 0;
    private boolean quest3Completed = false;

    private int questPointsEarned = 0;

    public String getQuest1Id() {
        return quest1Id == null ? "" : quest1Id;
    }

    public void setQuest1Id(String id) {
        this.quest1Id = id;
    }

    public int getQuest1Progress() {
        return quest1Progress;
    }

    public void setQuest1Progress(int p) {
        this.quest1Progress = Math.max(0, p);
    }

    public boolean isQuest1Completed() {
        return quest1Completed;
    }

    public void setQuest1Completed(boolean c) {
        this.quest1Completed = c;
    }

    public String getQuest2Id() {
        return quest2Id == null ? "" : quest2Id;
    }

    public void setQuest2Id(String id) {
        this.quest2Id = id;
    }

    public int getQuest2Progress() {
        return quest2Progress;
    }

    public void setQuest2Progress(int p) {
        this.quest2Progress = Math.max(0, p);
    }

    public boolean isQuest2Completed() {
        return quest2Completed;
    }

    public void setQuest2Completed(boolean c) {
        this.quest2Completed = c;
    }

    public String getQuest3Id() {
        return quest3Id == null ? "" : quest3Id;
    }

    public void setQuest3Id(String id) {
        this.quest3Id = id;
    }

    public int getQuest3Progress() {
        return quest3Progress;
    }

    public void setQuest3Progress(int p) {
        this.quest3Progress = Math.max(0, p);
    }

    public boolean isQuest3Completed() {
        return quest3Completed;
    }

    public void setQuest3Completed(boolean c) {
        this.quest3Completed = c;
    }

    public int getQuestPointsEarned() {
        return questPointsEarned;
    }

    public void setQuestPointsEarned(int pts) {
        this.questPointsEarned = Math.max(0, pts);
    }

    public int getMaxQuestPointsForClass(String activeClass) {
        return Integer.MAX_VALUE;
    }

    public void rollNewQuests(String activeClass) {

        List<com.taobitk.originstats.stats.QuestDefinition> pool = com.taobitk.originstats.stats.QuestConfigLoader
                .getQuestsForClass(activeClass);
        if (pool == null || pool.isEmpty()) {
            pool = com.taobitk.originstats.stats.QuestConfigLoader.getAllQuests();
        }
        List<com.taobitk.originstats.stats.QuestDefinition> list = new ArrayList<>(pool);
        Collections.shuffle(list);

        if (list.size() >= 1) {
            this.quest1Id = list.get(0).getId();
            this.quest1Progress = 0;
            this.quest1Completed = false;
        } else {
            this.quest1Id = "";
            this.quest1Progress = 0;
            this.quest1Completed = false;
        }

        if (list.size() >= 2) {
            this.quest2Id = list.get(1).getId();
            this.quest2Progress = 0;
            this.quest2Completed = false;
        } else {
            this.quest2Id = "";
            this.quest2Progress = 0;
            this.quest2Completed = false;
        }

        if (list.size() >= 3) {
            this.quest3Id = list.get(2).getId();
            this.quest3Progress = 0;
            this.quest3Completed = false;
        } else {
            this.quest3Id = "";
            this.quest3Progress = 0;
            this.quest3Completed = false;
        }
    }

    public void checkAutoResetQuests(String activeClass) {
        if (quest1Completed && quest2Completed && quest3Completed) {
            rollNewQuests(activeClass);
        }
    }

    public boolean hasValidQuestsForClass(String activeClass) {
        if (activeClass == null || activeClass.isEmpty())
            return true;
        if (!quest1Id.isEmpty()) {
            var q = com.taobitk.originstats.stats.QuestConfigLoader.getQuestById(quest1Id);
            if (q != null && !q.isAllowedForClass(activeClass))
                return false;
        }
        if (!quest2Id.isEmpty()) {
            var q = com.taobitk.originstats.stats.QuestConfigLoader.getQuestById(quest2Id);
            if (q != null && !q.isAllowedForClass(activeClass))
                return false;
        }
        if (!quest3Id.isEmpty()) {
            var q = com.taobitk.originstats.stats.QuestConfigLoader.getQuestById(quest3Id);
            if (q != null && !q.isAllowedForClass(activeClass))
                return false;
        }
        return true;
    }

    public int getUnlockedPassiveSlots() {
        return Math.max(1, Math.min(3, unlockedPassiveSlots));
    }

    public void setUnlockedPassiveSlots(int slots) {
        this.unlockedPassiveSlots = Math.max(1, Math.min(3, slots));
    }

    public String getPassiveSkill1() {
        return passiveSkill1 == null ? "fire" : passiveSkill1;
    }

    public void setPassiveSkill1(String skill) {
        this.passiveSkill1 = skill;
    }

    public String getPassiveSkill2() {
        return passiveSkill2 == null ? "" : passiveSkill2;
    }

    public void setPassiveSkill2(String skill) {
        this.passiveSkill2 = skill;
    }

    public String getPassiveSkill3() {
        return passiveSkill3 == null ? "" : passiveSkill3;
    }

    public void setPassiveSkill3(String skill) {
        this.passiveSkill3 = skill;
    }

    public boolean isPassiveEquipped(String skillId) {
        if (skillId == null || skillId.isEmpty())
            return false;
        int slots = getUnlockedPassiveSlots();
        if (slots >= 1 && skillId.equalsIgnoreCase(passiveSkill1))
            return true;
        if (slots >= 2 && skillId.equalsIgnoreCase(passiveSkill2))
            return true;
        if (slots >= 3 && skillId.equalsIgnoreCase(passiveSkill3))
            return true;
        return false;
    }

    public String getActiveSkill1() {
        return activeSkill1 == null ? "fire" : activeSkill1;
    }

    public void setActiveSkill1(String skill) {
        this.activeSkill1 = skill;
    }

    public String getActiveSkill2() {
        return activeSkill2 == null ? "frost" : activeSkill2;
    }

    public void setActiveSkill2(String skill) {
        this.activeSkill2 = skill;
    }

    public int getSummonerTeleportDist() {
        return summonerTeleportDist;
    }

    public void setSummonerTeleportDist(int dist) {
        this.summonerTeleportDist = Math.max(8, Math.min(35, dist));
    }

    public int getSummonerFollowMode() {
        return summonerFollowMode;
    }

    public void setSummonerFollowMode(int mode) {
        this.summonerFollowMode = mode;
    }

    public int getSummonerCombatStance() {
        return summonerCombatStance;
    }

    public void setSummonerCombatStance(int stance) {
        this.summonerCombatStance = stance;
    }

    public String getEvolvedClass() {
        return evolvedClass == null ? "" : evolvedClass;
    }

    public void setEvolvedClass(String evolvedClass) {
        this.evolvedClass = evolvedClass;
    }

    public int getStatLevel(String statId) {
        return statLevels.getOrDefault(statId, 0);
    }

    public void clearStatLevels(ServerPlayer player) {
        statLevels.clear();
        applyModifiers(player);
    }

    public void setStatLevel(String statId, int level) {
        statLevels.put(statId, level);
    }

    public int getStatPoints() {
        return statPoints;
    }

    public void setStatPoints(int points) {
        this.statPoints = Math.max(0, points);
    }

    public void addStatPoints(int points) {
        this.statPoints = Math.max(0, this.statPoints + points);
    }

    public Map<String, Integer> getAllLevels() {
        return Collections.unmodifiableMap(statLevels);
    }

    public void setAllLevels(Map<String, Integer> map) {
        statLevels.clear();
        if (map != null) {
            statLevels.putAll(map);
        }
    }

    public void resetAllStats(ServerPlayer player) {
        int refundedPoints = 0;
        for (Map.Entry<String, Integer> entry : statLevels.entrySet()) {
            StatDefinition stat = StatConfigLoader.getStat(entry.getKey());
            if (stat != null) {
                refundedPoints += entry.getValue() * stat.getCostPerLevel();
            }
        }
        statLevels.clear();
        this.evolvedClass = "";
        addStatPoints(refundedPoints);
        applyModifiers(player);
    }

    public CompoundTag serializeNBT() {
        CompoundTag tag = new CompoundTag();
        CompoundTag levelsTag = new CompoundTag();
        for (Map.Entry<String, Integer> entry : statLevels.entrySet()) {
            levelsTag.putInt(entry.getKey(), entry.getValue());
        }
        tag.put("StatLevels", levelsTag);
        tag.putInt("StatPoints", statPoints);
        tag.putString("EvolvedClass", evolvedClass == null ? "" : evolvedClass);

        tag.putInt("SummonerTeleportDist", summonerTeleportDist);
        tag.putInt("SummonerFollowMode", summonerFollowMode);
        tag.putInt("SummonerCombatStance", summonerCombatStance);

        tag.putInt("SummonerZombieCount", summonerZombieCount);
        tag.putInt("SummonerSkeletonCount", summonerSkeletonCount);
        tag.putInt("SummonerWitherSkeletonCount", summonerWitherSkeletonCount);
        tag.putInt("SummonerPiglinBruteCount", summonerPiglinBruteCount);
        tag.putInt("SummonerSelectedArmor", summonerSelectedArmor);
        tag.putInt("SummonerSelectedMainhand", summonerSelectedMainhand);
        tag.putInt("SummonerSelectedOffhand", summonerSelectedOffhand);

        tag.putString("ActiveSkill1", activeSkill1 == null ? "fire" : activeSkill1);
        tag.putString("ActiveSkill2", activeSkill2 == null ? "frost" : activeSkill2);

        tag.putInt("UnlockedPassiveSlots", unlockedPassiveSlots);
        tag.putString("PassiveSkill1", passiveSkill1 == null ? "fire" : passiveSkill1);
        tag.putString("PassiveSkill2", passiveSkill2 == null ? "" : passiveSkill2);
        tag.putString("PassiveSkill3", passiveSkill3 == null ? "" : passiveSkill3);

        tag.putString("Quest1Id", quest1Id == null ? "" : quest1Id);
        tag.putInt("Quest1Progress", quest1Progress);
        tag.putBoolean("Quest1Completed", quest1Completed);

        tag.putString("Quest2Id", quest2Id == null ? "" : quest2Id);
        tag.putInt("Quest2Progress", quest2Progress);
        tag.putBoolean("Quest2Completed", quest2Completed);

        tag.putString("Quest3Id", quest3Id == null ? "" : quest3Id);
        tag.putInt("Quest3Progress", quest3Progress);
        tag.putBoolean("Quest3Completed", quest3Completed);

        tag.putInt("QuestPointsEarned", questPointsEarned);
        return tag;
    }

    public void deserializeNBT(CompoundTag nbt) {
        statLevels.clear();
        if (nbt.contains("StatLevels")) {
            CompoundTag levelsTag = nbt.getCompound("StatLevels");
            for (String key : levelsTag.getAllKeys()) {
                statLevels.put(key, levelsTag.getInt(key));
            }
        }
        this.statPoints = nbt.getInt("StatPoints");
        this.evolvedClass = nbt.getString("EvolvedClass");

        if (nbt.contains("SummonerTeleportDist"))
            this.summonerTeleportDist = nbt.getInt("SummonerTeleportDist");
        if (nbt.contains("SummonerFollowMode"))
            this.summonerFollowMode = nbt.getInt("SummonerFollowMode");
        if (nbt.contains("SummonerCombatStance"))
            this.summonerCombatStance = nbt.getInt("SummonerCombatStance");

        if (nbt.contains("SummonerZombieCount"))
            this.summonerZombieCount = nbt.getInt("SummonerZombieCount");
        if (nbt.contains("SummonerSkeletonCount"))
            this.summonerSkeletonCount = nbt.getInt("SummonerSkeletonCount");
        if (nbt.contains("SummonerWitherSkeletonCount"))
            this.summonerWitherSkeletonCount = nbt.getInt("SummonerWitherSkeletonCount");
        if (nbt.contains("SummonerPiglinBruteCount"))
            this.summonerPiglinBruteCount = nbt.getInt("SummonerPiglinBruteCount");
        if (nbt.contains("SummonerSelectedArmor"))
            this.summonerSelectedArmor = nbt.getInt("SummonerSelectedArmor");
        if (nbt.contains("SummonerSelectedMainhand"))
            this.summonerSelectedMainhand = nbt.getInt("SummonerSelectedMainhand");
        if (nbt.contains("SummonerSelectedOffhand"))
            this.summonerSelectedOffhand = nbt.getInt("SummonerSelectedOffhand");

        if (nbt.contains("ActiveSkill1"))
            this.activeSkill1 = nbt.getString("ActiveSkill1");
        if (nbt.contains("ActiveSkill2"))
            this.activeSkill2 = nbt.getString("ActiveSkill2");

        if (nbt.contains("UnlockedPassiveSlots"))
            this.unlockedPassiveSlots = nbt.getInt("UnlockedPassiveSlots");
        if (nbt.contains("PassiveSkill1"))
            this.passiveSkill1 = nbt.getString("PassiveSkill1");
        if (nbt.contains("PassiveSkill2"))
            this.passiveSkill2 = nbt.getString("PassiveSkill2");
        if (nbt.contains("PassiveSkill3"))
            this.passiveSkill3 = nbt.getString("PassiveSkill3");

        if (nbt.contains("Quest1Id"))
            this.quest1Id = nbt.getString("Quest1Id");
        if (nbt.contains("Quest1Progress"))
            this.quest1Progress = nbt.getInt("Quest1Progress");
        if (nbt.contains("Quest1Completed"))
            this.quest1Completed = nbt.getBoolean("Quest1Completed");

        if (nbt.contains("Quest2Id"))
            this.quest2Id = nbt.getString("Quest2Id");
        if (nbt.contains("Quest2Progress"))
            this.quest2Progress = nbt.getInt("Quest2Progress");
        if (nbt.contains("Quest2Completed"))
            this.quest2Completed = nbt.getBoolean("Quest2Completed");

        if (nbt.contains("Quest3Id"))
            this.quest3Id = nbt.getString("Quest3Id");
        if (nbt.contains("Quest3Progress"))
            this.quest3Progress = nbt.getInt("Quest3Progress");
        if (nbt.contains("Quest3Completed"))
            this.quest3Completed = nbt.getBoolean("Quest3Completed");

        if (nbt.contains("QuestPointsEarned"))
            this.questPointsEarned = nbt.getInt("QuestPointsEarned");
    }

    public void applyModifiers(ServerPlayer player) {
        applyClassBaseStamina(player);

        for (StatDefinition stat : StatConfigLoader.getAllStats()) {
            String statId = stat.getId().toLowerCase();
            // Bỏ qua chỉ số Đệ Lính và các nút Nâng Kỹ Năng Custom (có attribute là "none")
            if (statId.contains("pet_") || "none".equalsIgnoreCase(stat.getAttribute()) || stat.getAttribute() == null)
                continue;

            int level = getStatLevel(stat.getId());
            UUID uuid = UUID.nameUUIDFromBytes(("OriginStatsMod:" + stat.getId()).getBytes(StandardCharsets.UTF_8));

            ResourceLocation attrRl = new ResourceLocation(stat.getAttribute());
            Attribute attr = ForgeRegistries.ATTRIBUTES.getValue(attrRl);
            if (attr == null) {
                OriginStatsMod.LOGGER.warn("Attribute not found in registry: {}", stat.getAttribute());
                continue;
            }

            AttributeInstance instance = player.getAttribute(attr);
            if (instance != null) {
                instance.removeModifier(uuid);
                if (level > 0) {
                    double totalValue = level * stat.getAmountPerLevel();
                    AttributeModifier modifier = new AttributeModifier(
                            uuid,
                            "OriginStats " + stat.getName(),
                            totalValue,
                            stat.getParsedOperation());
                    instance.addPermanentModifier(modifier);
                }
            }

            // Tự động nâng đồng thời tất cả extraAttributes cấu hình trong stats.json
            if (stat.getExtraAttributes() != null) {
                int extraIdx = 0;
                for (StatDefinition.ExtraAttribute extra : stat.getExtraAttributes()) {
                    extraIdx++;
                    UUID extraUuid = UUID.nameUUIDFromBytes(
                            ("OriginStatsMod:" + stat.getId() + "_extra_" + extraIdx).getBytes(StandardCharsets.UTF_8));
                    ResourceLocation extraAttrRl = new ResourceLocation(extra.getAttribute());
                    Attribute extraAttr = ForgeRegistries.ATTRIBUTES.getValue(extraAttrRl);
                    if (extraAttr != null) {
                        AttributeInstance extraInst = player.getAttribute(extraAttr);
                        if (extraInst != null) {
                            extraInst.removeModifier(extraUuid);
                            if (level > 0) {
                                double extraVal = level * extra.getAmountPerLevel();
                                extraInst.addPermanentModifier(new AttributeModifier(
                                        extraUuid,
                                        "OriginStats Extra " + stat.getName(),
                                        extraVal,
                                        extra.getParsedOperation()));
                            }
                        }
                    }
                }
            }
        }

        // Tự động quét và cộng extraAttributes cấu hình từ Tiến Hóa trong
        // evolutions.json
        if (evolvedClass != null && !evolvedClass.isEmpty()) {
            EvolutionDefinition evo = EvolutionConfigLoader.getEvolution(evolvedClass);
            if (evo != null && evo.getExtraAttributes() != null) {
                int evoIdx = 0;
                for (EvolutionDefinition.ExtraAttribute extra : evo.getExtraAttributes()) {
                    evoIdx++;
                    UUID evoUuid = UUID.nameUUIDFromBytes(("OriginStatsMod:EvoExtra_" + evolvedClass + "_" + evoIdx)
                            .getBytes(StandardCharsets.UTF_8));
                    ResourceLocation attrRl = new ResourceLocation(extra.getAttribute());
                    Attribute attr = ForgeRegistries.ATTRIBUTES.getValue(attrRl);
                    if (attr != null) {
                        AttributeInstance inst = player.getAttribute(attr);
                        if (inst != null) {
                            inst.removeModifier(evoUuid);
                            inst.addPermanentModifier(new AttributeModifier(
                                    evoUuid,
                                    "OriginStats Evolution Extra " + evolvedClass,
                                    extra.getAmount(),
                                    extra.getParsedOperation()));
                        }
                    }
                }
            }
        }
    }

    private static void applyClassBaseStamina(ServerPlayer player) {
        String baseClass = OriginStatsMod.getPlayerOriginClass(player);
        UUID staminaUuid = UUID.nameUUIDFromBytes("OriginStatsMod:BaseClassStamina".getBytes(StandardCharsets.UTF_8));
        UUID regenUuid = UUID
                .nameUUIDFromBytes("OriginStatsMod:BaseClassStaminaRegen".getBytes(StandardCharsets.UTF_8));

        ResourceLocation staminarRl = new ResourceLocation("epicfight", "staminar");
        ResourceLocation regenRl = new ResourceLocation("epicfight", "stamina_regen");

        Attribute staminarAttr = ForgeRegistries.ATTRIBUTES.getValue(staminarRl);
        Attribute regenAttr = ForgeRegistries.ATTRIBUTES.getValue(regenRl);

        if (staminarAttr != null) {
            AttributeInstance inst = player.getAttribute(staminarAttr);
            if (inst != null) {
                inst.removeModifier(staminaUuid);
                double bonusStamina = 0.0;
                if ("warrior".equalsIgnoreCase(baseClass) || "archer".equalsIgnoreCase(baseClass)
                        || "lord".equalsIgnoreCase(baseClass)) {
                    bonusStamina = 5.0; // 15.0 + 5.0 = 20.0 Max Stamina
                }
                if (bonusStamina > 0) {
                    inst.addPermanentModifier(new AttributeModifier(staminaUuid, "OriginStats Base Class Stamina",
                            bonusStamina, AttributeModifier.Operation.ADDITION));
                }
            }
        }

        if (regenAttr != null) {
            AttributeInstance inst = player.getAttribute(regenAttr);
            if (inst != null) {
                inst.removeModifier(regenUuid);
                double bonusRegen = 0.0;
                if ("assassin".equalsIgnoreCase(baseClass)) {
                    bonusRegen = 0.8; // 1.0 + 0.8 = 1.8 Stamina Regen
                }
                if (bonusRegen > 0) {
                    inst.addPermanentModifier(new AttributeModifier(regenUuid, "OriginStats Base Class Stamina Regen",
                            bonusRegen, AttributeModifier.Operation.ADDITION));
                }
            }
        }
    }
}
