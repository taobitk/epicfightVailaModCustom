package com.taobitk.shield.mixin;

import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.CombatRules;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(CombatRules.class)
public abstract class CombatRulesMixin {

    /**
     * Sửa tỷ lệ giảm sát thương của Phụ Ma Protection (Bảo Vệ) từ 4%/cấp (Vanilla: epf / 25.0f) 
     * xuống 2%/cấp (Mới: epf / 50.0f).
     */
    @Inject(method = {"getDamageAfterMagicAbsorb", "m_19269_"}, at = @At("HEAD"), cancellable = true, remap = false)
    private static void onGetDamageAfterMagicAbsorb(float damage, float epf, CallbackInfoReturnable<Float> cir) {
        float f = Mth.clamp(epf, 0.0f, 20.0f);
        float reducedDamage = damage * (1.0f - (f / 50.0f));
        cir.setReturnValue(reducedDamage);
    }
}
