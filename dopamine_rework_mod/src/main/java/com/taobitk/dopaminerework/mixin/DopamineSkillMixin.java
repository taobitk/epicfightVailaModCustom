package com.taobitk.dopaminerework.mixin;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import reascer.wom.skill.WOMSkillDataKeys;
import reascer.wom.skill.passive.DopamineSkill;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.skill.SkillContainer;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.entity.eventlistener.DealDamageEvent;

import java.util.List;

/**
 * Allows wom:dopamine to trigger on EITHER Dash Attack (autoAttackMotion.size() - 2)
 * OR Jump/Air Attack (autoAttackMotion.size() - 1), keeping dmg * 2.0 stamina recovery
 * and 80-tick (4s) cooldown identical to original WoM behavior.
 */
@Mixin(value = DopamineSkill.class, remap = false)
public abstract class DopamineSkillMixin {

    @Inject(method = "lambda$onInitiate$0", at = @At("HEAD"), cancellable = true)
    private static void dopamineRework$triggerOnDashOrJumpAttack(
            SkillContainer container,
            DealDamageEvent.Hurt event,
            CallbackInfo ci
    ) {
        ci.cancel();

        Integer cd = container.getDataManager().getDataValue(WOMSkillDataKeys.COOLDOWN.get());
        if (cd == null || cd != 0) return;

        ServerPlayerPatch serverPatch = event.getPlayerPatch();
        if (serverPatch == null) return;
        CapabilityItem itemCap = serverPatch.getHoldingItemCapability(InteractionHand.MAIN_HAND);
        if (itemCap == null) return;

        List<?> motions = itemCap.getAutoAttackMotion(serverPatch);
        if (motions == null || motions.isEmpty()) return;

        AnimationManager.AnimationAccessor<?> usedAnim = event.getDamageSource().getAnimation();
        if (usedAnim == null) return;
        Object jumpAttackAnim = motions.get(motions.size() - 1);
        Object dashAttackAnim = motions.size() >= 2 ? motions.get(motions.size() - 2) : null;
        if (!usedAnim.equals(jumpAttackAnim) && (dashAttackAnim == null || !usedAnim.equals(dashAttackAnim))) return;

        container.getDataManager().setDataSync(WOMSkillDataKeys.COOLDOWN.get(), 80);

        ServerPlayer serverPlayer = serverPatch.getOriginal();
        ServerLevel serverLevel = (ServerLevel) serverPlayer.level();

        // Keep original WoM stamina recovery: attackDamage * 2.0f
        serverPatch.setStamina(serverPatch.getStamina() + event.getAttackDamage() * 2.0f);

        Player origPlayer = (Player) container.getExecutor().getOriginal();
        serverLevel.playSound(
                null,
                origPlayer.getX(),
                origPlayer.getY(),
                origPlayer.getZ(),
                SoundEvents.EXPERIENCE_ORB_PICKUP,
                origPlayer.getSoundSource(),
                10.0f,
                0.8f
        );
        serverLevel.sendParticles(
                new DustParticleOptions(new Vector3f(0.86f, 0.69f, 0.19f), 1.0f),
                origPlayer.getX() - 0.2D,
                origPlayer.getY() + 1.3D,
                origPlayer.getZ() - 0.2D,
                30,
                0.3D,
                1.5D,
                0.3D,
                0.1D
        );
    }
}
