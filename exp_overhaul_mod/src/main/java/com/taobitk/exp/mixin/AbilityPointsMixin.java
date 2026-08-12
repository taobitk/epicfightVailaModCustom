package com.taobitk.exp.mixin;

import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.yesman.epicskills.world.capability.AbilityPoints", remap = false)
public abstract class AbilityPointsMixin {

    @Shadow
    private int abilityPoint;

    @Shadow
    private int requiredExp;

    @Shadow
    private boolean dirty;

    @Shadow
    private Player player;

    @Inject(method = "getRequiredExp", at = @At("HEAD"), cancellable = true, remap = false)
    private void onGetRequiredExp(CallbackInfoReturnable<Integer> cir) {
        this.requiredExp = 30;
        cir.setReturnValue(30);
    }

    @Inject(method = "hasEnoughExp", at = @At("HEAD"), cancellable = true, remap = false)
    private void onHasEnoughExp(CallbackInfoReturnable<Boolean> cir) {
        if (this.player != null) {
            cir.setReturnValue(this.player.totalExperience >= 30);
        } else {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "convertExpToAbilityPoints", at = @At("HEAD"), cancellable = true, remap = false)
    private void onConvertExpToAbilityPoints(CallbackInfoReturnable<Boolean> cir) {
        if (this.player == null || this.player.totalExperience < 30) {
            cir.setReturnValue(false);
            return;
        }

        // Trừ đúng 30 điểm EXP tuyến tính (không bị trừ lũy tiến cấp cao)
        this.player.giveExperiencePoints(-30);
        this.abilityPoint++;
        this.requiredExp = 30;
        this.dirty = true;
        cir.setReturnValue(true);
    }
}
