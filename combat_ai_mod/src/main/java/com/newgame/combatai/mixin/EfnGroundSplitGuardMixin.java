package com.newgame.combatai.mixin;

import net.minecraftforge.fml.loading.FMLEnvironment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.api.animation.property.AnimationEvent;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

/**
 * Prevents EpicFight Nightfall (efn@3.4.2) ParticleEffectInvoker lambdas (registered with Side.BOTH)
 * from running on dedicated servers and crashing via client-only effek classes (e.g. Stone_1_Effek).
 * Mixes into EpicFight's AnimationEvent rather than ParticleEffectInvoker so ASM never touches
 * ParticleEffectInvoker's ClientLevel references during classloading.
 */
@Mixin(value = AnimationEvent.class, remap = false)
public abstract class EfnGroundSplitGuardMixin {
    @Shadow
    protected AnimationEvent.Event<?, ?, ?, ?, ?, ?, ?, ?, ?, ?> event;

    @Inject(method = "execute", at = @At("HEAD"), cancellable = true)
    private void combatAi$skipEfnParticleEventOnServer(
            LivingEntityPatch<?> entitypatch,
            AssetAccessor<? extends StaticAnimation> animation,
            float prevElapsedTime,
            float elapsedTime,
            CallbackInfo ci
    ) {
        if (FMLEnvironment.dist.isDedicatedServer() && this.event != null
                && this.event.getClass().getName().startsWith("com.hm.efn.util.ParticleEffectInvoker")) {
            ci.cancel();
        }
    }
}
