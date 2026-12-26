package com.newgame.combatai.roster;

import com.newgame.combatai.squad.SquadCoordinator;
import com.newgame.combatai.squad.SquadNetwork;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Per-player persistent Roster manager: recruit, recall/deploy (with offline Regen I),
 * death revive CD (default 180s), data-driven upgrades, rename, and real-inventory feeding.
 */
public class SquadRosterManager {
    public static final String NBT_ROSTER = "CombatAiRoster";
    public static final String NBT_SOLDIER_ID = "CombatAiSoldierId";
    private static final String EASY_NPC_ID = "easy_npc:epic_fight_humanoid_raw";

    public static List<SoldierRecord> loadRoster(ServerPlayer player) {
        List<SoldierRecord> out = new ArrayList<>();
        CompoundTag root = player.getPersistentData();
        if (!root.contains(NBT_ROSTER)) return out;
        ListTag list = root.getList(NBT_ROSTER, Tag.TAG_COMPOUND);
        long nowTick = player.serverLevel().getGameTime();
        long nowSec = Instant.now().getEpochSecond();
        for (int i = 0; i < list.size(); i++) {
            SoldierRecord r = SoldierRecord.load(list.getCompound(i));
            r.applyOfflineRegen(nowTick);
            if (r.state == SoldierRecord.SoldierState.DEAD_CD && r.reviveSecondsLeft(nowSec) <= 0L) {
                r.state = SoldierRecord.SoldierState.RECALLED;
                r.hp = r.maxHp;
                r.reviveReadyEpochSec = 0L;
            }
            out.add(r);
        }
        return out;
    }

    public static void saveRoster(ServerPlayer player, List<SoldierRecord> roster) {
        ListTag list = new ListTag();
        for (SoldierRecord r : roster) list.add(r.save());
        player.getPersistentData().put(NBT_ROSTER, list);
    }

    public static int getMaxSoldiers(ServerPlayer player) {
        int max = SquadConfigLoader.ROSTER.baseMaxSoldiers;
        for (SquadConfigLoader.SlotUnlockRule rule : SquadConfigLoader.ROSTER.slotUnlockRules) {
            if ("tag".equals(rule.type) && player.getTags().contains(rule.value)) {
                max += rule.bonusSlots;
            } else if ("xp_level".equals(rule.type)) {
                try {
                    if (player.experienceLevel >= Integer.parseInt(rule.value)) max += rule.bonusSlots;
                } catch (NumberFormatException ignored) {}
            } else if ("advancement".equals(rule.type)) {
                var adv = player.server.getAdvancements().getAdvancement(new ResourceLocation(rule.value));
                if (adv != null && player.getAdvancements().getOrStartProgress(adv).isDone()) {
                    max += rule.bonusSlots;
                }
            }
        }
        return Math.max(1, max);
    }

    public static SoldierRecord findById(List<SoldierRecord> roster, UUID soldierId) {
        for (SoldierRecord r : roster) if (r.id.equals(soldierId)) return r;
        return null;
    }

    public static SoldierRecord findByEntity(ServerPlayer player, Entity npc) {
        if (npc == null || !npc.getPersistentData().hasUUID(NBT_SOLDIER_ID)) return null;
        UUID sid = npc.getPersistentData().getUUID(NBT_SOLDIER_ID);
        return findById(loadRoster(player), sid);
    }

    public static String recruit(ServerPlayer player, String customName, SoldierRecord.SoldierRole role) {
        List<SoldierRecord> roster = loadRoster(player);
        int max = getMaxSoldiers(player);
        if (roster.size() >= max) {
            return "§cĐã đạt giới hạn đội hình (" + roster.size() + "/" + max + ").";
        }
        String name = (customName == null || customName.isBlank())
                ? ("Lính #" + (roster.size() + 1)) : customName.trim();
        SoldierRecord r = new SoldierRecord(UUID.randomUUID(), name, role);
        r.lastUpdateTick = player.serverLevel().getGameTime();
        r.state = SoldierRecord.SoldierState.RECALLED;
        roster.add(r);
        saveRoster(player, roster);
        deploy(player, r.id);
        return "§aĐã tuyển " + name + " (" + (roster.size()) + "/" + max + ").";
    }

    public static boolean deploy(ServerPlayer player, UUID soldierId) {
        List<SoldierRecord> roster = loadRoster(player);
        SoldierRecord r = findById(roster, soldierId);
        if (r == null) return false;
        long nowSec = Instant.now().getEpochSecond();
        if (r.state == SoldierRecord.SoldierState.DEAD_CD && r.reviveSecondsLeft(nowSec) > 0L) {
            player.displayClientMessage(Component.literal("§c" + r.name + " đang hồi sinh (" + r.reviveSecondsLeft(nowSec) + "s)"), true);
            return false;
        }
        if (r.state == SoldierRecord.SoldierState.ACTIVE && r.entityUuid != null) {
            Entity existing = player.serverLevel().getEntity(r.entityUuid);
            if (existing instanceof Mob m && m.isAlive()) {
                m.teleportTo(player.getX() + 1.5, player.getY(), player.getZ() + 1.5);
                return true;
            }
        }
        ServerLevel level = player.serverLevel();
        Optional<EntityType<?>> typeOpt = EntityType.byString(EASY_NPC_ID);
        if (typeOpt.isEmpty()) return false;
        Entity raw = typeOpt.get().create(level);
        if (!(raw instanceof Mob npc)) return false;

        Vec3 look = player.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0.0, look.z);
        if (flat.lengthSqr() > 0.001) flat = flat.normalize();
        else flat = new Vec3(1.0, 0.0, 0.0);
        int idx = roster.indexOf(r);
        double offAngle = idx * 0.7;
        npc.moveTo(player.getX() + flat.x * 2.0 + Math.cos(offAngle) * 0.8,
                player.getY(),
                player.getZ() + flat.z * 2.0 + Math.sin(offAngle) * 0.8,
                player.getYRot(), 0.0f);
        npc.setPersistenceRequired();
        npc.addTag(SquadCoordinator.TAG_ALLY);
        npc.getPersistentData().putUUID(NBT_SOLDIER_ID, r.id);

        applyRecordToEntity(npc, r);
        configureEasyNpcCombat(npc);
        SquadCoordinator.setOwner(npc, player.getUUID(), r.role == SoldierRecord.SoldierRole.BODYGUARD ? 0 : 1);
        level.addFreshEntity(npc);

        r.entityUuid = npc.getUUID();
        r.state = SoldierRecord.SoldierState.ACTIVE;
        r.lastUpdateTick = level.getGameTime();
        saveRoster(player, roster);
        SquadCoordinator.invalidateOwnerRoles(player.getUUID());
        SquadNetwork.syncAllyEntityIds(player);
        return true;
    }

    public static boolean recall(ServerPlayer player, UUID soldierId) {
        List<SoldierRecord> roster = loadRoster(player);
        SoldierRecord r = findById(roster, soldierId);
        if (r == null || r.state != SoldierRecord.SoldierState.ACTIVE) return false;
        if (r.entityUuid != null) {
            Entity e = player.serverLevel().getEntity(r.entityUuid);
            if (e instanceof Mob m) {
                r.hp = Math.min(r.maxHp, m.getHealth());
                m.discard();
            }
        }
        r.entityUuid = null;
        r.state = SoldierRecord.SoldierState.RECALLED;
        r.lastUpdateTick = player.serverLevel().getGameTime();
        saveRoster(player, roster);
        SquadCoordinator.invalidateOwnerRoles(player.getUUID());
        SquadNetwork.syncAllyEntityIds(player);
        return true;
    }

    public static void deployAll(ServerPlayer player) {
        for (SoldierRecord r : loadRoster(player)) {
            if (r.state == SoldierRecord.SoldierState.RECALLED) deploy(player, r.id);
        }
    }

    public static void recallAll(ServerPlayer player) {
        for (SoldierRecord r : loadRoster(player)) {
            if (r.state == SoldierRecord.SoldierState.ACTIVE) recall(player, r.id);
        }
    }

    public static void handleSoldierDeath(ServerLevel level, Mob npc) {
        UUID ownerId = SquadCoordinator.getOwnerUUID(npc);
        if (ownerId == null || !npc.getPersistentData().hasUUID(NBT_SOLDIER_ID)) return;
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(ownerId);
        if (owner == null) return;
        UUID sid = npc.getPersistentData().getUUID(NBT_SOLDIER_ID);
        List<SoldierRecord> roster = loadRoster(owner);
        SoldierRecord r = findById(roster, sid);
        if (r == null) return;
        r.state = SoldierRecord.SoldierState.DEAD_CD;
        r.entityUuid = null;
        r.hp = 0.0f;
        r.reviveReadyEpochSec = Instant.now().getEpochSecond() + SquadConfigLoader.ROSTER.reviveCooldownSeconds;
        saveRoster(owner, roster);
        SquadNetwork.syncAllyEntityIds(owner);
        owner.displayClientMessage(Component.literal("§c[Squad] " + r.name + " đã gục! Hồi sinh sau "
                + SquadConfigLoader.ROSTER.reviveCooldownSeconds + "s."), false);
    }

    public static boolean rename(ServerPlayer player, UUID soldierId, String newName) {
        if (newName == null || newName.isBlank()) return false;
        String clean = newName.trim();
        if (clean.length() > 24) clean = clean.substring(0, 24);
        List<SoldierRecord> roster = loadRoster(player);
        SoldierRecord r = findById(roster, soldierId);
        if (r == null) return false;
        r.name = clean;
        saveRoster(player, roster);
        syncActiveEntity(player, r);
        return true;
    }

    public static boolean setRole(ServerPlayer player, UUID soldierId, SoldierRecord.SoldierRole role) {
        List<SoldierRecord> roster = loadRoster(player);
        SoldierRecord r = findById(roster, soldierId);
        if (r == null) return false;
        r.role = role;
        saveRoster(player, roster);
        SquadCoordinator.invalidateOwnerRoles(player.getUUID());
        syncActiveEntity(player, r);
        return true;
    }

    public static boolean upgrade(ServerPlayer player, UUID soldierId, String track) {
        List<SoldierRecord> roster = loadRoster(player);
        SoldierRecord r = findById(roster, soldierId);
        if (r == null) return false;
        boolean ok = false;
        switch (track) {
            case "armor" -> {
                var next = findArmor(r.armorTier + 1);
                if (next != null && consumeCost(player, next.costItems, next.costXpLevels)) {
                    r.armorTier = next.tier;
                    r.recalcMaxHp();
                    r.hp = r.maxHp;
                    ok = true;
                }
            }
            case "weapon" -> {
                var next = findWeapon(r.weaponTier + 1);
                if (next != null && consumeCost(player, next.costItems, next.costXpLevels)) {
                    r.weaponTier = next.tier;
                    ok = true;
                }
            }
            case "prot" -> {
                var next = findEnchant(SquadConfigLoader.UPGRADES.protectionLevels, r.protLevel + 1);
                if (next != null && consumeCost(player, next.costItems, next.costXpLevels)) {
                    r.protLevel = next.level;
                    ok = true;
                }
            }
            case "sharp" -> {
                var next = findEnchant(SquadConfigLoader.UPGRADES.sharpnessLevels, r.sharpLevel + 1);
                if (next != null && consumeCost(player, next.costItems, next.costXpLevels)) {
                    r.sharpLevel = next.level;
                    ok = true;
                }
            }
        }
        if (ok) {
            saveRoster(player, roster);
            syncActiveEntity(player, r);
        }
        return ok;
    }

    /** Deposits up to 1 matching consumable of the given type from the player's real inventory (prefers highest heal). */
    public static SquadConfigLoader.ConsumableEntry depositFromInventory(ServerPlayer player, UUID soldierId, String type) {
        List<SoldierRecord> roster = loadRoster(player);
        SoldierRecord r = findById(roster, soldierId);
        if (r == null) return null;
        Inventory inv = player.getInventory();
        int bestSlot = -1;
        SquadConfigLoader.ConsumableEntry bestCfg = null;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (st.isEmpty()) continue;
            ResourceLocation key = ForgeRegistries.ITEMS.getKey(st.getItem());
            if (key == null) continue;
            SquadConfigLoader.ConsumableEntry cfg = SquadConfigLoader.findConsumable(key.toString());
            if (cfg == null || !type.equals(cfg.type)) continue;
            if (bestCfg == null || cfg.healAmount > bestCfg.healAmount) {
                bestCfg = cfg;
                bestSlot = i;
            }
        }
        if (bestSlot < 0 || bestCfg == null) return null;
        inv.removeItem(bestSlot, 1);
        r.addItem(type, bestCfg.item, 1);
        saveRoster(player, roster);
        return bestCfg;
    }

    public static void syncActiveEntity(ServerPlayer player, SoldierRecord r) {
        if (r.entityUuid == null) return;
        Entity e = player.serverLevel().getEntity(r.entityUuid);
        if (e instanceof Mob m && m.isAlive()) {
            applyRecordToEntity(m, r);
        }
    }

    public static void applyRecordToEntity(Mob npc, SoldierRecord r) {
        r.recalcMaxHp();
        String prefix = (r.role == SoldierRecord.SoldierRole.BODYGUARD) ? "§b[HV] §f" : "§d[TT] §f";
        npc.setCustomName(Component.literal(prefix + r.name));
        npc.setCustomNameVisible(true);

        AttributeInstance maxHp = npc.getAttribute(Attributes.MAX_HEALTH);
        if (maxHp != null) maxHp.setBaseValue(r.maxHp);
        npc.setHealth(Math.max(1.0f, Math.min(r.maxHp, r.hp)));
        AttributeInstance spd = npc.getAttribute(Attributes.MOVEMENT_SPEED);
        if (spd != null) spd.setBaseValue(SquadConfigLoader.ROSTER.baseMoveSpeed);

        var armor = findArmor(r.armorTier);
        if (armor != null) {
            equip(npc, EquipmentSlot.HEAD, armor.helmet, r.protLevel, false);
            equip(npc, EquipmentSlot.CHEST, armor.chestplate, r.protLevel, false);
            equip(npc, EquipmentSlot.LEGS, armor.leggings, r.protLevel, false);
            equip(npc, EquipmentSlot.FEET, armor.boots, r.protLevel, false);
        }
        var weapon = findWeapon(r.weaponTier);
        if (weapon != null) {
            equip(npc, EquipmentSlot.MAINHAND, weapon.item, r.sharpLevel, true);
        }
    }

    private static void equip(Mob npc, EquipmentSlot slot, String itemId, int enchantLvl, boolean isWeapon) {
        Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(itemId));
        if (item == null) return;
        ItemStack stack = new ItemStack(item);
        if (enchantLvl > 0) {
            stack.enchant(isWeapon ? Enchantments.SHARPNESS : Enchantments.ALL_DAMAGE_PROTECTION, enchantLvl);
        }
        npc.setItemSlot(slot, stack);
    }

    private static boolean consumeCost(ServerPlayer player, Map<String, Integer> items, int xpLevels) {
        if (player.experienceLevel < xpLevels) return false;
        Inventory inv = player.getInventory();
        for (Map.Entry<String, Integer> req : items.entrySet()) {
            Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(req.getKey()));
            if (item == null || countItem(inv, item) < req.getValue()) return false;
        }
        if (xpLevels > 0) player.giveExperienceLevels(-xpLevels);
        for (Map.Entry<String, Integer> req : items.entrySet()) {
            Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(req.getKey()));
            if (item != null) removeItem(inv, item, req.getValue());
        }
        return true;
    }

    private static int countItem(Inventory inv, Item item) {
        int total = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (st.is(item)) total += st.getCount();
        }
        return total;
    }

    private static void removeItem(Inventory inv, Item item, int amount) {
        int left = amount;
        for (int i = 0; i < inv.getContainerSize() && left > 0; i++) {
            ItemStack st = inv.getItem(i);
            if (!st.is(item)) continue;
            int take = Math.min(left, st.getCount());
            st.shrink(take);
            left -= take;
        }
    }

    public static SquadConfigLoader.ArmorTier findArmor(int tier) {
        for (var t : SquadConfigLoader.UPGRADES.armorTiers) if (t.tier == tier) return t;
        return null;
    }

    public static SquadConfigLoader.WeaponTier findWeapon(int tier) {
        for (var t : SquadConfigLoader.UPGRADES.weaponTiers) if (t.tier == tier) return t;
        return null;
    }

    public static SquadConfigLoader.EnchantStep findEnchant(List<SquadConfigLoader.EnchantStep> list, int lvl) {
        for (var s : list) if (s.level == lvl) return s;
        return null;
    }

    private static void configureEasyNpcCombat(Mob npc) {
        try {
            Method getEA = npc.getClass().getMethod("getEntityAttributes");
            Object ea = getEA.invoke(npc);
            if (ea == null) return;
            Object ca = ea.getClass().getMethod("getCombatAttributes").invoke(ea);
            if (ca == null) return;
            ca = ca.getClass().getMethod("withIsInvulnerable", boolean.class).invoke(ca, false);
            ca = ca.getClass().getMethod("withIsAttackableByMonsters", boolean.class).invoke(ca, true);
            ca = ca.getClass().getMethod("withIsAttackableByFactions", boolean.class).invoke(ca, true);
            ca = ca.getClass().getMethod("withIsAttackableByPlayers", boolean.class).invoke(ca, false);
            for (Method m : ea.getClass().getMethods()) {
                if (m.getName().equals("setCombatAttributes") && m.getParameterCount() == 1) { m.invoke(ea, ca); break; }
            }
            for (Method m : npc.getClass().getMethods()) {
                if (m.getName().equals("setEntityAttributes") && m.getParameterCount() == 1) { m.invoke(npc, ea); break; }
            }
        } catch (Throwable ignored) {}
    }
}
