package com.taobitk.skillrework.mixin;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import reascer.wom.skill.WOMSkillDataKeys;
import reascer.wom.skill.identity.AvatarOfMightSkill;
import yesman.epicfight.skill.SkillContainer;
import yesman.epicfight.world.entity.eventlistener.PlayerEventListener;

import java.util.List;
import java.util.UUID;

/**
 * Reworks wom:avatar_of_might:
 *   - No longer requires holding sneak for 2s.
 *   - Auto-charges every 5s (100 ticks); next landed attack unleashes a knockback shockwave
 *     around the player and grants brief stun immunity.
 */
@Mixin(value = AvatarOfMightSkill.class, remap = false)
public abstract class AvatarOfMightSkillMixin {
    @Unique
    private static final UUID SKILL_REWORK$HIT_UUID = UUID.fromString("c4a30001-1111-4444-8888-000000000005");
    @Unique
    private static final int SKILL_REWORK$CHARGE_TICKS = 100;

    @Inject(method = "updateContainer", at = @At("HEAD"), cancellable = true)
    private void skillRework$autoCharge5s(SkillContainer container, CallbackInfo ci) {
        ci.cancel();
        if (container.getExecutor().isLogicalClient()) return;

        Integer cd = container.getDataManager().getDataValue(WOMSkillDataKeys.COOLDOWN.get());
        int curCd = cd == null ? SKILL_REWORK$CHARGE_TICKS : cd;
        if (curCd > 0) {
            curCd--;
            container.getDataManager().setDataSync(WOMSkillDataKeys.COOLDOWN.get(), curCd);
        }
    }

    @Inject(method = "onInitiate", at = @At("TAIL"))
    private void skillRework$triggerShockwaveOnHit(SkillContainer container, CallbackInfo ci) {
        container.getExecutor().getEventListener().addEventListener(
                PlayerEventListener.EventType.DEAL_DAMAGE_EVENT_HURT,
                SKILL_REWORK$HIT_UUID,
                event -> {
                    Integer cd = container.getDataManager().getDataValue(WOMSkillDataKeys.COOLDOWN.get());
                    if (cd == null || cd > 0) return;

                    container.getDataManager().setDataSync(WOMSkillDataKeys.COOLDOWN.get(), SKILL_REWORK$CHARGE_TICKS);

                    Player player = event.getPlayerPatch().getOriginal();
                    if (!(player.level() instanceof ServerLevel serverLevel)) return;

                    AABB area = player.getBoundingBox().inflate(5.0D, 2.5D, 5.0D);
                    List<LivingEntity> entities = serverLevel.getEntitiesOfClass(LivingEntity.class, area, e -> e != player && e.isAlive());
                    Vec3 origin = player.position();
                    for (LivingEntity target : entities) {
                        Vec3 delta = target.position().subtract(origin);
                        double dist = Math.max(0.1D, delta.horizontalDistance());
                        target.push((delta.x / dist) * 1.1D, 0.35D, (delta.z / dist) * 1.1D);
                        target.hurtMarked = true;
                    }
                    serverLevel.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GENERIC_EXPLODE, player.getSoundSource(), 0.7f, 1.3f);
                    serverLevel.sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.3D, player.getZ(), 18, 2.0D, 0.2D, 2.0D, 0.08D);
                }
        );
    }

    @Inject(method = "onRemoved", at = @At("TAIL"))
    private void skillRework$removeShockwave(SkillContainer container, CallbackInfo ci) {
        container.getExecutor().getEventListener().removeListener(
                PlayerEventListener.EventType.DEAL_DAMAGE_EVENT_HURT,
                SKILL_REWORK$HIT_UUID
        );
    }
}
