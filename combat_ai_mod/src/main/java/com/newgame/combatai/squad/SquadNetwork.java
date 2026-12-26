package com.newgame.combatai.squad;

import com.newgame.combatai.CombatAiMod;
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
    private static final String PROTOCOL = "2";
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
    }

    public static void syncAllyEntityIds(ServerPlayer player) {
        if (player == null) return;
        ServerLevel level = player.serverLevel();
        List<Mob> allies = level.getEntitiesOfClass(Mob.class,
                player.getBoundingBox().inflate(128.0),
                m -> m.isAlive() && m.getTags().contains(SquadCoordinator.TAG_ALLY));
        List<Integer> ids = new ArrayList<>(allies.size());
        for (Mob m : allies) ids.add(m.getId());
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new S2CSyncAllyIds(ids));
    }

    public static void sendOpenSnapshot(ServerPlayer player) {
        if (player == null) return;
        syncAllyEntityIds(player);
        List<SoldierRecord> roster = SquadRosterManager.loadRoster(player);
        SquadRosterManager.saveRoster(player, roster);
        int maxSoldiers = SquadRosterManager.getMaxSoldiers(player);
        SquadPlayerConfig cfg = SquadPlayerConfig.load(player);
        long nowSec = Instant.now().getEpochSecond();

        List<SoldierDTO> dtos = new ArrayList<>(roster.size());
        for (SoldierRecord r : roster) {
            dtos.add(new SoldierDTO(
                    r.id, r.name, r.role.name(), r.state.name(),
                    r.hp, r.maxHp, r.reviveSecondsLeft(nowSec),
                    r.armorTier, r.weaponTier, r.protLevel, r.sharpLevel,
                    r.totalCount(r.foods), r.totalCount(r.drinks), r.totalCount(r.splashes),
                    r.calcAttackDamage()
            ));
        }
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new S2COpenRosterGui(maxSoldiers, cfg.bodyguardRange, cfg.frontlineRange, dtos));
    }

    public static class SoldierDTO {
        public final UUID id;
        public final String name, role, state;
        public final float hp, maxHp, damage;
        public final long reviveSecLeft;
        public final int armorTier, weaponTier, protLevel, sharpLevel;
        public final int foodCount, drinkCount, splashCount;

        public SoldierDTO(UUID id, String name, String role, String state, float hp, float maxHp,
                          long reviveSecLeft, int armorTier, int weaponTier, int protLevel, int sharpLevel,
                          int foodCount, int drinkCount, int splashCount, float damage) {
            this.id = id; this.name = name; this.role = role; this.state = state;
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
        public final float bgRange, flRange;
        public final List<SoldierDTO> soldiers;

        public S2COpenRosterGui(int maxSoldiers, float bgRange, float flRange, List<SoldierDTO> soldiers) {
            this.maxSoldiers = maxSoldiers; this.bgRange = bgRange; this.flRange = flRange; this.soldiers = soldiers;
        }

        public static void encode(S2COpenRosterGui m, FriendlyByteBuf buf) {
            buf.writeVarInt(m.maxSoldiers);
            buf.writeFloat(m.bgRange);
            buf.writeFloat(m.flRange);
            buf.writeVarInt(m.soldiers.size());
            for (SoldierDTO d : m.soldiers) {
                buf.writeUUID(d.id);
                buf.writeUtf(d.name, 32);
                buf.writeUtf(d.role, 16);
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
            float bg = buf.readFloat(), fl = buf.readFloat();
            int n = buf.readVarInt();
            List<SoldierDTO> list = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                list.add(new SoldierDTO(buf.readUUID(), buf.readUtf(32), buf.readUtf(16), buf.readUtf(16),
                        buf.readFloat(), buf.readFloat(), buf.readVarLong(),
                        buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                        buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readFloat()));
            }
            return new S2COpenRosterGui(max, bg, fl, list);
        }

        public static void handle(S2COpenRosterGui msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    SquadClientHooks.openRosterScreen(msg.maxSoldiers, msg.bgRange, msg.flRange, msg.soldiers)));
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
        if (r.entityUuid != null) {
            var e = player.serverLevel().getEntity(r.entityUuid);
            if (e != null && e.isAlive()) entId = e.getId();
        }
        final int finalEntId = entId;
        final long reviveLeft = r.reviveSecondsLeft(nowSec);
        var chest = SoldierContainerMenu.buildContainerFromRecord(r);
        NetworkHooks.openScreen(player, new SimpleMenuProvider(
                (winId, inv, p) -> new SoldierContainerMenu(winId, inv, r.id, chest, false,
                        r.name, r.role.name(), r.state.name(), r.hp, r.maxHp, r.calcAttackDamage(),
                        reviveLeft, r.armorTier, r.weaponTier, r.protLevel, r.sharpLevel, finalEntId),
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
        public S2CSyncAllyIds(List<Integer> ids) { this.ids = ids; }
        public static void encode(S2CSyncAllyIds m, FriendlyByteBuf buf) {
            buf.writeVarInt(m.ids.size());
            for (int id : m.ids) buf.writeVarInt(id);
        }
        public static S2CSyncAllyIds decode(FriendlyByteBuf buf) {
            int n = buf.readVarInt();
            List<Integer> list = new ArrayList<>(n);
            for (int i = 0; i < n; i++) list.add(buf.readVarInt());
            return new S2CSyncAllyIds(list);
        }
        public static void handle(S2CSyncAllyIds msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    SquadClientHooks.setSyncedAllyIds(msg.ids)));
            ctx.get().setPacketHandled(true);
        }
    }
}
