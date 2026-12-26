package com.taobitk.shield.mixin;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {

    @Inject(method = "m_6515_", at = @At("HEAD"), cancellable = true) // getDamageAfterMagicAbsorb
    private void onGetDamageAfterMagicAbsorb(DamageSource source, float damage, CallbackInfoReturnable<Float> cir) {
        LivingEntity entity = (LivingEntity) (Object) this;
        if (!(entity instanceof ServerPlayer player))
            return;

        // Nếu nguồn sát thương bỏ qua các hiệu ứng giảm thiểu
        if (source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_EFFECTS)) {
            return;
        }

        float currentDamage = damage;

        // 1. Áp dụng hiệu ứng kháng cự (Resistance) - giữ nguyên gốc của game
        if (player.hasEffect(MobEffects.DAMAGE_RESISTANCE)
                && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_RESISTANCE)) {
            int amp = player.getEffect(MobEffects.DAMAGE_RESISTANCE).getAmplifier() + 1;
            int factor = 25 - (amp * 5);
            float f = currentDamage * (float) factor;
            currentDamage = Math.max(f / 25.0F, 0.0F);
        }

        if (currentDamage <= 0.0F) {
            cir.setReturnValue(0.0F);
            return;
        }

        // Nếu nguồn sát thương bỏ qua enchantments
        if (source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_ENCHANTMENTS)) {
            cir.setReturnValue(currentDamage);
            return;
        }

        // 2. Tính toán lượng giảm sát thương của Protection theo công thức tùy chỉnh
        float protReduction = 0.0f;
        int otherEPF = 0;

        for (ItemStack stack : player.getArmorSlots()) {
            if (stack.isEmpty())
                continue;

            // Cấp độ Protection (ALL_DAMAGE_PROTECTION)
            int protLevel = stack.getEnchantmentLevel(Enchantments.ALL_DAMAGE_PROTECTION);
            if (protLevel > 0) {
                if (protLevel <= 10) {
                    protReduction += protLevel * 0.01f;
                } else {
                    protReduction += 0.10f + (protLevel - 10) * 0.02f;
                }
            }

            // Tính EPF của các enchant đặc biệt khác (Fire, Blast, Projectile, Feather
            // Falling...)
            ListTag enchants = stack.getEnchantmentTags();
            for (int i = 0; i < enchants.size(); i++) {
                CompoundTag tag = enchants.getCompound(i);
                ResourceLocation id = EnchantmentHelper.getEnchantmentId(tag);
                Enchantment ench = ForgeRegistries.ENCHANTMENTS.getValue(id);
                int level = EnchantmentHelper.getEnchantmentLevel(tag);

                if (ench != null && ench != Enchantments.ALL_DAMAGE_PROTECTION) {
                    otherEPF += ench.getDamageProtection(level, source);
                }
            }
        }

        // Giới hạn giảm sát thương từ Protection của cta tối đa 80%
        if (protReduction > 0.80f) {
            protReduction = 0.80f;
        }

        // Quy đổi EPF của các enchant khác thành tỉ lệ % giảm (1 EPF = 4%)
        float otherReduction = Math.min(20.0f, (float) otherEPF) / 25.0f;

        // Tổng giảm sát thương từ enchantments (capped ở 80%)
        float totalReduction = protReduction + otherReduction;
        if (totalReduction > 0.80f) {
            totalReduction = 0.80f;
        }

        // Áp dụng giảm sát thương
        float finalDamage = currentDamage * (1.0f - totalReduction);
        cir.setReturnValue(finalDamage);
    }
}
