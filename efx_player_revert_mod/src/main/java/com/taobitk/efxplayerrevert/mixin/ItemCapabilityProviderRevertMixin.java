package com.taobitk.efxplayerrevert.mixin;

import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.world.item.SwordItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.capabilities.item.WeaponCapabilityPresets;
import yesman.epicfight.world.capabilities.provider.ItemCapabilityProvider;

import java.util.Map;
import java.util.function.Function;

/**
 * Runs after epicfight-extra's MixinItemCapabilityProvider (priority 2000 > 1000)
 * to restore base Epic Fight item-class mappings for melee & shield items,
 * leaving BowItem and CrossbowItem untouched for p1nero_bow.
 */
@Mixin(value = ItemCapabilityProvider.class, priority = 2000, remap = false)
public abstract class ItemCapabilityProviderRevertMixin {
    @Shadow
    private static Map<Class<? extends Item>, Function<Item, CapabilityItem.Builder>> CAPABILITY_BY_CLASS;

    @Inject(method = "registerWeaponTypesByClass", at = @At("TAIL"))
    private static void efxRevert$restoreMeleeByClass(CallbackInfo ci) {
        CAPABILITY_BY_CLASS.put(SwordItem.class, WeaponCapabilityPresets.SWORD);
        CAPABILITY_BY_CLASS.put(PickaxeItem.class, WeaponCapabilityPresets.PICKAXE);
        CAPABILITY_BY_CLASS.put(AxeItem.class, WeaponCapabilityPresets.AXE);
        CAPABILITY_BY_CLASS.put(ShovelItem.class, WeaponCapabilityPresets.SHOVEL);
        CAPABILITY_BY_CLASS.put(HoeItem.class, WeaponCapabilityPresets.HOE);
        CAPABILITY_BY_CLASS.put(ShieldItem.class, WeaponCapabilityPresets.SHIELD);
        // Intentionally DO NOT touch BowItem or CrossbowItem (p1nero_bow)
    }
}
