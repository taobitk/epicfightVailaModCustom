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
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.HumanoidMobPatch;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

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
    public static final String TAG_STYLE_02 = "squad_style_02";
    public static final String TAG_STYLE_03 = "squad_style_03";
    public static final String TAG_S3_UNLOCKED = "squad_s3_unlocked";
    public static final String TAG_S3_ENDER = "squad_s3_ender";
    public static final String TAG_S3_PARRY_1 = "squad_s3_parry_1";
    public static final String TAG_S3_PARRY_2 = "squad_s3_parry_2";
    public static final String TAG_S3_PARRY_3 = "squad_s3_parry_3";
    public static final String TAG_S3_SPD_1 = "squad_s3_spd_1";
    public static final String TAG_S3_SPD_2 = "squad_s3_spd_2";
    public static final String TAG_S3_SPD_3 = "squad_s3_spd_3";
    public static final String TAG_SCOPE_ALL = "squad_scope_all";
    public static final String TAG_SCOPE_DEFENSIVE = "squad_scope_defensive";
    public static final String TAG_HIDE_HEAD = "hs_hide_head";
    public static final String TAG_HIDE_CHEST = "hs_hide_chest";
    public static final String TAG_HIDE_LEGS = "hs_hide_legs";
    public static final String TAG_HIDE_FEET = "hs_hide_feet";

    public static int getArmorHideMask(Entity e) {
        if (e == null) return 0;
        var tags = e.getTags();
        int mask = 0;
        if (tags.contains(TAG_HIDE_HEAD)) mask |= 1;
        if (tags.contains(TAG_HIDE_CHEST)) mask |= 2;
        if (tags.contains(TAG_HIDE_LEGS)) mask |= 4;
        if (tags.contains(TAG_HIDE_FEET)) mask |= 8;
        return mask;
    }

    public static int getS3ParryLv(Entity e) {
        if (e == null) return 0;
        var tags = e.getTags();
        if (tags.contains(TAG_S3_PARRY_3)) return 3;
        if (tags.contains(TAG_S3_PARRY_2)) return 2;
        if (tags.contains(TAG_S3_PARRY_1)) return 1;
        return 0;
    }

    public static int getS3SpeedLv(Entity e) {
        if (e == null) return 0;
        var tags = e.getTags();
        if (tags.contains(TAG_S3_SPD_3)) return 3;
        if (tags.contains(TAG_S3_SPD_2)) return 2;
        if (tags.contains(TAG_S3_SPD_1)) return 1;
        return 0;
    }
    private static final UUID NPC_ARMOR_OVERRIDE_UUID = UUID.fromString("c0ba7a10-0000-4000-8000-0000000000a1");
    private static final UUID NPC_TOUGHNESS_OVERRIDE_UUID = UUID.fromString("c0ba7a10-0000-4000-8000-0000000000a2");
    private static final UUID NPC_S2_BASE_ARMOR_UUID = UUID.fromString("c0ba7a10-0000-4000-8000-0000000000a3");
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
        OriginClassHelper.OriginClass oc = OriginClassHelper.getOrigin(player);
        if (oc != OriginClassHelper.OriginClass.NONE) {
            return OriginClassHelper.getEffectiveMaxSoldiers(player);
        }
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

    /**
     * Automatically grants free starter soldiers up to the player's current unlocked slot count
     * for Origins S1/S2/S3 (Leather + Stone Sword default gear), so players never have to craft
     * extra recruitment tokens just to use their class!
     */
    public static void ensureStarterSoldiers(ServerPlayer player) {
        OriginClassHelper.OriginClass oc = OriginClassHelper.getOrigin(player);
        if (oc == OriginClassHelper.OriginClass.NONE) return;
        List<SoldierRecord> roster = loadRoster(player);
        int targetMax = getMaxSoldiers(player);
        boolean changed = false;
        long nowTick = player.serverLevel().getGameTime();
        SoldierRecord.CombatStyle defStyle = OriginClassHelper.getDefaultStyle(oc);

        // Sync existing soldiers' style to the chosen Origin when testswap is off
        if (!OriginClassHelper.isTestSwapEnabled(player)) {
            for (SoldierRecord r : roster) {
                if (r.combatStyle != defStyle) {
                    r.combatStyle = defStyle;
                    r.recalcMaxHp();
                    if (r.hp > r.maxHp) r.hp = r.maxHp;
                    syncActiveEntity(player, r);
                    changed = true;
                }
            }
        }

        // Fill empty unlocked slots automatically (starts as RECALLED so player can deploy when ready)
        while (roster.size() < targetMax) {
            SoldierRecord.SoldierRole role = roster.isEmpty()
                    ? SoldierRecord.SoldierRole.BODYGUARD
                    : SoldierRecord.SoldierRole.FRONTLINE;
            SoldierRecord r = new SoldierRecord(UUID.randomUUID(), "Lính #" + (roster.size() + 1), role);
            r.combatStyle = defStyle;
            r.armorTier = 0;
            r.weaponTier = 0;
            r.recalcMaxHp();
            r.hp = r.maxHp;
            r.state = SoldierRecord.SoldierState.RECALLED;
            r.lastUpdateTick = nowTick;
            assignRandomSkinIfMissing(roster, r);
            if (defStyle == SoldierRecord.CombatStyle.STYLE_02 || defStyle == SoldierRecord.CombatStyle.STYLE_03) {
                r.customGear[0] = new ItemStack(net.minecraft.world.item.Items.STONE_SWORD);
                r.customGear[1] = new ItemStack(net.minecraft.world.item.Items.LEATHER_HELMET);
                r.customGear[2] = new ItemStack(net.minecraft.world.item.Items.LEATHER_CHESTPLATE);
                r.customGear[3] = new ItemStack(net.minecraft.world.item.Items.LEATHER_LEGGINGS);
                r.customGear[4] = new ItemStack(net.minecraft.world.item.Items.LEATHER_BOOTS);
            }
            roster.add(r);
            changed = true;
        }

        if (changed) {
            saveRoster(player, roster);
            SquadNetwork.syncAllyEntityIds(player);
        }
    }

    public static String unlockSlot(ServerPlayer player) {
        OriginClassHelper.OriginClass oc = OriginClassHelper.getOrigin(player);
        if (oc == OriginClassHelper.OriginClass.NONE) {
            return "§c[Squad] Class hiện tại không thể mở thêm slot!";
        }
        int curMax = getMaxSoldiers(player);
        int nextSlot = curMax + 1;
        OriginClassHelper.Cost cost = OriginClassHelper.getSlotUnlockCost(oc, nextSlot);
        if (cost == null) {
            return "§e[Squad] Đã mở tối đa slot (" + curMax + "/" + OriginClassHelper.getMaxSlots(oc) + ")!";
        }
        if (!consumeCost(player, cost.items, cost.xpLevels)) {
            return "§c[Squad] Chưa đủ tài nguyên để mở slot #" + nextSlot + "!";
        }
        int extra = OriginClassHelper.getExtraSlots(player) + 1;
        player.getPersistentData().putInt(OriginClassHelper.NBT_EXTRA_SLOTS, extra);
        ensureStarterSoldiers(player);
        return "§a[Squad] Đã mở thêm slot #" + nextSlot + " (" + getMaxSoldiers(player) + "/" + OriginClassHelper.getMaxSlots(oc) + ")!";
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
        OriginClassHelper.OriginClass oc = OriginClassHelper.getOrigin(player);
        if (oc != OriginClassHelper.OriginClass.NONE) {
            r.combatStyle = OriginClassHelper.getDefaultStyle(oc);
            r.recalcMaxHp();
            r.hp = r.maxHp;
        }
        r.lastUpdateTick = player.serverLevel().getGameTime();
        r.state = SoldierRecord.SoldierState.RECALLED;
        assignRandomSkinIfMissing(roster, r);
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
        if (assignRandomSkinIfMissing(roster, r)) {
            saveRoster(player, roster);
        }

        applyRecordToEntity(npc, r);
        restoreSavedEffects(npc, r, level.getGameTime());
        npc.setHealth(Math.max(1.0f, Math.min(npc.getMaxHealth(), r.hp)));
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
                r.hp = m.getHealth();
                r.savedMaxHp = m.getMaxHealth();
                r.savedEffects.clear();
                for (MobEffectInstance eff : m.getActiveEffects()) {
                    r.savedEffects.add(eff.save(new CompoundTag()));
                }
                r.effectSavedTick = player.serverLevel().getGameTime();
                // Clear monsters locked onto this NPC BEFORE discard() — discarded entities still report isAlive()==true!
                for (Mob nearby : player.serverLevel().getEntitiesOfClass(Mob.class, m.getBoundingBox().inflate(48.0))) {
                    if (nearby.getTarget() == m) nearby.setTarget(null);
                    if (nearby.getLastHurtByMob() == m) nearby.setLastHurtByMob(null);
                }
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

    /** Clears all active death revive cooldowns for the player and restores those soldiers to full HP. */
    public static int resetAllReviveCooldowns(ServerPlayer player) {
        List<SoldierRecord> roster = loadRoster(player);
        long nowTick = player.serverLevel().getGameTime();
        int cleared = 0;
        for (SoldierRecord r : roster) {
            if (r.state == SoldierRecord.SoldierState.DEAD_CD) {
                r.state = SoldierRecord.SoldierState.RECALLED;
                r.entityUuid = null;
                r.hp = r.maxHp;
                r.reviveReadyEpochSec = 0L;
                r.lastUpdateTick = nowTick;
                cleared++;
            }
        }
        if (cleared > 0) {
            saveRoster(player, roster);
            SquadNetwork.syncAllyEntityIds(player);
        }
        return cleared;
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
        r.savedMaxHp = 0.0f;
        r.savedEffects.clear();
        r.effectSavedTick = 0L;
        int reviveCd = OriginClassHelper.getReviveCooldownSec(OriginClassHelper.getOrigin(owner));
        r.reviveReadyEpochSec = Instant.now().getEpochSecond() + reviveCd;
        saveRoster(owner, roster);
        SquadNetwork.syncAllyEntityIds(owner);
        owner.displayClientMessage(Component.literal("§c[Squad] " + r.name + " đã gục! Hồi sinh sau "
                + reviveCd + "s."), false);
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

    public static boolean setCombatStyle(ServerPlayer player, UUID soldierId, SoldierRecord.CombatStyle style) {
        List<SoldierRecord> roster = loadRoster(player);
        SoldierRecord r = findById(roster, soldierId);
        if (r == null) return false;
        r.combatStyle = (style != null) ? style : SoldierRecord.CombatStyle.STYLE_01;
        saveRoster(player, roster);
        syncActiveEntity(player, r);
        SquadNetwork.syncAllyEntityIds(player);
        return true;
    }

    public static boolean setTargetScope(ServerPlayer player, UUID soldierId, SoldierRecord.TargetScope scope) {
        List<SoldierRecord> roster = loadRoster(player);
        SoldierRecord r = findById(roster, soldierId);
        if (r == null) return false;
        r.targetScope = (scope != null) ? scope : SoldierRecord.TargetScope.HOSTILES_ONLY;
        saveRoster(player, roster);
        syncActiveEntity(player, r);
        return true;
    }

    public static int setAllTargetScope(ServerPlayer player, SoldierRecord.TargetScope scope) {
        SoldierRecord.TargetScope target = (scope != null) ? scope : SoldierRecord.TargetScope.HOSTILES_ONLY;
        List<SoldierRecord> roster = loadRoster(player);
        for (SoldierRecord r : roster) {
            r.targetScope = target;
            syncActiveEntity(player, r);
        }
        if (!roster.isEmpty()) {
            saveRoster(player, roster);
        }
        return roster.size();
    }

    public static boolean upgrade(ServerPlayer player, UUID soldierId, String track) {
        List<SoldierRecord> roster = loadRoster(player);
        SoldierRecord r = findById(roster, soldierId);
        if (r == null) return false;
        OriginClassHelper.OriginClass oc = OriginClassHelper.getOrigin(player);
        OriginClassHelper.OriginClass effClass = (oc != OriginClassHelper.OriginClass.NONE)
                ? oc
                : (r.combatStyle == SoldierRecord.CombatStyle.STYLE_03 ? OriginClassHelper.OriginClass.S3
                : (r.combatStyle == SoldierRecord.CombatStyle.STYLE_02 ? OriginClassHelper.OriginClass.S2
                : OriginClassHelper.OriginClass.S1));
        boolean ok = false;
        switch (track) {
            case "maxhp" -> {
                var cost = OriginClassHelper.getMaxHpCost(effClass, r.bonusHpLevels);
                if (cost != null && consumeCost(player, cost.items, cost.xpLevels)) {
                    r.bonusHpLevels++;
                    r.recalcMaxHp();
                    r.hp = Math.min(r.maxHp, r.hp + 1.0f);
                    ok = true;
                }
            }
            case "armor" -> {
                if (effClass == OriginClassHelper.OriginClass.S3) break;
                var next = findArmor(r.armorTier + 1);
                var cost = OriginClassHelper.getArmorCost(effClass, r.armorTier + 1);
                if (next != null && cost != null && consumeCost(player, cost.items, cost.xpLevels)) {
                    r.armorTier = next.tier;
                    if (r.combatStyle == SoldierRecord.CombatStyle.STYLE_02) {
                        equipRecordArmorToCustomGear(r, next);
                    }
                    r.recalcMaxHp();
                    r.hp = r.maxHp;
                    ok = true;
                }
            }
            case "weapon" -> {
                if (effClass == OriginClassHelper.OriginClass.S3) break;
                var next = findWeapon(r.weaponTier + 1);
                var cost = OriginClassHelper.getWeaponCost(effClass, r.weaponTier + 1);
                if (next != null && cost != null && consumeCost(player, cost.items, cost.xpLevels)) {
                    r.weaponTier = next.tier;
                    if (r.combatStyle == SoldierRecord.CombatStyle.STYLE_02) {
                        Item wItem = ForgeRegistries.ITEMS.getValue(new ResourceLocation(next.resolveItem(true)));
                        if (wItem != null) {
                            ItemStack wStack = new ItemStack(wItem);
                            if (r.sharpLevel > 0) wStack.enchant(Enchantments.SHARPNESS, r.sharpLevel);
                            r.customGear[0] = wStack;
                        }
                    }
                    ok = true;
                }
            }
            case "prot" -> {
                if (effClass == OriginClassHelper.OriginClass.S3) break;
                var cost = OriginClassHelper.getProtCost(effClass, r.protLevel + 1);
                if (cost != null && consumeCost(player, cost.items, cost.xpLevels)) {
                    r.protLevel++;
                    if (r.combatStyle == SoldierRecord.CombatStyle.STYLE_02) {
                        var curArm = findArmor(r.armorTier);
                        if (curArm != null) equipRecordArmorToCustomGear(r, curArm);
                    }
                    ok = true;
                }
            }
            case "sharp" -> {
                if (effClass == OriginClassHelper.OriginClass.S3) break;
                var cost = OriginClassHelper.getSharpCost(effClass, r.sharpLevel + 1);
                if (cost != null && consumeCost(player, cost.items, cost.xpLevels)) {
                    r.sharpLevel++;
                    if (r.combatStyle == SoldierRecord.CombatStyle.STYLE_02) {
                        var curWpn = findWeapon(r.weaponTier);
                        if (curWpn != null) {
                            Item wItem = ForgeRegistries.ITEMS.getValue(new ResourceLocation(curWpn.resolveItem(true)));
                            if (wItem != null) {
                                ItemStack wStack = new ItemStack(wItem);
                                wStack.enchant(Enchantments.SHARPNESS, r.sharpLevel);
                                r.customGear[0] = wStack;
                            }
                        }
                    }
                    ok = true;
                }
            }
            case "s3_unlock" -> {
                if (effClass != OriginClassHelper.OriginClass.S3 || r.s3Unlocked) break;
                var cost = OriginClassHelper.getS3UnlockCost();
                if (cost != null && consumeCost(player, cost.items, cost.xpLevels)) {
                    r.s3Unlocked = true;
                    ok = true;
                }
            }
            case "s3_step" -> {
                if (effClass != OriginClassHelper.OriginClass.S3) break;
                r.s3Unlocked = true;
                var cost = OriginClassHelper.getS3StepCost(r.s3StepLv + 1);
                if (cost != null && consumeCost(player, cost.items, cost.xpLevels)) {
                    r.s3StepLv++;
                    ok = true;
                }
            }
            case "s3_parry" -> {
                if (effClass != OriginClassHelper.OriginClass.S3) break;
                r.s3Unlocked = true;
                var cost = OriginClassHelper.getS3ParryCost(r.s3ParryLv + 1);
                if (cost != null && consumeCost(player, cost.items, cost.xpLevels)) {
                    r.s3ParryLv++;
                    ok = true;
                }
            }
            case "s3_speed" -> {
                if (effClass != OriginClassHelper.OriginClass.S3) break;
                r.s3Unlocked = true;
                var cost = OriginClassHelper.getS3SpeedCost(r.s3SpeedLv + 1);
                if (cost != null && consumeCost(player, cost.items, cost.xpLevels)) {
                    r.s3SpeedLv++;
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

    private static void equipRecordArmorToCustomGear(SoldierRecord r, SquadConfigLoader.ArmorTier arm) {
        String[] ids = {arm.helmet, arm.chestplate, arm.leggings, arm.boots};
        for (int i = 0; i < 4; i++) {
            Item it = ForgeRegistries.ITEMS.getValue(new ResourceLocation(ids[i]));
            if (it == null) continue;
            ItemStack st = new ItemStack(it);
            if (r.protLevel > 0) {
                st.enchant(Enchantments.ALL_DAMAGE_PROTECTION, r.protLevel);
                st.enchant(Enchantments.BLAST_PROTECTION, r.protLevel);
            }
            r.customGear[i + 1] = st;
        }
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

    public static int toggleArmorHide(ServerPlayer player, UUID soldierId, int bit) {
        List<SoldierRecord> roster = loadRoster(player);
        SoldierRecord r = findById(roster, soldierId);
        if (r == null) return 0;
        int cleanBit = bit & 0xF;
        if (cleanBit == 0) return r.armorHideMask;
        r.armorHideMask = (r.armorHideMask ^ cleanBit) & 0xF;
        saveRoster(player, roster);
        syncActiveEntity(player, r);
        SquadNetwork.syncAllyEntityIds(player);
        return r.armorHideMask;
    }

    public static String cycleSkin(ServerPlayer player, UUID soldierId, int delta) {
        List<SoldierRecord> roster = loadRoster(player);
        SoldierRecord r = findById(roster, soldierId);
        if (r == null) return "";
        String next = SquadSkinHelper.cycleSkin(r.skinFile, delta);
        if (next == null || next.isBlank()) return "";
        r.skinFile = next;
        saveRoster(player, roster);
        syncActiveEntity(player, r);
        return next;
    }

    private static boolean assignRandomSkinIfMissing(List<SoldierRecord> roster, SoldierRecord target) {
        if (target == null || (target.skinFile != null && !target.skinFile.isBlank())) return false;
        List<String> used = new ArrayList<>();
        if (roster != null) {
            for (SoldierRecord other : roster) {
                if (other != null && other != target && other.skinFile != null && !other.skinFile.isBlank()) {
                    used.add(other.skinFile);
                }
            }
        }
        String picked = SquadSkinHelper.pickRandomSkin(used);
        if (picked != null && !picked.isBlank()) {
            target.skinFile = picked;
            return true;
        }
        return false;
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
        boolean isStyle03 = (r.combatStyle == SoldierRecord.CombatStyle.STYLE_03);
        boolean isS3Unlocked = isStyle03;
        if (isStyle03) r.s3Unlocked = true;
        boolean isStyle02 = (r.combatStyle == SoldierRecord.CombatStyle.STYLE_02) || isS3Unlocked;
        if (isStyle02) {
            npc.addTag(TAG_STYLE_02);
        } else {
            npc.removeTag(TAG_STYLE_02);
        }
        if (isStyle03) {
            npc.addTag(TAG_STYLE_03);
        } else {
            npc.removeTag(TAG_STYLE_03);
        }
        npc.removeTag(TAG_S3_UNLOCKED);
        npc.removeTag(TAG_S3_ENDER);
        npc.removeTag(TAG_S3_PARRY_1);
        npc.removeTag(TAG_S3_PARRY_2);
        npc.removeTag(TAG_S3_PARRY_3);
        npc.removeTag(TAG_S3_SPD_1);
        npc.removeTag(TAG_S3_SPD_2);
        npc.removeTag(TAG_S3_SPD_3);
        if (isS3Unlocked) {
            npc.addTag(TAG_S3_UNLOCKED);
            if (r.s3StepLv >= 1) npc.addTag(TAG_S3_ENDER);
            if (r.s3ParryLv == 1) npc.addTag(TAG_S3_PARRY_1);
            else if (r.s3ParryLv == 2) npc.addTag(TAG_S3_PARRY_2);
            else if (r.s3ParryLv >= 3) npc.addTag(TAG_S3_PARRY_3);
            if (r.s3SpeedLv == 1) npc.addTag(TAG_S3_SPD_1);
            else if (r.s3SpeedLv == 2) npc.addTag(TAG_S3_SPD_2);
            else if (r.s3SpeedLv >= 3) npc.addTag(TAG_S3_SPD_3);
        }
        npc.removeTag(TAG_SCOPE_ALL);
        npc.removeTag(TAG_SCOPE_DEFENSIVE);
        if (r.targetScope == SoldierRecord.TargetScope.ALL) {
            npc.addTag(TAG_SCOPE_ALL);
        } else if (r.targetScope == SoldierRecord.TargetScope.DEFENSIVE) {
            npc.addTag(TAG_SCOPE_DEFENSIVE);
        }
        String prefix = (r.role == SoldierRecord.SoldierRole.BODYGUARD) ? "§b[HV] §f" : "§d[TT] §f";
        String styleSuffix = isStyle03 ? " §e[03]" : (isStyle02 ? " §6[02]" : "");
        npc.setCustomName(Component.literal(prefix + r.name + styleSuffix));
        npc.setCustomNameVisible(true);
        if (r.skinFile != null && !r.skinFile.isBlank()) {
            SquadSkinHelper.applySkinToNpc(npc, r.skinFile);
        }
        applyArmorHideTagsAndEasyNpc(npc, r.armorHideMask & 0xF);

        // Apply gear FIRST so armor/item maxHP attribute modifiers are active before clamping health!
        if (isStyle02 || isStyle03) {
            EquipmentSlot[] slots = {
                    EquipmentSlot.MAINHAND,
                    EquipmentSlot.HEAD,
                    EquipmentSlot.CHEST,
                    EquipmentSlot.LEGS,
                    EquipmentSlot.FEET
            };
            for (int i = 0; i < slots.length; i++) {
                ItemStack st = (r.customGear[i] != null) ? r.customGear[i].copy() : ItemStack.EMPTY;
                npc.setItemSlot(slots[i], st);
            }
            refreshEpicFightWeaponAI(npc);
        } else {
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

        AttributeInstance maxHp = npc.getAttribute(Attributes.MAX_HEALTH);
        if (maxHp != null) maxHp.setBaseValue(r.maxHp);
        if (isStyle02) {
            applyEasyNpcCustomGearArmor(npc);
        } else {
            var armor = findArmor(r.armorTier);
            if (armor != null && armor.armorPoints > 0.0f) {
                applyNpcArmorOverride(npc, armor.armorPoints);
            } else {
                clearNpcArmorOverride(npc);
            }
        }
        applyS2BaseArmorBonus(npc, r.combatStyle == SoldierRecord.CombatStyle.STYLE_02);
        float liveMaxHp = npc.getMaxHealth(); // Includes gear & Health Boost buff modifiers!
        float desiredHp = (npc.tickCount > 0) ? npc.getHealth() : r.hp;
        npc.setHealth(Math.max(1.0f, Math.min(liveMaxHp, desiredHp)));
        AttributeInstance spd = npc.getAttribute(Attributes.MOVEMENT_SPEED);
        if (spd != null) spd.setBaseValue(SquadConfigLoader.ROSTER.baseMoveSpeed);
    }

    public static void restoreSavedEffects(Mob npc, SoldierRecord r, long nowTick) {
        if (r.savedEffects.isEmpty()) return;
        long elapsed = (r.effectSavedTick > 0L && nowTick > r.effectSavedTick) ? (nowTick - r.effectSavedTick) : 0L;
        for (CompoundTag et : r.savedEffects) {
            MobEffectInstance eff = MobEffectInstance.load(et);
            if (eff == null) continue;
            if (eff.isInfiniteDuration()) {
                npc.addEffect(eff);
            } else {
                int remaining = eff.getDuration() - (int) Math.min(Integer.MAX_VALUE, elapsed);
                if (remaining > 0) {
                    npc.addEffect(new MobEffectInstance(
                            eff.getEffect(),
                            remaining,
                            eff.getAmplifier(),
                            eff.isAmbient(),
                            eff.isVisible(),
                            eff.showIcon()
                    ));
                }
            }
        }
        r.savedEffects.clear();
        r.effectSavedTick = 0L;
    }

    public static void applyS2BaseArmorBonus(Mob npc, boolean enable) {
        AttributeInstance arm = npc.getAttribute(Attributes.ARMOR);
        if (arm == null) return;
        arm.removeModifier(NPC_S2_BASE_ARMOR_UUID);
        if (enable) {
            arm.addPermanentModifier(new AttributeModifier(
                    NPC_S2_BASE_ARMOR_UUID,
                    "combat_ai_s2_base_armor",
                    5.0,
                    AttributeModifier.Operation.ADDITION
            ));
        }
    }

    public static void clearNpcArmorOverride(Mob npc) {
        AttributeInstance arm = npc.getAttribute(Attributes.ARMOR);
        if (arm != null) arm.removeModifier(NPC_ARMOR_OVERRIDE_UUID);
        AttributeInstance tough = npc.getAttribute(Attributes.ARMOR_TOUGHNESS);
        if (tough != null) tough.removeModifier(NPC_TOUGHNESS_OVERRIDE_UUID);
    }

    /**
     * EasyNPC does not propagate equipped armor slot modifiers into Attributes.ARMOR / ARMOR_TOUGHNESS.
     * Mirrors the exact ADDITION modifiers of the 4 equipped armor slots onto EasyNPC entities.
     */
    public static void applyEasyNpcCustomGearArmor(Mob npc) {
        clearNpcArmorOverride(npc);
        boolean isEasyNpc = npc.getEncodeId() != null && npc.getEncodeId().startsWith("easy_npc:");
        if (!isEasyNpc) return;
        double totalArmor = 0.0;
        double totalTough = 0.0;
        EquipmentSlot[] armorSlots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (EquipmentSlot slot : armorSlots) {
            ItemStack st = npc.getItemBySlot(slot);
            if (st.isEmpty()) continue;
            var mods = st.getAttributeModifiers(slot);
            for (AttributeModifier m : mods.get(Attributes.ARMOR)) {
                if (m.getOperation() == AttributeModifier.Operation.ADDITION) totalArmor += m.getAmount();
            }
            for (AttributeModifier m : mods.get(Attributes.ARMOR_TOUGHNESS)) {
                if (m.getOperation() == AttributeModifier.Operation.ADDITION) totalTough += m.getAmount();
            }
        }
        AttributeInstance arm = npc.getAttribute(Attributes.ARMOR);
        if (arm != null && Math.abs(totalArmor) > 0.001) {
            arm.addPermanentModifier(new AttributeModifier(
                    NPC_ARMOR_OVERRIDE_UUID,
                    "combat_ai_npc_armor_override",
                    totalArmor,
                    AttributeModifier.Operation.ADDITION
            ));
        }
        AttributeInstance tough = npc.getAttribute(Attributes.ARMOR_TOUGHNESS);
        if (tough != null && Math.abs(totalTough) > 0.001) {
            tough.addPermanentModifier(new AttributeModifier(
                    NPC_TOUGHNESS_OVERRIDE_UUID,
                    "combat_ai_npc_toughness_override",
                    totalTough,
                    AttributeModifier.Operation.ADDITION
            ));
        }
    }

    public static void applyNpcArmorOverride(Mob npc, float targetArmorPoints) {
        clearNpcArmorOverride(npc);
        AttributeInstance arm = npc.getAttribute(Attributes.ARMOR);
        if (arm == null) return;
        // EasyNPC does not propagate equipped armor slot modifiers into Attributes.ARMOR,
        // so only subtract slot modifiers for entities that do (e.g. vanilla/guardvillagers).
        double expected = arm.getBaseValue();
        boolean isEasyNpc = npc.getEncodeId() != null && npc.getEncodeId().startsWith("easy_npc:");
        if (!isEasyNpc) {
            EquipmentSlot[] armorSlots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
            for (EquipmentSlot slot : armorSlots) {
                ItemStack st = npc.getItemBySlot(slot);
                if (st.isEmpty()) continue;
                for (AttributeModifier mod : st.getAttributeModifiers(slot).get(Attributes.ARMOR)) {
                    if (mod.getOperation() == AttributeModifier.Operation.ADDITION) {
                        expected += mod.getAmount();
                    }
                }
            }
        }
        double delta = targetArmorPoints - expected;
        if (Math.abs(delta) > 0.001) {
            arm.addPermanentModifier(new AttributeModifier(
                    NPC_ARMOR_OVERRIDE_UUID,
                    "combat_ai_npc_armor_override",
                    delta,
                    AttributeModifier.Operation.ADDITION
            ));
        }
    }

    public static void refreshEpicFightWeaponAI(Mob npc) {
        try {
            LivingEntityPatch<?> patch = EpicFightCapabilities.getEntityPatch(npc, LivingEntityPatch.class);
            if (patch instanceof HumanoidMobPatch<?> hp) {
                hp.setAIAsInfantry(false);
            }
        } catch (Throwable ignored) {}
    }

    private static void equip(Mob npc, EquipmentSlot slot, String itemId, int enchantLvl, boolean isWeapon) {
        Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(itemId));
        if (item == null) return;
        ItemStack stack = new ItemStack(item);
        if (enchantLvl > 0) {
            if (isWeapon) {
                stack.enchant(Enchantments.SHARPNESS, enchantLvl);
            } else {
                stack.enchant(Enchantments.ALL_DAMAGE_PROTECTION, enchantLvl);
                stack.enchant(Enchantments.BLAST_PROTECTION, enchantLvl);
            }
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

    private static void applyArmorHideTagsAndEasyNpc(Mob npc, int mask) {
        setTagFlag(npc, TAG_HIDE_HEAD, (mask & 1) != 0);
        setTagFlag(npc, TAG_HIDE_CHEST, (mask & 2) != 0);
        setTagFlag(npc, TAG_HIDE_LEGS, (mask & 4) != 0);
        setTagFlag(npc, TAG_HIDE_FEET, (mask & 8) != 0);
        try {
            Object modelData = npc.getClass().getMethod("getEasyNPCModelData").invoke(npc);
            if (modelData != null) {
                Method setVis = null;
                for (Method m : modelData.getClass().getMethods()) {
                    if (m.getName().equals("setModelPartVisibility") && m.getParameterCount() == 2
                            && m.getParameterTypes()[0] == EquipmentSlot.class
                            && m.getParameterTypes()[1] == boolean.class) {
                        setVis = m;
                        break;
                    }
                }
                if (setVis != null) {
                    setVis.invoke(modelData, EquipmentSlot.HEAD, (mask & 1) == 0);
                    setVis.invoke(modelData, EquipmentSlot.CHEST, (mask & 2) == 0);
                    setVis.invoke(modelData, EquipmentSlot.LEGS, (mask & 4) == 0);
                    setVis.invoke(modelData, EquipmentSlot.FEET, (mask & 8) == 0);
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void setTagFlag(Mob npc, String tag, boolean on) {
        if (on) npc.addTag(tag);
        else npc.removeTag(tag);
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
            // Enable physical collision pushing & projectile hits (EasyNPC defaults all InteractionAttributes to false!)
            Object ia = ea.getClass().getMethod("getInteractionAttributes").invoke(ea);
            if (ia != null) {
                ia = ia.getClass().getMethod("withIsPushable", boolean.class).invoke(ia, true);
                ia = ia.getClass().getMethod("withPushEntities", boolean.class).invoke(ia, true);
                ia = ia.getClass().getMethod("withCanBeHitByProjectile", boolean.class).invoke(ia, true);
                for (Method m : ea.getClass().getMethods()) {
                    if (m.getName().equals("setInteractionAttributes") && m.getParameterCount() == 1) { m.invoke(ea, ia); break; }
                }
            }
            for (Method m : npc.getClass().getMethods()) {
                if (m.getName().equals("setEntityAttributes") && m.getParameterCount() == 1) { m.invoke(npc, ea); break; }
            }
        } catch (Throwable ignored) {}
    }
}
