package com.taobitk.animspeedrestore.mixin;

import com.taobitk.animspeedrestore.AnimSpeedRestoreConfig;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.api.animation.types.DynamicAnimation;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;

import java.util.Map;

/**
 * Restores original Epic Fight playback speed on slower epicfightx player *_auto*
 * animations while keeping epicfight-extra visuals/trails intact.
 * Ratios are exact measured (epicfightx duration / epicfight duration).
 */
@Mixin(value = AttackAnimation.class, remap = false)
public abstract class AttackAnimSpeedRestoreMixin {
    @Unique
    private static final Map<String, Float> ANIM_SPEED_RESTORE$ATTACK_RATIOS = Map.ofEntries(
            Map.entry("epicfightx:biped/combat/axe_auto1", 1.40f),
            Map.entry("epicfightx:biped/combat/axe_auto2", 1.60f),
            Map.entry("epicfightx:biped/combat/dagger_auto1", 1.69f),
            Map.entry("epicfightx:biped/combat/dagger_auto2", 1.54f),
            Map.entry("epicfightx:biped/combat/dagger_auto3", 1.18f),
            Map.entry("epicfightx:biped/combat/dagger_dual_auto1", 1.14f),
            Map.entry("epicfightx:biped/combat/dagger_dual_auto2", 1.40f),
            Map.entry("epicfightx:biped/combat/dagger_dual_auto3", 1.22f),
            Map.entry("epicfightx:biped/combat/dagger_dual_auto4", 1.22f),
            Map.entry("epicfightx:biped/combat/fist_auto1", 1.60f),
            Map.entry("epicfightx:biped/combat/fist_auto2", 1.60f),
            Map.entry("epicfightx:biped/combat/fist_auto3", 1.80f),
            Map.entry("epicfightx:biped/combat/greatsword_auto1", 1.60f),
            Map.entry("epicfightx:biped/combat/greatsword_auto2", 1.28f),
            Map.entry("epicfightx:biped/combat/longsword_auto1", 1.04f),
            Map.entry("epicfightx:biped/combat/longsword_auto3", 1.04f),
            Map.entry("epicfightx:biped/combat/longsword_liechtenauer_auto1", 1.44f),
            Map.entry("epicfightx:biped/combat/longsword_liechtenauer_auto2", 1.33f),
            Map.entry("epicfightx:biped/combat/longsword_liechtenauer_auto3", 1.85f),
            Map.entry("epicfightx:biped/combat/spear_twohand_auto1", 1.31f),
            Map.entry("epicfightx:biped/combat/spear_twohand_auto2", 1.27f),
            Map.entry("epicfightx:biped/combat/sword_auto1", 1.83f),
            Map.entry("epicfightx:biped/combat/sword_auto2", 1.67f),
            Map.entry("epicfightx:biped/combat/sword_auto3", 2.17f),
            Map.entry("epicfightx:biped/combat/sword_auto4", 1.76f),
            Map.entry("epicfightx:biped/combat/sword_dual_auto1", 2.00f),
            Map.entry("epicfightx:biped/combat/sword_dual_auto2", 2.33f),
            Map.entry("epicfightx:biped/combat/sword_dual_auto3", 1.87f),
            Map.entry("epicfightx:biped/combat/tachi_auto1", 1.14f),
            Map.entry("epicfightx:biped/combat/tachi_auto3", 1.27f),
            Map.entry("epicfightx:biped/combat/trident_auto1", 1.11f),
            Map.entry("epicfightx:biped/combat/trident_auto2", 1.11f),
            Map.entry("epicfightx:biped/combat/trident_auto3", 1.11f),
            Map.entry("epicfightx:biped/combat/uchigatana_auto1", 1.65f),
            Map.entry("epicfightx:biped/combat/uchigatana_auto2", 1.53f),
            Map.entry("epicfightx:biped/combat/uchigatana_auto3", 1.65f),
            Map.entry("epicfightx:biped/combat/uchigatana_sheath_auto", 1.20f)
    );

    @Inject(method = "getPlaySpeed", at = @At("RETURN"), cancellable = true)
    private void animSpeedRestore$restoreAttackSpeed(
            LivingEntityPatch<?> entitypatch,
            DynamicAnimation animation,
            CallbackInfoReturnable<Float> cir
    ) {
        if (!(entitypatch instanceof PlayerPatch<?>)) return;
        if (!AnimSpeedRestoreConfig.ENABLED.get() || !AnimSpeedRestoreConfig.SCALE_PLAYER_ATTACKS.get()) return;

        AttackAnimation self = (AttackAnimation) (Object) this;
        AnimationManager.AnimationAccessor<?> accessor = self.getAccessor();
        if (accessor == null) return;
        ResourceLocation id = accessor.registryName();
        if (id == null) return;

        Float ratio = ANIM_SPEED_RESTORE$ATTACK_RATIOS.get(id.toString());
        if (ratio == null) return;

        float globalMult = AnimSpeedRestoreConfig.ATTACK_GLOBAL_MULTIPLIER.get().floatValue();
        float cur = cir.getReturnValue();
        cir.setReturnValue(cur * ratio * globalMult);
    }
}
