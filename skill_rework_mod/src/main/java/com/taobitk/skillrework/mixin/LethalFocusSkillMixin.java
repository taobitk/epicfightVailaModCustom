package com.taobitk.skillrework.mixin;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import reascer.wom.skill.passive.LethalFocusSkill;

/**
 * Swaps wom:lethal_focus armor enchant bindings:
 *   - Fire Protection  -> Protection (damage step per hit)
 *   - Blast Protection -> Thorns     (max damage cap)
 */
@Mixin(value = LethalFocusSkill.class, remap = false)
public abstract class LethalFocusSkillMixin {

    @Redirect(
            method = {"updateContainer", "lambda$onInitiate$0"},
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/item/ItemStack;getEnchantmentLevel(Lnet/minecraft/world/item/enchantment/Enchantment;)I"
            )
    )
    private int skillRework$remapEnchants(ItemStack stack, Enchantment enchantment) {
        if (enchantment == Enchantments.FIRE_PROTECTION) {
            enchantment = Enchantments.ALL_DAMAGE_PROTECTION;
        } else if (enchantment == Enchantments.BLAST_PROTECTION) {
            enchantment = Enchantments.THORNS;
        }
        return stack.getEnchantmentLevel(enchantment);
    }
}
