package com.newgame.combatai.squad;

import net.minecraft.core.NonNullList;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Field;

/**
 * Client-side helper used by ArmorHideMixin to temporarily hide individual armor slots
 * during Epic Fight's WearableItemLayer render pass without mutating real equipped gear.
 * Lives outside com.newgame.combatai.mixin.* to satisfy Mixin classloading rules.
 */
public final class ArmorHideHelper {
    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD
    };
    private static final int[] SLOT_BITS = { 8, 4, 2, 1 };
    private static Field armorItemsField = null;
    private static boolean fieldLookedUp = false;
    private static final ThreadLocal<HiddenState> ACTIVE_STATE = new ThreadLocal<>();

    private ArmorHideHelper() {}

    private static final class HiddenState {
        final NonNullList<ItemStack> list;
        final ItemStack[] saved = new ItemStack[4];
        final boolean[] replaced = new boolean[4];

        HiddenState(NonNullList<ItemStack> list) {
            this.list = list;
        }
    }

    private static Field getArmorItemsField() {
        if (!fieldLookedUp) {
            fieldLookedUp = true;
            try {
                Field f = Mob.class.getDeclaredField("f_21351_");
                f.setAccessible(true);
                armorItemsField = f;
            } catch (NoSuchFieldException ignored) {
                try {
                    Field f = Mob.class.getDeclaredField("armorItems");
                    f.setAccessible(true);
                    armorItemsField = f;
                } catch (Throwable ignored2) {}
            } catch (Throwable ignored) {}
        }
        return armorItemsField;
    }

    /** Returns true if the entire WearableItemLayer render pass should be canceled. */
    @SuppressWarnings("unchecked")
    public static boolean beginHidePass(LivingEntity entity) {
        if (entity == null) return false;
        int mask = SquadClientHooks.getSyncedArmorHideMask(entity.getId());
        if (mask == 0) return false;
        if ((mask & 0xF) == 0xF) return true;
        if (!(entity instanceof Mob mob)) return false;
        Field f = getArmorItemsField();
        if (f == null) return false;
        try {
            NonNullList<ItemStack> armorList = (NonNullList<ItemStack>) f.get(mob);
            if (armorList == null || armorList.size() < 4) return false;
            HiddenState state = null;
            for (int i = 0; i < 4; i++) {
                if ((mask & SLOT_BITS[i]) == 0) continue;
                int idx = ARMOR_SLOTS[i].getIndex();
                if (idx < 0 || idx >= armorList.size()) continue;
                ItemStack cur = armorList.get(idx);
                if (cur.isEmpty()) continue;
                if (state == null) state = new HiddenState(armorList);
                state.saved[idx] = cur;
                state.replaced[idx] = true;
                armorList.set(idx, ItemStack.EMPTY);
            }
            if (state != null) {
                ACTIVE_STATE.set(state);
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public static void endHidePass() {
        HiddenState state = ACTIVE_STATE.get();
        if (state == null) return;
        ACTIVE_STATE.remove();
        for (int idx = 0; idx < 4; idx++) {
            if (state.replaced[idx]) {
                state.list.set(idx, state.saved[idx]);
            }
        }
    }
}
