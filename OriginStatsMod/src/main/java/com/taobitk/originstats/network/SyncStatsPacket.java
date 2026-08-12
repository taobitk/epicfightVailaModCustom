package com.taobitk.originstats.network;

import com.taobitk.originstats.capability.PlayerStatsCapability;
import com.taobitk.originstats.stats.StatConfigLoader;
import com.taobitk.originstats.stats.StatDefinition;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

public class SyncStatsPacket {
    private final String statsJson;
    private final Map<String, Integer> levels;
    private final int statPoints;
    private final String originClass;
    private final String evolvedClass;

    private final int summonerTeleportDist;
    private final int summonerFollowMode;
    private final int summonerCombatStance;

    private final int summonerZombieCount;
    private final int summonerSkeletonCount;
    private final int summonerWitherSkeletonCount;
    private final int summonerPiglinBruteCount;
    private final int summonerSelectedArmor;
    private final int summonerSelectedMainhand;
    private final int summonerSelectedOffhand;

    private final String activeSkill1;
    private final String activeSkill2;
    private final int unlockedPassiveSlots;
    private final String passiveSkill1;
    private final String passiveSkill2;
    private final String passiveSkill3;

    private final String quest1Id;
    private final int quest1Progress;
    private final boolean quest1Completed;
    private final String quest2Id;
    private final int quest2Progress;
    private final boolean quest2Completed;
    private final String quest3Id;
    private final int quest3Progress;
    private final boolean quest3Completed;
    private final int questPointsEarned;

    public SyncStatsPacket(PlayerStatsCapability cap, String originClass) {
        String json = StatConfigLoader.toJson(StatConfigLoader.getAllStats());
        this.statsJson = json != null ? json : "[]";
        this.levels = (cap != null && cap.getAllLevels() != null) ? cap.getAllLevels() : new HashMap<>();
        this.statPoints = cap != null ? cap.getStatPoints() : 0;
        this.originClass = originClass != null ? originClass : "";
        this.evolvedClass = (cap != null && cap.getEvolvedClass() != null) ? cap.getEvolvedClass() : "";
        this.summonerTeleportDist = cap != null ? cap.getSummonerTeleportDist() : 15;
        this.summonerFollowMode = cap != null ? cap.getSummonerFollowMode() : 0;
        this.summonerCombatStance = cap != null ? cap.getSummonerCombatStance() : 1;

        this.summonerZombieCount = cap != null ? cap.getSummonerZombieCount() : 1;
        this.summonerSkeletonCount = cap != null ? cap.getSummonerSkeletonCount() : 0;
        this.summonerWitherSkeletonCount = cap != null ? cap.getSummonerWitherSkeletonCount() : 0;
        this.summonerPiglinBruteCount = cap != null ? cap.getSummonerPiglinBruteCount() : 0;
        this.summonerSelectedArmor = cap != null ? cap.getSummonerSelectedArmor() : 0;
        this.summonerSelectedMainhand = cap != null ? cap.getSummonerSelectedMainhand() : 0;
        this.summonerSelectedOffhand = cap != null ? cap.getSummonerSelectedOffhand() : 0;

        this.activeSkill1 = (cap != null && cap.getActiveSkill1() != null) ? cap.getActiveSkill1() : "fire";
        this.activeSkill2 = (cap != null && cap.getActiveSkill2() != null) ? cap.getActiveSkill2() : "frost";
        this.unlockedPassiveSlots = cap != null ? cap.getUnlockedPassiveSlots() : 1;
        this.passiveSkill1 = (cap != null && cap.getPassiveSkill1() != null) ? cap.getPassiveSkill1() : "fire";
        this.passiveSkill2 = (cap != null && cap.getPassiveSkill2() != null) ? cap.getPassiveSkill2() : "";
        this.passiveSkill3 = (cap != null && cap.getPassiveSkill3() != null) ? cap.getPassiveSkill3() : "";

        this.quest1Id = (cap != null && cap.getQuest1Id() != null) ? cap.getQuest1Id() : "";
        this.quest1Progress = cap != null ? cap.getQuest1Progress() : 0;
        this.quest1Completed = cap != null && cap.isQuest1Completed();

        this.quest2Id = (cap != null && cap.getQuest2Id() != null) ? cap.getQuest2Id() : "";
        this.quest2Progress = cap != null ? cap.getQuest2Progress() : 0;
        this.quest2Completed = cap != null && cap.isQuest2Completed();

        this.quest3Id = (cap != null && cap.getQuest3Id() != null) ? cap.getQuest3Id() : "";
        this.quest3Progress = cap != null ? cap.getQuest3Progress() : 0;
        this.quest3Completed = cap != null && cap.isQuest3Completed();

        this.questPointsEarned = cap != null ? cap.getQuestPointsEarned() : 0;
    }

    public SyncStatsPacket(FriendlyByteBuf buf) {
        this.statsJson = buf.readUtf(32767);
        this.statPoints = buf.readInt();
        this.originClass = buf.readUtf(256);
        this.evolvedClass = buf.readUtf(256);
        this.summonerTeleportDist = buf.readInt();
        this.summonerFollowMode = buf.readInt();
        this.summonerCombatStance = buf.readInt();

        this.summonerZombieCount = buf.readInt();
        this.summonerSkeletonCount = buf.readInt();
        this.summonerWitherSkeletonCount = buf.readInt();
        this.summonerPiglinBruteCount = buf.readInt();
        this.summonerSelectedArmor = buf.readInt();
        this.summonerSelectedMainhand = buf.readInt();
        this.summonerSelectedOffhand = buf.readInt();

        this.activeSkill1 = buf.readUtf(256);
        this.activeSkill2 = buf.readUtf(256);
        this.unlockedPassiveSlots = buf.readInt();
        this.passiveSkill1 = buf.readUtf(256);
        this.passiveSkill2 = buf.readUtf(256);
        this.passiveSkill3 = buf.readUtf(256);

        this.quest1Id = buf.readUtf(256);
        this.quest1Progress = buf.readInt();
        this.quest1Completed = buf.readBoolean();

        this.quest2Id = buf.readUtf(256);
        this.quest2Progress = buf.readInt();
        this.quest2Completed = buf.readBoolean();

        this.quest3Id = buf.readUtf(256);
        this.quest3Progress = buf.readInt();
        this.quest3Completed = buf.readBoolean();

        this.questPointsEarned = buf.readInt();

        CompoundTag tag = buf.readNbt();
        this.levels = new HashMap<>();
        if (tag != null) {
            for (String key : tag.getAllKeys()) {
                this.levels.put(key, tag.getInt(key));
            }
        }
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeUtf(this.statsJson != null ? this.statsJson : "[]", 32767);
        buf.writeInt(this.statPoints);
        buf.writeUtf(this.originClass != null ? this.originClass : "", 256);
        buf.writeUtf(this.evolvedClass != null ? this.evolvedClass : "", 256);
        buf.writeInt(this.summonerTeleportDist);
        buf.writeInt(this.summonerFollowMode);
        buf.writeInt(this.summonerCombatStance);

        buf.writeInt(this.summonerZombieCount);
        buf.writeInt(this.summonerSkeletonCount);
        buf.writeInt(this.summonerWitherSkeletonCount);
        buf.writeInt(this.summonerPiglinBruteCount);
        buf.writeInt(this.summonerSelectedArmor);
        buf.writeInt(this.summonerSelectedMainhand);
        buf.writeInt(this.summonerSelectedOffhand);

        buf.writeUtf(this.activeSkill1 != null ? this.activeSkill1 : "fire", 256);
        buf.writeUtf(this.activeSkill2 != null ? this.activeSkill2 : "frost", 256);
        buf.writeInt(this.unlockedPassiveSlots);
        buf.writeUtf(this.passiveSkill1 != null ? this.passiveSkill1 : "fire", 256);
        buf.writeUtf(this.passiveSkill2 != null ? this.passiveSkill2 : "", 256);
        buf.writeUtf(this.passiveSkill3 != null ? this.passiveSkill3 : "", 256);

        buf.writeUtf(this.quest1Id != null ? this.quest1Id : "", 256);
        buf.writeInt(this.quest1Progress);
        buf.writeBoolean(this.quest1Completed);

        buf.writeUtf(this.quest2Id != null ? this.quest2Id : "", 256);
        buf.writeInt(this.quest2Progress);
        buf.writeBoolean(this.quest2Completed);

        buf.writeUtf(this.quest3Id != null ? this.quest3Id : "", 256);
        buf.writeInt(this.quest3Progress);
        buf.writeBoolean(this.quest3Completed);

        buf.writeInt(this.questPointsEarned);

        CompoundTag tag = new CompoundTag();
        if (levels != null) {
            for (Map.Entry<String, Integer> entry : levels.entrySet()) {
                if (entry != null && entry.getKey() != null && entry.getValue() != null) {
                    tag.putInt(entry.getKey(), entry.getValue());
                }
            }
        }
        buf.writeNbt(tag);
    }

    public static void handle(SyncStatsPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
                List<StatDefinition> stats = StatConfigLoader.fromJson(msg.statsJson);
                if (stats != null) {
                    StatConfigLoader.setStatsFromServer(stats);
                }
                ClientStatsCache.updateClientData(msg.levels, msg.statPoints, msg.originClass, msg.evolvedClass,
                        msg.summonerTeleportDist, msg.summonerFollowMode, msg.summonerCombatStance,
                        msg.summonerZombieCount, msg.summonerSkeletonCount, msg.summonerWitherSkeletonCount, msg.summonerPiglinBruteCount,
                        msg.summonerSelectedArmor, msg.summonerSelectedMainhand, msg.summonerSelectedOffhand,
                        msg.activeSkill1, msg.activeSkill2, msg.unlockedPassiveSlots, msg.passiveSkill1, msg.passiveSkill2, msg.passiveSkill3,
                        msg.quest1Id, msg.quest1Progress, msg.quest1Completed,
                        msg.quest2Id, msg.quest2Progress, msg.quest2Completed,
                        msg.quest3Id, msg.quest3Progress, msg.quest3Completed,
                        msg.questPointsEarned);
            });
        });
        ctx.setPacketHandled(true);
    }

    public static class ClientStatsCache {
        private static final Map<String, Integer> CLIENT_LEVELS = new HashMap<>();
        private static int clientStatPoints = 0;
        private static String clientOriginClass = "warrior";
        private static String clientEvolvedClass = "";

        private static int summonerTeleportDist = 15;
        private static int summonerFollowMode = 0;
        private static int summonerCombatStance = 1;

        private static int summonerZombieCount = 1;
        private static int summonerSkeletonCount = 0;
        private static int summonerWitherSkeletonCount = 0;
        private static int summonerPiglinBruteCount = 0;
        private static int summonerSelectedArmor = 0;
        private static int summonerSelectedMainhand = 0;
        private static int summonerSelectedOffhand = 0;

        private static String activeSkill1 = "fire";
        private static String activeSkill2 = "frost";
        private static int unlockedPassiveSlots = 1;
        private static String passiveSkill1 = "fire";
        private static String passiveSkill2 = "";
        private static String passiveSkill3 = "";

        private static String quest1Id = "";
        private static int quest1Progress = 0;
        private static boolean quest1Completed = false;

        private static String quest2Id = "";
        private static int quest2Progress = 0;
        private static boolean quest2Completed = false;

        private static String quest3Id = "";
        private static int quest3Progress = 0;
        private static boolean quest3Completed = false;

        private static int questPointsEarned = 0;

        public static void updateClientData(Map<String, Integer> map, int points, String originClass,
                String evolvedClass, int dist, int mode, int stance,
                int zCnt, int skCnt, int wCnt, int pCnt, int armor, int mh, int oh,
                String act1, String act2, int passiveSlots, String pass1, String pass2, String pass3,
                String q1Id, int q1Prog, boolean q1Comp,
                String q2Id, int q2Prog, boolean q2Comp,
                String q3Id, int q3Prog, boolean q3Comp,
                int qPts) {
            CLIENT_LEVELS.clear();
            if (map != null) {
                CLIENT_LEVELS.putAll(map);
            }
            clientStatPoints = points;
            if (originClass != null && !originClass.isEmpty()) {
                clientOriginClass = originClass;
            }
            clientEvolvedClass = evolvedClass != null ? evolvedClass : "";
            summonerTeleportDist = dist;
            summonerFollowMode = mode;
            summonerCombatStance = stance;

            summonerZombieCount = zCnt;
            summonerSkeletonCount = skCnt;
            summonerWitherSkeletonCount = wCnt;
            summonerPiglinBruteCount = pCnt;
            summonerSelectedArmor = armor;
            summonerSelectedMainhand = mh;
            summonerSelectedOffhand = oh;

            activeSkill1 = act1 != null ? act1 : "fire";
            activeSkill2 = act2 != null ? act2 : "frost";
            unlockedPassiveSlots = Math.max(1, Math.min(3, passiveSlots));
            passiveSkill1 = pass1 != null ? pass1 : "fire";
            passiveSkill2 = pass2 != null ? pass2 : "";
            passiveSkill3 = pass3 != null ? pass3 : "";

            quest1Id = q1Id != null ? q1Id : "";
            quest1Progress = q1Prog;
            quest1Completed = q1Comp;

            quest2Id = q2Id != null ? q2Id : "";
            quest2Progress = q2Prog;
            quest2Completed = q2Comp;

            quest3Id = q3Id != null ? q3Id : "";
            quest3Progress = q3Prog;
            quest3Completed = q3Comp;

            questPointsEarned = qPts;
        }

        public static String getQuest1Id() { return quest1Id; }
        public static int getQuest1Progress() { return quest1Progress; }
        public static boolean isQuest1Completed() { return quest1Completed; }

        public static String getQuest2Id() { return quest2Id; }
        public static int getQuest2Progress() { return quest2Progress; }
        public static boolean isQuest2Completed() { return quest2Completed; }

        public static String getQuest3Id() { return quest3Id; }
        public static int getQuest3Progress() { return quest3Progress; }
        public static boolean isQuest3Completed() { return quest3Completed; }

        public static int getQuestPointsEarned() { return questPointsEarned; }

        public static String getActiveSkill1() { return activeSkill1; }
        public static String getActiveSkill2() { return activeSkill2; }
        public static int getUnlockedPassiveSlots() { return unlockedPassiveSlots; }
        public static String getPassiveSkill1() { return passiveSkill1; }
        public static String getPassiveSkill2() { return passiveSkill2; }
        public static String getPassiveSkill3() { return passiveSkill3; }

        public static int getSummonerTeleportDist() { return summonerTeleportDist; }
        public static int getSummonerFollowMode() { return summonerFollowMode; }
        public static int getSummonerCombatStance() { return summonerCombatStance; }

        public static void setSummonerFollowMode(int mode) { summonerFollowMode = mode; }
        public static void setSummonerCombatStance(int stance) { summonerCombatStance = stance; }

        public static int getSummonerZombieCount() { return summonerZombieCount; }
        public static int getSummonerSkeletonCount() { return summonerSkeletonCount; }
        public static int getSummonerWitherSkeletonCount() { return summonerWitherSkeletonCount; }
        public static int getSummonerPiglinBruteCount() { return summonerPiglinBruteCount; }
        public static int getSummonerSelectedArmor() { return summonerSelectedArmor; }
        public static int getSummonerSelectedMainhand() { return summonerSelectedMainhand; }
        public static int getSummonerSelectedOffhand() { return summonerSelectedOffhand; }

        public static int getLevel(String statId) { return CLIENT_LEVELS.getOrDefault(statId, 0); }
        public static int getStatPoints() { return clientStatPoints; }
        public static String getOriginClass() { return clientOriginClass; }
        public static String getEvolvedClass() { return clientEvolvedClass; }

        public static String getEffectiveClass() {
            return (clientEvolvedClass != null && !clientEvolvedClass.isEmpty()) ? clientEvolvedClass : clientOriginClass;
        }

        public static Map<String, Integer> getAllLevels() { return CLIENT_LEVELS; }
    }
}
