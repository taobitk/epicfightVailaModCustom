package com.taobitk.originstats.util;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public class EffekseerVFXHelper {

    /**
     * Spawns 3D Effekseer VFX particle emitter from AAA Particles mod on the target entity.
     */
    public static void spawnVFX(Entity target, String effectLocation) {
        if (target == null || target.level() == null || target.level().isClientSide()) return;

        try {
            Class<?> emitterInfoClass = Class.forName("mod.chloeprime.aaaparticles.api.common.ParticleEmitterInfo");
            ResourceLocation particleRl = new ResourceLocation(effectLocation);

            // Static factory method: ParticleEmitterInfo.create(Level, ResourceLocation)
            Object emitterInfo = emitterInfoClass.getMethod("create", Level.class, ResourceLocation.class)
                    .invoke(null, target.level(), particleRl);

            if (emitterInfo != null) {
                // Bind VFX directly onto entity: info.bindOnEntity(Entity)
                try {
                    emitterInfoClass.getMethod("bindOnEntity", Entity.class).invoke(emitterInfo, target);
                } catch (Throwable t) {
                    // Fallback to position vec3
                    emitterInfoClass.getMethod("position", Vec3.class)
                            .invoke(emitterInfo, new Vec3(target.getX(), target.getY() + 1.0, target.getZ()));
                }

                // Spawn in level: info.spawnInWorld()
                emitterInfoClass.getMethod("spawnInWorld").invoke(emitterInfo);
            }
        } catch (Throwable t) {
            System.err.println("[OriginStats] Effekseer VFX trigger note: " + t.getMessage());
        }
    }
}
