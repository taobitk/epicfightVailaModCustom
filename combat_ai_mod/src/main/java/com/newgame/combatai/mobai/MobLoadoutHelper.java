package com.newgame.combatai.mobai;

import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Virtual utility loadout & safe temporary hand-swapper for Siege v2 mobs.
 * - Saves the mob's real equipped item & drop chance into NBT before swapping.
 * - Uses OFFHAND for bow/crossbow users (Skeletons) so ranged AI is never disrupted.
 * - Forces dropChance = 0.0f while swapped and restores original item on expiry/stop/death.
 */
public final class MobLoadoutHelper {
    public static final String TAG_SWAPPED = "hs_swap_tag";
    public static final String NBT_ACTIVE = "hs_swap_active";
    public static final String NBT_SLOT = "hs_swap_slot";
    public static final String NBT_SAVED_ITEM = "hs_swap_saved_item";
    public static final String NBT_SAVED_DROP = "hs_swap_saved_drop";
    public static final String NBT_UNTIL = "hs_swap_until";

    private static java.lang.reflect.Field handDropField = null;
    private static boolean handDropLookedUp = false;
    private static java.lang.reflect.Field handItemsField = null;
    private static boolean handItemsLookedUp = false;

    /**
     * Writes directly into Mob.handItems on AbstractSkeleton to avoid AbstractSkeleton.setItemSlot()
     * calling reassessWeaponGoal() during GoalSelector.tick() (which causes ConcurrentModificationException
     * and overwrites the 64-block RangedBowAttackGoal). LivingEntity.detectEquipmentUpdates() syncs it cleanly.
     */
    @SuppressWarnings("unchecked")
    private static boolean setHandItemSafe(Mob mob, EquipmentSlot slot, ItemStack stack) {
        if (mob instanceof AbstractSkeleton) {
            if (!handItemsLookedUp) {
                handItemsLookedUp = true;
                try {
                    java.lang.reflect.Field f = Mob.class.getDeclaredField("f_21350_");
                    f.setAccessible(true);
                    handItemsField = f;
                } catch (NoSuchFieldException ignored) {
                    try {
                        java.lang.reflect.Field f = Mob.class.getDeclaredField("handItems");
                        f.setAccessible(true);
                        handItemsField = f;
                    } catch (Throwable ignored2) {}
                } catch (Throwable ignored) {}
            }
            if (handItemsField != null) {
                try {
                    NonNullList<ItemStack> items = (NonNullList<ItemStack>) handItemsField.get(mob);
                    int idx = slot.getIndex();
                    if (items != null && idx >= 0 && idx < items.size()) {
                        items.set(idx, stack);
                        return true;
                    }
                } catch (Throwable ignored) {}
            }
            // Never fall back to setItemSlot on AbstractSkeleton inside GoalSelector.tick()
            return false;
        }
        mob.setItemSlot(slot, stack);
        return true;
    }

    private static float getHandDropChance(Mob mob, EquipmentSlot slot) {
        if (!handDropLookedUp) {
            handDropLookedUp = true;
            try {
                java.lang.reflect.Field f = Mob.class.getDeclaredField("f_21347_");
                f.setAccessible(true);
                handDropField = f;
            } catch (NoSuchFieldException ignored) {
                try {
                    java.lang.reflect.Field f = Mob.class.getDeclaredField("handDropChances");
                    f.setAccessible(true);
                    handDropField = f;
                } catch (Throwable ignored2) {}
            } catch (Throwable ignored) {}
        }
        if (handDropField != null) {
            try {
                float[] arr = (float[]) handDropField.get(mob);
                int idx = slot.getIndex();
                if (arr != null && idx >= 0 && idx < arr.length) return arr[idx];
            } catch (Throwable ignored) {}
        }
        return 0.085f;
    }

    private MobLoadoutHelper() {}

    public static EquipmentSlot chooseSwapSlot(Mob mob) {
        return MobAiBlacklist.isRangedBowUser(mob) ? EquipmentSlot.OFFHAND : EquipmentSlot.MAINHAND;
    }

    public static boolean isSwapped(Mob mob) {
        if (mob == null) return false;
        return mob.getPersistentData().getBoolean(NBT_ACTIVE);
    }

    /** Temporarily swaps a virtual utility stack into hand for durationTicks (>= 5). */
    public static void swapIn(Mob mob, ItemStack tempStack, int durationTicks) {
        if (mob == null || mob.level().isClientSide || tempStack == null || tempStack.isEmpty()) return;
        CompoundTag data = mob.getPersistentData();
        EquipmentSlot slot = chooseSwapSlot(mob);
        long now = mob.level().getGameTime();
        long until = now + Math.max(5, durationTicks);

        boolean wasActive = data.getBoolean(NBT_ACTIVE);
        if (!wasActive) {
            ItemStack current = mob.getItemBySlot(slot);
            CompoundTag saved = new CompoundTag();
            if (!current.isEmpty()) {
                current.save(saved);
            }
            data.putBoolean(NBT_ACTIVE, true);
            data.putByte(NBT_SLOT, (byte) (slot == EquipmentSlot.OFFHAND ? 1 : 0));
            data.put(NBT_SAVED_ITEM, saved);
            data.putFloat(NBT_SAVED_DROP, getHandDropChance(mob, slot));
            mob.addTag(TAG_SWAPPED);
        } else {
            slot = (data.getByte(NBT_SLOT) == 1) ? EquipmentSlot.OFFHAND : EquipmentSlot.MAINHAND;
        }

        if (!setHandItemSafe(mob, slot, tempStack.copy())) {
            if (!wasActive) {
                data.remove(NBT_ACTIVE);
                data.remove(NBT_SLOT);
                data.remove(NBT_SAVED_ITEM);
                data.remove(NBT_SAVED_DROP);
                mob.removeTag(TAG_SWAPPED);
            }
            return;
        }
        mob.setDropChance(slot, 0.0f);
        data.putLong(NBT_UNTIL, until);
    }

    /** Restores the mob's original item and drop chance immediately. */
    public static boolean restore(Mob mob) {
        if (mob == null) return false;
        CompoundTag data = mob.getPersistentData();
        boolean wasActive = data.getBoolean(NBT_ACTIVE);
        if (!wasActive) {
            mob.removeTag(TAG_SWAPPED);
            return false;
        }
        EquipmentSlot slot = (data.getByte(NBT_SLOT) == 1) ? EquipmentSlot.OFFHAND : EquipmentSlot.MAINHAND;
        ItemStack original = ItemStack.EMPTY;
        if (data.contains(NBT_SAVED_ITEM, 10)) {
            CompoundTag saved = data.getCompound(NBT_SAVED_ITEM);
            if (!saved.isEmpty()) {
                original = ItemStack.of(saved);
            }
        }
        float savedDrop = data.contains(NBT_SAVED_DROP) ? data.getFloat(NBT_SAVED_DROP) : 0.085f;
        if (mob instanceof AbstractSkeleton) {
            if (!setHandItemSafe(mob, slot, original)) {
                mob.setDropChance(slot, savedDrop);
                return false;
            }
        } else {
            mob.setItemSlot(slot, original);
        }
        mob.setDropChance(slot, savedDrop);

        data.remove(NBT_ACTIVE);
        data.remove(NBT_SLOT);
        data.remove(NBT_SAVED_ITEM);
        data.remove(NBT_SAVED_DROP);
        data.remove(NBT_UNTIL);
        mob.removeTag(TAG_SWAPPED);
        return true;
    }

    /** O(1) check called from LivingTickEvent only for mobs carrying TAG_SWAPPED. */
    public static void tickRestore(Mob mob) {
        if (mob == null || mob.level().isClientSide || !mob.getTags().contains(TAG_SWAPPED)) return;
        CompoundTag data = mob.getPersistentData();
        boolean wasActive = data.getBoolean(NBT_ACTIVE);
        if (!wasActive) {
            mob.removeTag(TAG_SWAPPED);
            return;
        }
        if (mob.level().getGameTime() >= data.getLong(NBT_UNTIL)) {
            restore(mob);
        }
    }

    public static void restoreIfExpired(Mob mob) {
        if (mob == null || mob.level().isClientSide) return;
        CompoundTag data = mob.getPersistentData();
        if (data.getBoolean(NBT_ACTIVE) && mob.level().getGameTime() >= data.getLong(NBT_UNTIL)) {
            restore(mob);
        }
    }

    /** Picks the most appropriate virtual digging tool for the target block state. */
    public static ItemStack pickDigTool(BlockState state) {
        if (state != null) {
            if (state.is(BlockTags.MINEABLE_WITH_AXE)) return new ItemStack(Items.IRON_AXE);
            if (state.is(BlockTags.MINEABLE_WITH_SHOVEL)) return new ItemStack(Items.IRON_SHOVEL);
        }
        return new ItemStack(Items.IRON_PICKAXE);
    }

    /** True if this ItemStack looks like a temporary virtual swap tool (safety net for drops). */
    public static boolean isVirtualSwapItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        return stack.is(Items.IRON_PICKAXE) || stack.is(Items.IRON_AXE) || stack.is(Items.IRON_SHOVEL)
                || stack.is(Items.COBBLESTONE) || stack.is(Items.TNT)
                || stack.is(Items.FISHING_ROD) || stack.is(Items.ENDER_PEARL);
    }
}
