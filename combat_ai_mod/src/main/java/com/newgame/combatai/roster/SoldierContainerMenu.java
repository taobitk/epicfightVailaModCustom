package com.newgame.combatai.roster;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Native Forge container menu for a single soldier:
 *   Slots 0..2:   Food   (filtered to consumables.json type="food", Bigger Stacks up to 9999)
 *   Slots 3..5:   Drink  (filtered to type="drink", up to 9999)
 *   Slots 6..8:   Splash (filtered to type="splash", up to 9999)
 *   Slots 9..13:  Custom gear slots for STYLE_02 (MAINHAND, HEAD, CHEST, LEGS, FEET; inactive on STYLE_01)
 *   Slots 14..40: Player main inventory (3x9)
 *   Slots 41..49: Player hotbar (1x9)
 */
public class SoldierContainerMenu extends AbstractContainerMenu {
    public static final int CHEST_SIZE = 9;
    public static final int GEAR_SIZE = 5;
    public static final int TOTAL_SOLDIER_SLOTS = CHEST_SIZE + GEAR_SIZE;
    public static final int BIG_STACK_LIMIT = 9999;

    public final UUID soldierId;
    public final SimpleContainer chest;
    public final SimpleContainer gear;
    public final boolean isClient;

    // Synced display snapshot for the inner screen (updated on open & after upgrades)
    public String name;
    public String role;
    public String combatStyle;
    public String targetScope;
    public String state;
    public float hp, maxHp, damage;
    public long reviveSecLeft;
    public int armorTier, weaponTier, protLevel, sharpLevel, bonusHpLevels;
    public int s2ParryLv;
    public boolean s3Unlocked;
    public int s3StepLv, s3ParryLv, s3SpeedLv;
    public int entityId; // -1 if recalled/dead
    public String originClass;
    public boolean testSwapAllowed;
    public String skinFile;
    public int skinIndex;
    public int skinCount;
    public int armorHideMask;

    private final Player player;

    public static SoldierContainerMenu fromNetwork(int windowId, Inventory inv, FriendlyByteBuf buf) {
        UUID id = buf.readUUID();
        String name = buf.readUtf(32);
        String role = buf.readUtf(16);
        String style = buf.readUtf(16);
        String scope = buf.readUtf(16);
        String state = buf.readUtf(16);
        float hp = buf.readFloat();
        float maxHp = buf.readFloat();
        float damage = buf.readFloat();
        long reviveSec = buf.readVarLong();
        int armor = buf.readVarInt();
        int weapon = buf.readVarInt();
        int prot = buf.readVarInt();
        int sharp = buf.readVarInt();
        int bonusHp = buf.readVarInt();
        int s2ParryLv = buf.readVarInt();
        boolean s3Unlocked = buf.readBoolean();
        int s3StepLv = buf.readVarInt();
        int s3ParryLv = buf.readVarInt();
        int s3SpeedLv = buf.readVarInt();
        int entId = buf.readVarInt();
        String originClass = buf.readUtf(8);
        boolean testSwap = buf.readBoolean();
        String skinFile = buf.readUtf(64);
        int skinIndex = buf.readVarInt();
        int skinCount = buf.readVarInt();
        int armorHideMask = buf.readVarInt() & 0xF;
        SimpleContainer c = new SimpleContainer(CHEST_SIZE);
        for (int i = 0; i < CHEST_SIZE; i++) {
            ItemStack st = buf.readItem();
            int bigCnt = buf.readVarInt();
            if (!st.isEmpty() && bigCnt > 0) st.setCount(bigCnt);
            c.setItem(i, st);
        }
        SimpleContainer g = new SimpleContainer(GEAR_SIZE);
        for (int i = 0; i < GEAR_SIZE; i++) {
            g.setItem(i, buf.readItem());
        }
        return new SoldierContainerMenu(windowId, inv, id, c, g, true, name, role, style, scope, state, hp, maxHp, damage,
                reviveSec, armor, weapon, prot, sharp, bonusHp, s2ParryLv, s3Unlocked, s3StepLv, s3ParryLv, s3SpeedLv, entId, originClass, testSwap,
                skinFile, skinIndex, skinCount, armorHideMask);
    }

    public static void writeOpenData(FriendlyByteBuf buf, ServerPlayer sp, SoldierRecord r) {
        long nowSec = Instant.now().getEpochSecond();
        int entId = -1;
        float dispHp = r.hp;
        float dispMaxHp = (r.savedMaxHp > r.maxHp) ? r.savedMaxHp : r.maxHp;
        if (r.entityUuid != null) {
            var e = sp.serverLevel().getEntity(r.entityUuid);
            if (e instanceof net.minecraft.world.entity.Mob m && m.isAlive()) {
                entId = m.getId();
                dispHp = m.getHealth();
                dispMaxHp = m.getMaxHealth();
            }
        }
        buf.writeUUID(r.id);
        buf.writeUtf(r.name, 32);
        buf.writeUtf(r.role.name(), 16);
        buf.writeUtf(r.combatStyle.name(), 16);
        buf.writeUtf(r.targetScope.name(), 16);
        buf.writeUtf(r.state.name(), 16);
        buf.writeFloat(dispHp);
        buf.writeFloat(dispMaxHp);
        buf.writeFloat(r.calcAttackDamage());
        buf.writeVarLong(r.reviveSecondsLeft(nowSec));
        buf.writeVarInt(r.armorTier);
        buf.writeVarInt(r.weaponTier);
        buf.writeVarInt(r.protLevel);
        buf.writeVarInt(r.sharpLevel);
        buf.writeVarInt(r.bonusHpLevels);
        buf.writeVarInt(r.s2ParryLv);
        buf.writeBoolean(r.combatStyle == SoldierRecord.CombatStyle.STYLE_03 || r.s3Unlocked);
        buf.writeVarInt(r.s3StepLv);
        buf.writeVarInt(r.s3ParryLv);
        buf.writeVarInt(r.s3SpeedLv);
        buf.writeVarInt(entId);
        buf.writeUtf(OriginClassHelper.getOrigin(sp).name(), 8);
        buf.writeBoolean(OriginClassHelper.isTestSwapEnabled(sp));
        var skins = SquadSkinHelper.listAvailableSkins();
        buf.writeUtf(r.skinFile != null ? r.skinFile : "", 64);
        buf.writeVarInt(SquadSkinHelper.indexOfSkin(skins, r.skinFile));
        buf.writeVarInt(skins.size());
        buf.writeVarInt(r.armorHideMask & 0xF);

        SimpleContainer c = buildContainerFromRecord(r);
        for (int i = 0; i < CHEST_SIZE; i++) {
            ItemStack st = c.getItem(i);
            buf.writeItem(st);
            buf.writeVarInt(st.isEmpty() ? 0 : st.getCount());
        }
        SimpleContainer g = buildGearFromRecord(r);
        for (int i = 0; i < GEAR_SIZE; i++) {
            buf.writeItem(g.getItem(i));
        }
    }

    public static SimpleContainer buildContainerFromRecord(SoldierRecord r) {
        SimpleContainer c = new SimpleContainer(CHEST_SIZE);
        fillGroup(c, 0, r.foods);
        fillGroup(c, 3, r.drinks);
        fillGroup(c, 6, r.splashes);
        return c;
    }

    public static SimpleContainer buildGearFromRecord(SoldierRecord r) {
        SimpleContainer g = new SimpleContainer(GEAR_SIZE);
        for (int i = 0; i < GEAR_SIZE; i++) {
            ItemStack st = r.customGear[i];
            g.setItem(i, (st != null && !st.isEmpty()) ? st.copy() : ItemStack.EMPTY);
        }
        return g;
    }

    private static void fillGroup(SimpleContainer c, int startIdx, Map<String, Integer> map) {
        int slot = 0;
        for (Map.Entry<String, Integer> e : map.entrySet()) {
            if (slot >= 3 || e.getValue() <= 0) break;
            Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(e.getKey()));
            if (item == null) continue;
            c.setItem(startIdx + slot, new ItemStack(item, e.getValue()));
            slot++;
        }
    }

    public SoldierContainerMenu(int windowId, Inventory inv, UUID soldierId, SimpleContainer chest, SimpleContainer gear,
                                boolean isClient, String name, String role, String combatStyle, String targetScope, String state,
                                float hp, float maxHp, float damage, long reviveSecLeft,
                                int armorTier, int weaponTier, int protLevel, int sharpLevel, int bonusHpLevels,
                                int s2ParryLv,
                                boolean s3Unlocked, int s3StepLv, int s3ParryLv, int s3SpeedLv,
                                int entityId, String originClass, boolean testSwapAllowed,
                                String skinFile, int skinIndex, int skinCount, int armorHideMask) {
        super(SquadMenus.SOLDIER_MENU.get(), windowId);
        this.player = inv.player;
        this.soldierId = soldierId;
        this.chest = chest;
        this.gear = gear;
        this.isClient = isClient;
        this.name = name;
        this.role = role;
        this.combatStyle = (combatStyle != null && !combatStyle.isEmpty()) ? combatStyle : "STYLE_01";
        this.targetScope = (targetScope != null && !targetScope.isEmpty()) ? targetScope : "HOSTILES_ONLY";
        this.state = state;
        this.hp = hp;
        this.maxHp = maxHp;
        this.damage = damage;
        this.reviveSecLeft = reviveSecLeft;
        this.armorTier = armorTier;
        this.weaponTier = weaponTier;
        this.protLevel = protLevel;
        this.sharpLevel = sharpLevel;
        this.bonusHpLevels = bonusHpLevels;
        this.s2ParryLv = s2ParryLv;
        this.s3Unlocked = s3Unlocked;
        this.s3StepLv = s3StepLv;
        this.s3ParryLv = s3ParryLv;
        this.s3SpeedLv = s3SpeedLv;
        this.entityId = entityId;
        this.originClass = (originClass != null && !originClass.isEmpty()) ? originClass : "NONE";
        this.testSwapAllowed = testSwapAllowed;
        this.skinFile = skinFile != null ? skinFile : "";
        this.skinIndex = skinIndex;
        this.skinCount = skinCount;
        this.armorHideMask = armorHideMask & 0xF;

        // Notify menu when custom gear changes directly on the SimpleContainer
        this.gear.addListener(this::slotsChanged);

        // 9 filtered consumable slots (Bigger Stacks supported up to 9999/slot)
        for (int i = 0; i < 3; i++) {
            this.addSlot(new FilteredConsumableSlot(chest, i, 28 + i * 18, 118, "food"));
        }
        for (int i = 0; i < 3; i++) {
            this.addSlot(new FilteredConsumableSlot(chest, 3 + i, 108 + i * 18, 118, "drink"));
        }
        for (int i = 0; i < 3; i++) {
            this.addSlot(new FilteredConsumableSlot(chest, 6 + i, 188 + i * 18, 118, "splash"));
        }

        // 5 interactive gear slots (active only on STYLE_03; read-only display on STYLE_01/02; menu indices 9..13)
        this.addSlot(new GearSlot(gear, 0, 10, 58, EquipmentSlot.MAINHAND));
        this.addSlot(new GearSlot(gear, 1, 32, 38, EquipmentSlot.HEAD));
        this.addSlot(new GearSlot(gear, 2, 32, 78, EquipmentSlot.CHEST));
        this.addSlot(new GearSlot(gear, 3, 114, 38, EquipmentSlot.LEGS));
        this.addSlot(new GearSlot(gear, 4, 114, 78, EquipmentSlot.FEET));

        // Player inventory (3x9) centered at x=47, y=148 (indices 14..40)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(inv, col + row * 9 + 9, 47 + col * 18, 148 + row * 18));
            }
        }
        // Hotbar (1x9) centered at x=47, y=206 (indices 41..49)
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(inv, col, 47 + col * 18, 206));
        }
    }

    public boolean isStyle02() {
        return "STYLE_02".equals(this.combatStyle) || "STYLE_03".equals(this.combatStyle);
    }

    public boolean isStyle03() {
        return "STYLE_03".equals(this.combatStyle);
    }

    public static String typeOfStack(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (key == null) return null;
        SquadConfigLoader.ConsumableEntry entry = SquadConfigLoader.findConsumable(key.toString());
        return entry != null ? entry.type : null;
    }

    public void persistChestToRecord() {
        if (isClient || !(player instanceof ServerPlayer sp)) return;
        List<SoldierRecord> roster = SquadRosterManager.loadRoster(sp);
        SoldierRecord r = SquadRosterManager.findById(roster, soldierId);
        if (r == null) return;
        r.foods.clear();
        r.drinks.clear();
        r.splashes.clear();
        for (int i = 0; i < CHEST_SIZE; i++) {
            ItemStack st = chest.getItem(i);
            if (st.isEmpty()) continue;
            ResourceLocation key = ForgeRegistries.ITEMS.getKey(st.getItem());
            if (key == null) continue;
            String t = i < 3 ? "food" : (i < 6 ? "drink" : "splash");
            r.addItem(t, key.toString(), st.getCount());
        }
        boolean syncGear = (r.combatStyle == SoldierRecord.CombatStyle.STYLE_03);
        if (syncGear) {
            for (int i = 0; i < GEAR_SIZE; i++) {
                ItemStack st = gear.getItem(i);
                r.customGear[i] = st.isEmpty() ? ItemStack.EMPTY : st.copy();
            }
        }
        SquadRosterManager.saveRoster(sp, roster);
        if (syncGear) {
            SquadRosterManager.syncActiveEntity(sp, r);
        }
    }

    @Override
    public void removed(Player p) {
        super.removed(p);
        persistChestToRecord();
    }

    @Override
    public void slotsChanged(Container c) {
        super.slotsChanged(c);
        persistChestToRecord();
    }

    @Override
    public boolean stillValid(Player p) {
        return p.isAlive();
    }

    @Override
    public ItemStack quickMoveStack(Player p, int index) {
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();

        if (index < TOTAL_SOLDIER_SLOTS) {
            if (!this.moveItemStackTo(stack, TOTAL_SOLDIER_SLOTS, this.slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else {
            String t = typeOfStack(stack);
            if (t != null) {
                int start = "food".equals(t) ? 0 : ("drink".equals(t) ? 3 : 6);
                if (!this.moveItemStackTo(stack, start, start + 3, false)) {
                    return ItemStack.EMPTY;
                }
            } else if (isStyle03()) {
                boolean moved = false;
                for (int gi = CHEST_SIZE; gi < TOTAL_SOLDIER_SLOTS; gi++) {
                    Slot gs = this.slots.get(gi);
                    if (gs.isActive() && !gs.hasItem() && gs.mayPlace(stack)) {
                        if (this.moveItemStackTo(stack, gi, gi + 1, false)) {
                            moved = true;
                            break;
                        }
                    }
                }
                if (!moved) return ItemStack.EMPTY;
            } else {
                return ItemStack.EMPTY;
            }
        }

        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        persistChestToRecord();
        return copy;
    }

    public static class FilteredConsumableSlot extends Slot {
        public final String allowedType;

        public FilteredConsumableSlot(Container container, int index, int x, int y, String allowedType) {
            super(container, index, x, y);
            this.allowedType = allowedType;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return allowedType.equals(typeOfStack(stack));
        }

        @Override
        public int getMaxStackSize() {
            return BIG_STACK_LIMIT;
        }

        @Override
        public int getMaxStackSize(ItemStack stack) {
            return Math.max(BIG_STACK_LIMIT, stack.getMaxStackSize());
        }
    }

    public class GearSlot extends Slot {
        public final EquipmentSlot equipSlot;

        public GearSlot(Container container, int index, int x, int y, EquipmentSlot equipSlot) {
            super(container, index, x, y);
            this.equipSlot = equipSlot;
        }

        @Override
        public boolean isActive() {
            return SoldierContainerMenu.this.isStyle03();
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            if (!SoldierContainerMenu.this.isStyle03() || stack.isEmpty()) return false;
            if (equipSlot == EquipmentSlot.MAINHAND) {
                return true; // Allow hotswapping ANY vanilla or modded weapon!
            }
            return stack.canEquip(equipSlot, player);
        }

        @Override
        public boolean mayPickup(Player p) {
            return SoldierContainerMenu.this.isStyle03();
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }
    }
}
