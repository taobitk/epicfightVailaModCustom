package com.taobitk.foodoverhaul;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;

/**
 * Custom MobEffect that removes a specific negative status effect (Poison or Wither)
 * while active and blocks re-application via MobEffectEvent.Applicable.
 */
public class WardMobEffect extends MobEffect {
    private final MobEffect blockedEffect;

    public WardMobEffect(MobEffectCategory category, int color, MobEffect blockedEffect) {
        super(category, color);
        this.blockedEffect = blockedEffect;
    }

    public MobEffect getBlockedEffect() {
        return blockedEffect;
    }

    @Override
    public boolean isDurationEffectTick(int duration, int amplifier) {
        return (duration % 5) == 0;
    }

    @Override
    public void applyEffectTick(LivingEntity entity, int amplifier) {
        if (!entity.level().isClientSide() && entity.hasEffect(blockedEffect)) {
            entity.removeEffect(blockedEffect);
        }
    }
}
