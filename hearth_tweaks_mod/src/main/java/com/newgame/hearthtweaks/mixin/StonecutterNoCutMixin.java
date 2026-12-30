package com.newgame.hearthtweaks.mixin;

import net.minecraft.world.Container;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.StonecutterMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.StonecutterRecipe;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Blocks any item bearing NBT tag "hs_no_stonecutter": 1b from being processed
 * or shift-clicked into the vanilla StonecutterMenu (e.g., Hunter's Soulbound Uchigatana).
 */
@Mixin(StonecutterMenu.class)
public abstract class StonecutterNoCutMixin {
    private static final String TAG_NO_CUT = "hs_no_stonecutter";

    @Shadow @Final public Container container;
    @Shadow @Final Slot resultSlot;
    @Shadow private List<StonecutterRecipe> recipes;
    @Shadow @Final private DataSlot selectedRecipeIndex;

    private static boolean isBlocked(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.hasTag() && stack.getTag().getBoolean(TAG_NO_CUT);
    }

    @Inject(method = "setupRecipeList", at = @At("HEAD"), cancellable = true)
    private void hearthTweaks$blockNoCutRecipes(Container input, ItemStack stack, CallbackInfo ci) {
        if (isBlocked(stack)) {
            this.recipes.clear();
            this.selectedRecipeIndex.set(-1);
            this.resultSlot.set(ItemStack.EMPTY);
            ci.cancel();
        }
    }

    @Inject(method = "setupResultSlot", at = @At("HEAD"), cancellable = true)
    private void hearthTweaks$blockNoCutResult(CallbackInfo ci) {
        if (this.container != null && isBlocked(this.container.getItem(0))) {
            this.resultSlot.set(ItemStack.EMPTY);
            ci.cancel();
        }
    }

    @Inject(method = "quickMoveStack", at = @At("HEAD"), cancellable = true)
    private void hearthTweaks$blockNoCutShiftClick(net.minecraft.world.entity.player.Player player, int index, CallbackInfoReturnable<ItemStack> cir) {
        if (index >= 2) {
            StonecutterMenu self = (StonecutterMenu) (Object) this;
            if (index < self.slots.size() && isBlocked(self.slots.get(index).getItem())) {
                cir.setReturnValue(ItemStack.EMPTY);
            }
        }
    }
}
