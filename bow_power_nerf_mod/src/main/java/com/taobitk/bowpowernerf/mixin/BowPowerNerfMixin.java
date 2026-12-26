package com.taobitk.bowpowernerf.mixin;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Rebalances the vanilla Bow Power enchantment coefficient from
 * (0.5 * level + 0.5) base damage to (0.25 * level) base damage.
 * At full draw (arrow velocity 3.0), this yields +0.75 dmg/level
 * (+7.5 dmg at Power X instead of +16.5 dmg).
 */
@Mixin(BowItem.class)
public abstract class BowPowerNerfMixin {

    @Redirect(
            method = "releaseUsing",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/projectile/AbstractArrow;setBaseDamage(D)V"
            )
    )
    private void bowPowerNerf$scalePowerBonus(
            AbstractArrow arrow,
            double vanillaDamage,
            ItemStack bow,
            Level level,
            LivingEntity shooter,
            int timeLeft
    ) {
        int powerLevel = EnchantmentHelper.getItemEnchantmentLevel(Enchantments.POWER_ARROWS, bow);
        if (powerLevel > 0) {
            double vanillaBonus = powerLevel * 0.5D + 0.5D;
            double scaledBonus = powerLevel * 0.25D;
            double adjusted = Math.max(0.0D, vanillaDamage - vanillaBonus + scaledBonus);
            arrow.setBaseDamage(adjusted);
        } else {
            arrow.setBaseDamage(vanillaDamage);
        }
    }
}
