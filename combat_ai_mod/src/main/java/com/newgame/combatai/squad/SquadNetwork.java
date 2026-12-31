package com.newgame.combatai.squad;

import com.newgame.combatai.CombatAiMod;
import com.newgame.combatai.roster.OriginClassHelper;
import com.newgame.combatai.roster.SoldierContainerMenu;
import com.newgame.combatai.roster.SoldierRecord;
import com.newgame.combatai.roster.SquadConfigLoader;
import com.newgame.combatai.roster.SquadRosterManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * SimpleChannel networking for the per-player Squad Roster GUI, config sliders,
 * and client entityId sync (keeps 1.8x attack speed regardless of custom soldier name).
 */
public class SquadNetwork {
    private static final String PROTOCOL = "4";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(CombatAiMod.MOD_ID, "squad_gui"),
            () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals
    );

    public static void register() {
        int id = 0;
        CHANNEL.registerMessage(id++, C2SRequestOpenGui.class,
                C2SRequestOpenGui::encode, C2SRequestOpenGui::decode, C2SRequestOpenGui::handle);
        CHANNEL.registerMessage(id++, S2COpenRosterGui.class,
                S2COpenRosterGui::encode, S2COpenRosterGui::decode, S2COpenRosterGui::handle);
        CHANNEL.registerMessage(id++, C2SSaveSquadConfig.class,
                C2SSaveSquadConfig::encode, C2SSaveSquadConfig::decode, C2SSaveSquadConfig::handle);
        CHANNEL.registerMessage(id++, C2SRosterAction.class,
                C2SRosterAction::encode, C2SRosterAction::decode, C2SRosterAction::handle);
        CHANNEL.registerMessage(id++, S2CSyncAllyIds.class,
                S2CSyncAllyIds::encode, S2CSyncAllyIds::decode, S2CSyncAllyIds::handle);
        CHANNEL.registerMessage(id++, S2CSpawnAfterimage.class,
                S2CSpawnAfterimage::encode, S2CSpawnAfterimage::decode, S2CSpawnAfterimage::handle);
    }

    public static void sendAfterimage(ServerLevel level, int entityId, double x, double y, double z) {
        CHANNEL.send(
                PacketDistributor.NEAR.with(() -> new PacketDistributor.TargetPoint(x, y, z, 64.0, level.dimension())),
                new S2CSpawnAfterimage(entityId, x, y, z)
        );
    }

    public static class S2CSpawnAfterimage {
        public final int entityId;
        public final double x, y, z;

        public S2CSpawnAfterimage(int entityId, double x, double y, double z) {
            this.entityId = entityId;
            this.x = x;
            this.y = y;
            this.z = z;
        }

        public static void encode(S2CSpawnAfterimage m, FriendlyByteBuf buf) {
            buf.writeInt(m.entityId);
            buf.writeDouble(m.x);
            buf.writeDouble(m.y);
            buf.writeDouble(m.z);
        }

        public static S2CSpawnAfterimage decode(FriendlyByteBuf buf) {
            return new S2CSpawnAfterimage(buf.readInt(), buf.readDouble(), buf.readDouble(), buf.readDouble());
        }

        public static void handle(S2CSpawnAfterimage m, Supplier<NetworkEvent.Context> ctxSup) {
            NetworkEvent.Context ctx = ctxSup.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> SquadClientHooks.spawnAfterimage(m.entityId, m.x, m.y, m.z)));
            ctx.setPacketHandled(true);
        }
    }

    public static void syncAllyEntityIds(ServerPlayer player) {
        if (player == null) return;
        ServerLevel level = player.serverLevel();
        List<Mob> allies = level.getEntitiesOfClass(Mob.class,
                player.getBoundingBox().inflate(128.0),
                m -> m.isAlive() && m.getTags().contains(SquadCoordinator.TAG_ALLY));
        List<Integer> ids = new ArrayList<>(allies.size());
        List<Integer> style02Ids = new ArrayList<>();
        List<Integer> style03Ids = new ArrayList<>();
        java.util.Map<Integer, Integer> s3SpeedMap = new java.util.HashMap<>();
        java.util.Map<Integer, Integer> armorHideMap = new java.util.HashMap<>();
        for (Mob m : allies) {
            ids.add(m.getId());
            if (m.getTags().contains(SquadRosterManager.TAG_STYLE_02)) {
                style02Ids.add(m.getId());
            }
            if (m.getTags().contains(SquadRosterManager.TAG_STYLE_03)) {
                style03Ids.add(m.getId());
                if (m.getTags().contains(SquadRosterManager.TAG_S3_UNLOCKED)) {
                    s3SpeedMap.put(m.getId(), SquadRosterManager.getS3SpeedLv(m));
                }
            }
            int hideMask = SquadRosterManager.getArmorHideMask(m);
            if (hideMask != 0) {
                armorHideMap.put(m.getId(), hideMask);
            }
        }
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new S2CSyncAllyIds(ids, style02Ids, style03Ids, s3SpeedMap, armorHideMap));
    }

    public static void sendOpenSnapshot(ServerPlayer player) {
        if (player == null) return;
        SquadRosterManager.ensureStarterSoldiers(player);
        syncAllyEntityIds(player);
        List<SoldierRecord> roster = SquadRosterManager.loadRoster(player);
        SquadRosterManager.saveRoster(player, roster);
        int maxSoldiers = SquadRosterManager.getMaxSoldiers(player);
        SquadPlayerConfig cfg = SquadPlayerConfig.load(player);
        long nowSec = Instant.now().getEpochSecond();

        List<SoldierDTO> dtos = new ArrayList<>(roster.size());
        for (SoldierRecord r : roster) {
            float dispHp = r.hp;
            float dispMaxHp = (r.savedMaxHp > r.maxHp) ? r.savedMaxHp : r.maxHp;
            if (r.state == SoldierRecord.SoldierState.ACTIVE && r.entityUuid != null) {
                var e = player.serverLevel().getEntity(r.entityUuid);
                if (e instanceof Mob m && m.isAlive()) {
                    dispHp = m.getHealth();
                    dispMaxHp = m.getMaxHealth();
                }
            }
            dtos.add(new SoldierDTO(
                    r.id, r.name, r.role.name(), r.combatStyle.name(), r.targetScope.name(), r.state.name(),
                    dispHp, dispMaxHp, r.reviveSecondsLeft(nowSec),
                    r.armorTier, r.weaponTier, r.protLevel, r.sharpLevel,
                    r.totalCount(r.foods), r.totalCount(r.drinks), r.totalCount(r.splashes),
                    r.calcAttackDamage()
            ));
        }
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new S2COpenRosterGui(maxSoldiers, OriginClassHelper.getOrigin(player).name(), cfg.bodyguardRange, cfg.frontlineRange, dtos));
    }

    public static class SoldierDTO {
        public final UUID id;
        public final String name, role, combatStyle, targetScope, state;
        public final float hp, maxHp, damage;
        public final long reviveSecLeft;
        public final int armorTier, weaponTier, protLevel, sharpLevel;
        public final int foodCount, drinkCount, splashCount;

        public SoldierDTO(UUID id, String name, String role, String combatStyle, String targetScope, String state, float hp, float maxHp,
                          long reviveSecLeft, int armorTier, int weaponTier, int protLevel, int sharpLevel,
                          int foodCount, int drinkCount, int splashCount, float damage) {
            this.id = id; this.name = name; this.role = role; this.combatStyle = combatStyle;
            this.targetScope = targetScope; this.state = state;
            this.hp = hp; this.maxHp = maxHp; this.reviveSecLeft = reviveSecLeft;
            this.armorTier = armorTier; this.weaponTier = weaponTier;
            this.protLevel = protLevel; this.sharpLevel = sharpLevel;
            this.foodCount = foodCount; this.drinkCount = drinkCount; this.splashCount = splashCount;
            this.damage = damage;
        }
    }

    public static class C2SRequestOpenGui {
        public static void encode(C2SRequestOpenGui msg, FriendlyByteBuf buf) {}
        public static C2SRequestOpenGui decode(FriendlyByteBuf buf) { return new C2SRequestOpenGui(); }
        public static void handle(C2SRequestOpenGui msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> {
                ServerPlayer player = ctx.get().getSender();
                if (player != null) sendOpenSnapshot(player);
            });
            ctx.get().setPacketHandled(true);
        }
    }

    public static class S2COpenRosterGui {
        public final int maxSoldiers;
        public final String originClass;
        public final float bgRange, flRange;
        public final List<SoldierDTO> soldiers;

        public S2COpenRosterGui(int maxSoldiers, String originClass, float bgRange, float flRange, List<SoldierDTO> soldiers) {
            this.maxSoldiers = maxSoldiers; this.originClass = originClass != null ? originClass : "NONE";
            this.bgRange = bgRange; this.flRange = flRange; this.soldiers = soldiers;
        }

        public static void encode(S2COpenRosterGui m, FriendlyByteBuf buf) {
            buf.writeVarInt(m.maxSoldiers);
            buf.writeUtf(m.originClass, 8);
            buf.writeFloat(m.bgRange);
            buf.writeFloat(m.flRange);
            buf.writeVarInt(m.soldiers.size());
            for (SoldierDTO d : m.soldiers) {
                buf.writeUUID(d.id);
                buf.writeUtf(d.name, 32);
                buf.writeUtf(d.role, 16);
                buf.writeUtf(d.combatStyle, 16);
                buf.writeUtf(d.targetScope, 16);
                buf.writeUtf(d.state, 16);
                buf.writeFloat(d.hp);
                buf.writeFloat(d.maxHp);
                buf.writeVarLong(d.reviveSecLeft);
                buf.writeVarInt(d.armorTier);
                buf.writeVarInt(d.weaponTier);
                buf.writeVarInt(d.protLevel);
                buf.writeVarInt(d.sharpLevel);
                buf.writeVarInt(d.foodCount);
                buf.writeVarInt(d.drinkCount);
                buf.writeVarInt(d.splashCount);
                buf.writeFloat(d.damage);
            }
        }

        public static S2COpenRosterGui decode(FriendlyByteBuf buf) {
            int max = buf.readVarInt();
            String oc = buf.readUtf(8);
            float bg = buf.readFloat(), fl = buf.readFloat();
            int n = buf.readVarInt();
            List<SoldierDTO> list = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                list.add(new SoldierDTO(buf.readUUID(), buf.readUtf(32), buf.readUtf(16), buf.readUtf(16), buf.readUtf(16), buf.readUtf(16),
                        buf.readFloat(), buf.readFloat(), buf.readVarLong(),
                        buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                        buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readFloat()));
            }
            return new S2COpenRosterGui(max, oc, bg, fl, list);
        }

        public static void handle(S2COpenRosterGui msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    SquadClientHooks.openRosterScreen(msg.maxSoldiers, msg.originClass, msg.bgRange, msg.flRange, msg.soldiers)));
            ctx.get().setPacketHandled(true);
        }
    }

    public static class C2SSaveSquadConfig {
        public final int bodyguardCount;
        public final float bodyguardRange, frontlineRange;

        public C2SSaveSquadConfig(int bodyguardCount, float bodyguardRange, float frontlineRange) {
            this.bodyguardCount = bodyguardCount; this.bodyguardRange = bodyguardRange; this.frontlineRange = frontlineRange;
        }

        public static void encode(C2SSaveSquadConfig m, FriendlyByteBuf buf) {
            buf.writeVarInt(m.bodyguardCount); buf.writeFloat(m.bodyguardRange); buf.writeFloat(m.frontlineRange);
        }

        public static C2SSaveSquadConfig decode(FriendlyByteBuf buf) {
            return new C2SSaveSquadConfig(buf.readVarInt(), buf.readFloat(), buf.readFloat());
        }

        public static void handle(C2SSaveSquadConfig msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> {
                ServerPlayer player = ctx.get().getSender();
                if (player == null) return;
                SquadPlayerConfig.save(player, msg.bodyguardCount, msg.bodyguardRange, msg.frontlineRange);
                SquadPlayerConfig saved = SquadPlayerConfig.load(player);
                SquadCoordinator.invalidateOwnerRoles(player.getUUID());
                player.displayClientMessage(Component.literal(String.format(
                        "§a[Squad] Đã lưu tầm: §bHộ Vệ ≤%.0fb §7| §dTiền Tuyến ≤%.0fb",
                        saved.bodyguardRange, saved.frontlineRange)), true);
            });
            ctx.get().setPacketHandled(true);
        }
    }

    public static void openSoldierDetail(ServerPlayer player, UUID soldierId) {
        if (player == null || soldierId == null) return;
        syncAllyEntityIds(player);
        List<SoldierRecord> roster = SquadRosterManager.loadRoster(player);
        SoldierRecord r = SquadRosterManager.findById(roster, soldierId);
        if (r == null) {
            sendOpenSnapshot(player);
            return;
        }
        long nowSec = Instant.now().getEpochSecond();
        int entId = -1;
        float dispHp = r.hp;
        float dispMaxHp = r.maxHp;
        if (r.entityUuid != null) {
            var e = player.serverLevel().getEntity(r.entityUuid);
            if (e instanceof Mob m && m.isAlive()) {
                entId = m.getId();
                dispHp = m.getHealth();
                dispMaxHp = m.getMaxHealth();
            }
        }
        final int finalEntId = entId;
        final float finalHp = dispHp;
        final float finalMaxHp = dispMaxHp;
        final long reviveLeft = r.reviveSecondsLeft(nowSec);
        var chest = SoldierContainerMenu.buildContainerFromRecord(r);
        var gear = SoldierContainerMenu.buildGearFromRecord(r);
        final String originName = OriginClassHelper.getOrigin(player).name();
        final boolean testSwap = OriginClassHelper.isTestSwapEnabled(player);
        var skins = com.newgame.combatai.roster.SquadSkinHelper.listAvailableSkins();
        final String skinFile = r.skinFile != null ? r.skinFile : "";
        final int skinIdx = com.newgame.combatai.roster.SquadSkinHelper.indexOfSkin(skins, skinFile);
        final int skinCnt = skins.size();
        NetworkHooks.openScreen(player, new SimpleMenuProvider(
                (winId, inv, p) -> new SoldierContainerMenu(winId, inv, r.id, chest, gear, false,
                        r.name, r.role.name(), r.combatStyle.name(), r.targetScope.name(), r.state.name(), finalHp, finalMaxHp, r.calcAttackDamage(),
                        reviveLeft, r.armorTier, r.weaponTier, r.protLevel, r.sharpLevel, r.bonusHpLevels,
                        r.s2ParryLv,
                        r.s3Unlocked, r.s3StepLv, r.s3ParryLv, r.s3SpeedLv, finalEntId, originName, testSwap,
                        skinFile, skinIdx, skinCnt, r.armorHideMask & 0xF),
                Component.literal(r.name)
        ), buf -> SoldierContainerMenu.writeOpenData(buf, player, r));
    }

    public static class C2SRosterAction {
        public final String action; // RECRUIT, DEPLOY, RECALL, DEPLOY_ALL, RECALL_ALL, RENAME, SET_ROLE, UPGRADE, DEPOSIT
        public final UUID soldierId;
        public final String param;

        public C2SRosterAction(String action, UUID soldierId, String param) {
            this.action = action; this.soldierId = soldierId != null ? soldierId : new UUID(0, 0);
            this.param = param != null ? param : "";
        }

        public static void encode(C2SRosterAction m, FriendlyByteBuf buf) {
            buf.writeUtf(m.action, 24); buf.writeUUID(m.soldierId); buf.writeUtf(m.param, 48);
        }

        public static C2SRosterAction decode(FriendlyByteBuf buf) {
            return new C2SRosterAction(buf.readUtf(24), buf.readUUID(), buf.readUtf(48));
        }

        public static void handle(C2SRosterAction msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> {
                ServerPlayer p = ctx.get().getSender();
                if (p == null) return;
                boolean reopenDetail = false;
                switch (msg.action) {
                    case "OPEN_DETAIL" -> { openSoldierDetail(p, msg.soldierId); return; }
                    case "BACK_TO_ROSTER" -> { sendOpenSnapshot(p); return; }
                    case "UNLOCK_SLOT" -> {
                        String msgRes = SquadRosterManager.unlockSlot(p);
                        p.displayClientMessage(Component.literal(msgRes), true);
                    }
                    case "RECRUIT" -> {
                        p.displayClientMessage(Component.literal("§c[Squad] Hãy dùng Lệnh Bài Chiêu Mộ để thêm lính!"), true);
                    }
                    case "DEPLOY" -> {
                        SquadRosterManager.deploy(p, msg.soldierId);
                        reopenDetail = (p.containerMenu instanceof SoldierContainerMenu);
                    }
                    case "RECALL" -> {
                        SquadRosterManager.recall(p, msg.soldierId);
                        reopenDetail = (p.containerMenu instanceof SoldierContainerMenu);
                    }
                    case "DEPLOY_ALL" -> SquadRosterManager.deployAll(p);
                    case "RECALL_ALL" -> SquadRosterManager.recallAll(p);
                    case "RENAME" -> {
                        SquadRosterManager.rename(p, msg.soldierId, msg.param);
                        reopenDetail = (p.containerMenu instanceof SoldierContainerMenu);
                    }
                    case "SET_ROLE" -> {
                        SoldierRecord.SoldierRole role = "FRONTLINE".equals(msg.param)
                                ? SoldierRecord.SoldierRole.FRONTLINE : SoldierRecord.SoldierRole.BODYGUARD;
                        SquadRosterManager.setRole(p, msg.soldierId, role);
                        reopenDetail = (p.containerMenu instanceof SoldierContainerMenu);
                    }
                    case "SET_STYLE" -> {
                        SoldierRecord.CombatStyle style = switch (msg.param) {
                            case "STYLE_03" -> SoldierRecord.CombatStyle.STYLE_03;
                            case "STYLE_02" -> SoldierRecord.CombatStyle.STYLE_02;
                            default -> SoldierRecord.CombatStyle.STYLE_01;
                        };
                        SquadRosterManager.setCombatStyle(p, msg.soldierId, style);
                        reopenDetail = (p.containerMenu instanceof SoldierContainerMenu);
                    }
                    case "TOGGLE_ARMOR_HIDE" -> {
                        int bit = switch (msg.param) {
                            case "HEAD" -> 1;
                            case "CHEST" -> 2;
                            case "LEGS" -> 4;
                            case "FEET" -> 8;
                            default -> 0;
                        };
                        if (bit != 0) SquadRosterManager.toggleArmorHide(p, msg.soldierId, bit);
                        reopenDetail = (p.containerMenu instanceof SoldierContainerMenu);
                    }
                    case "CYCLE_SKIN" -> {
                        int delta = "-1".equals(msg.param) ? -1 : 1;
                        String next = SquadRosterManager.cycleSkin(p, msg.soldierId, delta);
                        if (next.isEmpty()) {
                            p.displayClientMessage(Component.literal("§c[Squad] Không tìm thấy skin nào trong config/easy_npc/skin/humanoid/!"), true);
                        }
                        reopenDetail = (p.containerMenu instanceof SoldierContainerMenu);
                    }
                    case "SET_SCOPE" -> {
                        SoldierRecord.TargetScope scope = switch (msg.param) {
                            case "ALL" -> SoldierRecord.TargetScope.ALL;
                            case "DEFENSIVE" -> SoldierRecord.TargetScope.DEFENSIVE;
                            default -> SoldierRecord.TargetScope.HOSTILES_ONLY;
                        };
                        SquadRosterManager.setTargetScope(p, msg.soldierId, scope);
                        reopenDetail = (p.containerMenu instanceof SoldierContainerMenu);
                    }
                    case "SET_SCOPE_ALL" -> {
                        SoldierRecord.TargetScope scope = switch (msg.param) {
                            case "ALL" -> SoldierRecord.TargetScope.ALL;
                            case "DEFENSIVE" -> SoldierRecord.TargetScope.DEFENSIVE;
                            default -> SoldierRecord.TargetScope.HOSTILES_ONLY;
                        };
                        int count = SquadRosterManager.setAllTargetScope(p, scope);
                        String scopeLabel = switch (scope) {
                            case ALL -> "§cTất cả";
                            case DEFENSIVE -> "§bPhòng thủ";
                            default -> "§aChỉ quái";
                        };
                        p.displayClientMessage(Component.literal("§a[Squad] Đã đổi mục tiêu toàn quân (" + count + "): " + scopeLabel), true);
                    }
                    case "UPGRADE" -> {
                        boolean ok = SquadRosterManager.upgrade(p, msg.soldierId, msg.param);
                        p.displayClientMessage(Component.literal(ok ? "§a[Squad] Nâng cấp thành công!" : "§c[Squad] Chưa đủ nguyên liệu/XP hoặc đã tối đa!"), true);
                        reopenDetail = (p.containerMenu instanceof SoldierContainerMenu);
                    }
                    case "DEPOSIT" -> {
                        SquadConfigLoader.ConsumableEntry e = SquadRosterManager.depositFromInventory(p, msg.soldierId, msg.param);
                        p.displayClientMessage(Component.literal(e != null
                                ? "§a[Squad] Đã nạp " + e.item + " (+" + e.healAmount + " HP)"
                                : "§c[Squad] Không tìm thấy vật phẩm phù hợp trong túi!"), true);
                        reopenDetail = (p.containerMenu instanceof SoldierContainerMenu);
                    }
                }
                if (reopenDetail) openSoldierDetail(p, msg.soldierId);
                else sendOpenSnapshot(p);
            });
            ctx.get().setPacketHandled(true);
        }
    }

    public static class S2CSyncAllyIds {
        public final List<Integer> ids;
        public final List<Integer> style02Ids;
        public final List<Integer> style03Ids;
        public final java.util.Map<Integer, Integer> s3SpeedMap;
        public final java.util.Map<Integer, Integer> armorHideMap;
        public S2CSyncAllyIds(List<Integer> ids, List<Integer> style02Ids, List<Integer> style03Ids,
                              java.util.Map<Integer, Integer> s3SpeedMap,
                              java.util.Map<Integer, Integer> armorHideMap) {
            this.ids = ids;
            this.style02Ids = style02Ids;
            this.style03Ids = style03Ids;
            this.s3SpeedMap = s3SpeedMap != null ? s3SpeedMap : new java.util.HashMap<>();
            this.armorHideMap = armorHideMap != null ? armorHideMap : new java.util.HashMap<>();
        }
        public static void encode(S2CSyncAllyIds m, FriendlyByteBuf buf) {
            buf.writeVarInt(m.ids.size());
            for (int id : m.ids) buf.writeVarInt(id);
            buf.writeVarInt(m.style02Ids.size());
            for (int id : m.style02Ids) buf.writeVarInt(id);
            buf.writeVarInt(m.style03Ids.size());
            for (int id : m.style03Ids) buf.writeVarInt(id);
            buf.writeVarInt(m.s3SpeedMap.size());
            for (var e : m.s3SpeedMap.entrySet()) {
                buf.writeVarInt(e.getKey());
                buf.writeVarInt(e.getValue());
            }
            buf.writeVarInt(m.armorHideMap.size());
            for (var e : m.armorHideMap.entrySet()) {
                buf.writeVarInt(e.getKey());
                buf.writeVarInt(e.getValue());
            }
        }
        public static S2CSyncAllyIds decode(FriendlyByteBuf buf) {
            int n = buf.readVarInt();
            List<Integer> list = new ArrayList<>(n);
            for (int i = 0; i < n; i++) list.add(buf.readVarInt());
            int m = buf.readVarInt();
            List<Integer> s2 = new ArrayList<>(m);
            for (int i = 0; i < m; i++) s2.add(buf.readVarInt());
            int k = buf.readVarInt();
            List<Integer> s3 = new ArrayList<>(k);
            for (int i = 0; i < k; i++) s3.add(buf.readVarInt());
            int sp = buf.readVarInt();
            java.util.Map<Integer, Integer> speedMap = new java.util.HashMap<>(sp);
            for (int i = 0; i < sp; i++) speedMap.put(buf.readVarInt(), buf.readVarInt());
            int ah = buf.readVarInt();
            java.util.Map<Integer, Integer> hideMap = new java.util.HashMap<>(ah);
            for (int i = 0; i < ah; i++) hideMap.put(buf.readVarInt(), buf.readVarInt());
            return new S2CSyncAllyIds(list, s2, s3, speedMap, hideMap);
        }
        public static void handle(S2CSyncAllyIds msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    SquadClientHooks.setSyncedAllyIds(msg.ids, msg.style02Ids, msg.style03Ids, msg.s3SpeedMap, msg.armorHideMap)));
            ctx.get().setPacketHandled(true);
        }
    }
}
