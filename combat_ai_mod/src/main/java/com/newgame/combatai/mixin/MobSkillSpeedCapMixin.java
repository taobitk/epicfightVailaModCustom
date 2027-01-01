package com.newgame.combatai.mixin;

import com.newgame.combatai.squad.MobSkillSpeedHelper;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import yesman.epicfight.api.animation.AnimationPlayer;
import yesman.epicfight.api.animation.types.DynamicAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

/**
 * Guarantees non-player mobs_epicfied special/skill animations finish in <= 0.95s (<= 19 ticks),
 * even for subclasses (e.g. efn's ScanAttackAnimation / SelectiveMovementAnimation) that override
 * AttackAnimation.getPlaySpeed() directly. Uses @ModifyVariable on the stored playSpeed local
 * to stay conflict-free with invincible-lib / DevilMineCraft mixins on AnimationPlayer.tick().
 */
@Mixin(value = AnimationPlayer.class, priority = 2000, remap = false)
public abstract class MobSkillSpeedCapMixin {
    @Shadow
    public abstract AssetAccessor<? extends DynamicAnimation> getAnimation();

    @ModifyVariable(
            method = "tick(Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;)V",
            at = @At("STORE"),
            ordinal = 0
    )
    private float combatAi$capMobSkillPlaySpeed(float speed, LivingEntityPatch<?> entitypatch) {
        if (entitypatch == null || entitypatch.getOriginal() == null
                || entitypatch.getOriginal() instanceof Player) {
            return speed;
        }
        AssetAccessor<? extends DynamicAnimation> accessor = this.getAnimation();
        if (accessor == null) return speed;
        DynamicAnimation anim = accessor.get();
        DynamicAnimation real = anim != null && anim.getRealAnimation() != null
                ? anim.getRealAnimation().get() : anim;
        float minSpeed = MobSkillSpeedHelper.computeMinSpeed(real, anim, entitypatch.getOriginal());
        if (minSpeed > 0.0f && speed < minSpeed) {
            return minSpeed;
        }
        return speed;
    }
}
