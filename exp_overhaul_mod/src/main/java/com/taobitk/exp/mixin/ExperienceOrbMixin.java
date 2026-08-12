package com.taobitk.exp.mixin;

import net.minecraft.world.entity.ExperienceOrb;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ExperienceOrb.class)
public abstract class ExperienceOrbMixin {

    @Inject(method = {"tick", "m_8119_"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void onTick(CallbackInfo ci) {
        ExperienceOrb orb = (ExperienceOrb) (Object) this;
        if (!orb.level().isClientSide()) {
            orb.discard();
        }
        ci.cancel();
    }
}
