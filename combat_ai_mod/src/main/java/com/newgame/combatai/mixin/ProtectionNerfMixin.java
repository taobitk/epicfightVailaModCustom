package com.newgame.combatai.mixin;

import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ProtectionEnchantment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

/**
 * Rebalances minecraft:protection (ProtectionEnchantment.Type.ALL) with diminishing returns
 * for ALL LivingEntities (players, companion NPCs, mobs, and bosses alike):
 *   Per armor piece:
 *     Lv 1 -> 2.0%  (Full 4 pieces =  8.0%)
 *     Lv 2 -> 4.0%  (Full 4 pieces = 16.0%)
 *     Lv 3 -> 5.5%  (Full 4 pieces = 22.0%)
 *     Lv 4 -> 7.0%  (Full 4 pieces = 28.0%)
 *     Lv 5+ -> +1.0% per level (e.g. Lv 5 = 8.0% -> 32.0% full set)
 * Other protection types (Fire, Blast, Projectile, Feather Falling) remain vanilla.
 */
@Mixin(LivingEntity.class)
public abstract class ProtectionNerfMixin {
    @Unique
    private DamageSource combatAi$activeMagicSource;

    @Inject(method = "getDamageAfterMagicAbsorb", at = @At("HEAD"))
    private void combatAi$captureMagicSource(DamageSource source, float amount, CallbackInfoReturnable<Float> cir) {
        this.combatAi$activeMagicSource = source;
    }

    @Inject(method = "getDamageAfterMagicAbsorb", at = @At("RETURN"))
    private void combatAi$clearMagicSource(DamageSource source, float amount, CallbackInfoReturnable<Float> cir) {
        this.combatAi$activeMagicSource = null;
    }

    @Redirect(
            method = "getDamageAfterMagicAbsorb",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/damagesource/CombatRules;getDamageAfterMagicAbsorb(FF)F"
            )
    )
    private float combatAi$rescaleAllProtection(float damage, float vanillaEpf) {
        DamageSource source = this.combatAi$activeMagicSource;
        if (source == null) return CombatRules.getDamageAfterMagicAbsorb(damage, vanillaEpf);
        LivingEntity self = (LivingEntity) (Object) this;
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return damage;
        float allPct = 0.0f;
        float otherEpf = 0.0f;
        for (ItemStack stack : self.getArmorSlots()) {
            if (stack.isEmpty()) continue;
            Map<Enchantment, Integer> enchants = EnchantmentHelper.getEnchantments(stack);
            for (Map.Entry<Enchantment, Integer> entry : enchants.entrySet()) {
                Enchantment ench = entry.getKey();
                int lvl = entry.getValue();
                if (lvl <= 0) continue;
                if (ench instanceof ProtectionEnchantment pe && pe.type == ProtectionEnchantment.Type.ALL) {
                    allPct += combatAi$allProtectionPct(lvl);
                } else {
                    otherEpf += ench.getDamageProtection(lvl, source);
                }
            }
        }
        float out = damage;
        if (allPct > 0.0f) {
            float clampedPct = Math.min(80.0f, allPct);
            out *= (1.0f - clampedPct / 100.0f);
        }
        if (otherEpf > 0.0f) {
            out = CombatRules.getDamageAfterMagicAbsorb(out, otherEpf);
        }
        return out;
    }

    @Unique
    private static float combatAi$allProtectionPct(int level) {
        if (level <= 0) return 0.0f;
        if (level == 1) return 2.0f;
        if (level == 2) return 4.0f;
        if (level == 3) return 5.5f;
        if (level == 4) return 7.0f;
        return 7.0f + (level - 4) * 1.0f;
    }
}
