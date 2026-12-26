package com.taobitk.animspeedrestore.mixin;

import com.taobitk.animspeedrestore.AnimSpeedRestoreConfig;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.types.DynamicAnimation;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;

/**
 * Speeds up epicfightx:biped/combat/hit_short (and variants 2..4) on players
 * so light hits no longer lock the player for 0.40s (8x longer than base Epic Fight).
 */
@Mixin(value = StaticAnimation.class, remap = false)
public abstract class HitAnimSpeedRestoreMixin {
    @Inject(method = "getPlaySpeed", at = @At("RETURN"), cancellable = true)
    private void animSpeedRestore$restoreHitShortSpeed(
            LivingEntityPatch<?> entitypatch,
            DynamicAnimation animation,
            CallbackInfoReturnable<Float> cir
    ) {
        if (!(entitypatch instanceof PlayerPatch<?>)) return;
        if (!AnimSpeedRestoreConfig.ENABLED.get()) return;

        StaticAnimation self = (StaticAnimation) (Object) this;
        AnimationManager.AnimationAccessor<?> accessor = self.getAccessor();
        if (accessor == null) return;
        ResourceLocation id = accessor.registryName();
        if (id == null) return;

        String name = id.toString();
        boolean match = "epicfightx:biped/combat/hit_short".equals(name)
                || (AnimSpeedRestoreConfig.HIT_SHORT_EXTRA_VARIANTS.get()
                && ("epicfightx:biped/combat/hit_short2".equals(name)
                || "epicfightx:biped/combat/hit_short3".equals(name)
                || "epicfightx:biped/combat/hit_short4".equals(name)));
        if (!match) return;

        float mult = AnimSpeedRestoreConfig.HIT_SHORT_MULTIPLIER.get().floatValue();
        float cur = cir.getReturnValue();
        cir.setReturnValue(cur * mult);
    }
}
