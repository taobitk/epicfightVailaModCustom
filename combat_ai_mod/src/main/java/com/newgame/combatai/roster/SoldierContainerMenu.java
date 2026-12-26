package com.newgame.combatai.roster;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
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
 *   Slots 0..2: Food   (filtered to consumables.json type="food", Bigger Stacks up to 9999)
 *   Slots 3..5: Drink  (filtered to type="drink", up to 9999)
 *   Slots 6..8: Splash (filtered to type="splash", up to 9999)
 *   Slots 9..35:  Player main inventory (3x9)
 *   Slots 36..44: Player hotbar (1x9)
 */
public class SoldierContainerMenu extends AbstractContainerMenu {
    public static final int CHEST_SIZE = 9;
    public static final int BIG_STACK_LIMIT = 9999;

    public final UUID soldierId;
    public final SimpleContainer chest;
    public final boolean isClient;

    // Synced display snapshot for the inner screen (updated on open & after upgrades)
    public String name;
    public String role;
    public String state;
    public float hp, maxHp, damage;
    public long reviveSecLeft;
    public int armorTier, weaponTier, protLevel, sharpLevel;
    public int entityId; // -1 if recalled/dead

    private final Player player;

    public static SoldierContainerMenu fromNetwork(int windowId, Inventory inv, FriendlyByteBuf buf) {
        UUID id = buf.readUUID();
        String name = buf.readUtf(32);
        String role = buf.readUtf(16);
        String state = buf.readUtf(16);
        float hp = buf.readFloat();
        float maxHp = buf.readFloat();
        float damage = buf.readFloat();
        long reviveSec = buf.readVarLong();
        int armor = buf.readVarInt();
        int weapon = buf.readVarInt();
        int prot = buf.readVarInt();
        int sharp = buf.readVarInt();
        int entId = buf.readVarInt();
        SimpleContainer c = new SimpleContainer(CHEST_SIZE);
        for (int i = 0; i < CHEST_SIZE; i++) {
            ItemStack st = buf.readItem();
            int bigCnt = buf.readVarInt();
            if (!st.isEmpty() && bigCnt > 0) st.setCount(bigCnt);
            c.setItem(i, st);
        }
        return new SoldierContainerMenu(windowId, inv, id, c, true, name, role, state, hp, maxHp, damage,
                reviveSec, armor, weapon, prot, sharp, entId);
    }

    public static void writeOpenData(FriendlyByteBuf buf, ServerPlayer sp, SoldierRecord r) {
        long nowSec = Instant.now().getEpochSecond();
        int entId = -1;
        if (r.entityUuid != null) {
            var e = sp.serverLevel().getEntity(r.entityUuid);
            if (e != null && e.isAlive()) entId = e.getId();
        }
        buf.writeUUID(r.id);
        buf.writeUtf(r.name, 32);
        buf.writeUtf(r.role.name(), 16);
        buf.writeUtf(r.state.name(), 16);
        buf.writeFloat(r.hp);
        buf.writeFloat(r.maxHp);
        buf.writeFloat(r.calcAttackDamage());
        buf.writeVarLong(r.reviveSecondsLeft(nowSec));
        buf.writeVarInt(r.armorTier);
        buf.writeVarInt(r.weaponTier);
        buf.writeVarInt(r.protLevel);
        buf.writeVarInt(r.sharpLevel);
        buf.writeVarInt(entId);

        SimpleContainer c = buildContainerFromRecord(r);
        for (int i = 0; i < CHEST_SIZE; i++) {
            ItemStack st = c.getItem(i);
            buf.writeItem(st);
            buf.writeVarInt(st.isEmpty() ? 0 : st.getCount());
        }
    }

    public static SimpleContainer buildContainerFromRecord(SoldierRecord r) {
        SimpleContainer c = new SimpleContainer(CHEST_SIZE);
        fillGroup(c, 0, r.foods);
        fillGroup(c, 3, r.drinks);
        fillGroup(c, 6, r.splashes);
        return c;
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

    public SoldierContainerMenu(int windowId, Inventory inv, UUID soldierId, SimpleContainer chest, boolean isClient,
                                String name, String role, String state, float hp, float maxHp, float damage,
                                long reviveSecLeft, int armorTier, int weaponTier, int protLevel, int sharpLevel, int entityId) {
        super(SquadMenus.SOLDIER_MENU.get(), windowId);
        this.player = inv.player;
        this.soldierId = soldierId;
        this.chest = chest;
        this.isClient = isClient;
        this.name = name;
        this.role = role;
        this.state = state;
        this.hp = hp;
        this.maxHp = maxHp;
        this.damage = damage;
        this.reviveSecLeft = reviveSecLeft;
        this.armorTier = armorTier;
        this.weaponTier = weaponTier;
        this.protLevel = protLevel;
        this.sharpLevel = sharpLevel;
        this.entityId = entityId;

        // 9 filtered consumable slots (Bigger Stacks supported up to 9999/slot)
        // Row at y = 104: [Food x3] (8,26,44)  [Drink x3] (68,86,104)  [Splash x3] (128,146,164)
        for (int i = 0; i < 3; i++) {
            this.addSlot(new FilteredConsumableSlot(chest, i, 8 + i * 18, 104, "food"));
        }
        for (int i = 0; i < 3; i++) {
            this.addSlot(new FilteredConsumableSlot(chest, 3 + i, 68 + i * 18, 104, "drink"));
        }
        for (int i = 0; i < 3; i++) {
            this.addSlot(new FilteredConsumableSlot(chest, 6 + i, 128 + i * 18, 104, "splash"));
        }

        // Player inventory (3x9) at x=14, y=132
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(inv, col + row * 9 + 9, 14 + col * 18, 132 + row * 18));
            }
        }
        // Hotbar (1x9) at x=14, y=190
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(inv, col, 14 + col * 18, 190));
        }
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
        SquadRosterManager.saveRoster(sp, roster);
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

        if (index < CHEST_SIZE) {
            if (!this.moveItemStackTo(stack, CHEST_SIZE, this.slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else {
            String t = typeOfStack(stack);
            if (t == null) return ItemStack.EMPTY; // Block invalid items on Shift-click too!
            int start = "food".equals(t) ? 0 : ("drink".equals(t) ? 3 : 6);
            if (!this.moveItemStackTo(stack, start, start + 3, false)) {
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
            return BIG_STACK_LIMIT; // Supports Bigger Stacks natively!
        }

        @Override
        public int getMaxStackSize(ItemStack stack) {
            return Math.max(BIG_STACK_LIMIT, stack.getMaxStackSize());
        }
    }
}
