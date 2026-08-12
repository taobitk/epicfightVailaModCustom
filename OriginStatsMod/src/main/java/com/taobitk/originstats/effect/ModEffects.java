package com.taobitk.originstats.effect;

import com.taobitk.originstats.OriginStatsMod;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public class ModEffects {

    private static final Map<UUID, UUID> VICTIM_TO_CASTER = new ConcurrentHashMap<>();

    public static final DeferredRegister<MobEffect> MOB_EFFECTS =
            DeferredRegister.create(ForgeRegistries.MOB_EFFECTS, OriginStatsMod.MOD_ID);

    public static final RegistryObject<MobEffect> FIRE_DOT = MOB_EFFECTS.register("magic_fire_dot",
            () -> new MagicFireDotEffect());

    public static final RegistryObject<MobEffect> FROST_DOT = MOB_EFFECTS.register("magic_frost_dot",
            () -> new MagicFrostDotEffect());

    public static final RegistryObject<MobEffect> TRUE_DMG_DOT = MOB_EFFECTS.register("magic_truedmg_dot",
            () -> new MagicTrueDmgDotEffect());

    public static final RegistryObject<MobEffect> STEAL_DOT = MOB_EFFECTS.register("magic_steal_dot",
            () -> new MagicStealDotEffect());

    public static void register(IEventBus eventBus) {
        MOB_EFFECTS.register(eventBus);
    }

    public static void registerCaster(LivingEntity victim, ServerPlayer caster) {
        if (victim != null && caster != null) {
            VICTIM_TO_CASTER.put(victim.getUUID(), caster.getUUID());
            victim.getPersistentData().putString("dot_caster_uuid", caster.getUUID().toString());
        }
    }

    public static ServerPlayer getCasterPlayer(LivingEntity victim) {
        if (victim == null || !(victim.level() instanceof ServerLevel serverLevel)) return null;

        UUID casterUuid = VICTIM_TO_CASTER.get(victim.getUUID());
        if (casterUuid == null && victim.getPersistentData().contains("dot_caster_uuid")) {
            try {
                casterUuid = UUID.fromString(victim.getPersistentData().getString("dot_caster_uuid"));
            } catch (Exception ignored) {}
        }

        if (casterUuid != null) {
            return serverLevel.getServer().getPlayerList().getPlayer(casterUuid);
        }
        return null;
    }

    private static void logDebug(String msg) {
        System.out.println("[OriginStatsDoT] " + msg);
        OriginStatsMod.LOGGER.info("[OriginStatsDoT] " + msg);
    }

    private static void removeAllDoTEffects(LivingEntity entity) {
        try {
            entity.removeEffect(FIRE_DOT.get());
            entity.removeEffect(FROST_DOT.get());
            entity.removeEffect(TRUE_DMG_DOT.get());
            entity.removeEffect(STEAL_DOT.get());
        } catch (Exception ignored) {}
    }

    // 1. 🔥 Hiệu Ứng Ma Hỏa (DoT Lửa)
    public static class MagicFireDotEffect extends MobEffect {
        public MagicFireDotEffect() {
            super(MobEffectCategory.HARMFUL, 0xFF4500);
        }

        @Override
        public void applyEffectTick(LivingEntity entity, int amplifier) {
            float damage = 2.0f + (amplifier * 1.0f); // 2 Dame/s gốc + 1.0/cấp
            entity.setSecondsOnFire(2);
            
            ServerPlayer caster = getCasterPlayer(entity);
            if (caster != null) {
                if (com.taobitk.originstats.handler.MagicAssassinHandler.isFriendly(caster, entity)) {
                    logDebug("Skipped Fire DoT on friendly " + entity.getScoreboardName() + " from caster " + caster.getScoreboardName());
                    removeAllDoTEffects(entity);
                    return;
                }
                entity.hurt(entity.damageSources().indirectMagic(caster, caster), damage);
                logDebug("Applied " + damage + " Fire DoT to " + entity.getScoreboardName() + " from caster " + caster.getScoreboardName());
            } else {
                entity.hurt(entity.damageSources().inFire(), damage);
                logDebug("Applied " + damage + " Fire DoT (No Caster) to " + entity.getScoreboardName());
            }

            com.taobitk.originstats.util.EffekseerVFXHelper.spawnVFX(entity, "aaa_particles:effeks/debug.efkefc");

            if (entity.level() instanceof ServerLevel serverLevel) {
                serverLevel.sendParticles(ParticleTypes.FLAME, entity.getX(), entity.getY() + 1.0, entity.getZ(), 8, 0.2, 0.3, 0.2, 0.05);
            }
        }

        @Override
        public boolean isDurationEffectTick(int duration, int amplifier) {
            return duration % 20 == 0; // Gây sát thương mỗi 1 giây (20 ticks)
        }
    }

    // 2. 🧊 Hiệu Ứng Băng Sương (DoT Băng + Slow)
    public static class MagicFrostDotEffect extends MobEffect {
        public MagicFrostDotEffect() {
            super(MobEffectCategory.HARMFUL, 0x00FFFF);
        }

        @Override
        public void applyEffectTick(LivingEntity entity, int amplifier) {
            float damage = 1.0f + (amplifier * 0.5f); // 1 Dame/s gốc + 0.5/cấp
            entity.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 2, false, false));
            
            ServerPlayer caster = getCasterPlayer(entity);
            if (caster != null) {
                if (com.taobitk.originstats.handler.MagicAssassinHandler.isFriendly(caster, entity)) {
                    logDebug("Skipped Frost DoT on friendly " + entity.getScoreboardName() + " from caster " + caster.getScoreboardName());
                    removeAllDoTEffects(entity);
                    return;
                }
                entity.hurt(entity.damageSources().indirectMagic(caster, caster), damage);
                logDebug("Applied " + damage + " Frost DoT to " + entity.getScoreboardName() + " from caster " + caster.getScoreboardName());
            } else {
                entity.hurt(entity.damageSources().freeze(), damage);
                logDebug("Applied " + damage + " Frost DoT (No Caster) to " + entity.getScoreboardName());
            }

            com.taobitk.originstats.util.EffekseerVFXHelper.spawnVFX(entity, "aaa_particles:effeks/debug.efkefc");

            if (entity.level() instanceof ServerLevel serverLevel) {
                serverLevel.sendParticles(ParticleTypes.SNOWFLAKE, entity.getX(), entity.getY() + 1.0, entity.getZ(), 8, 0.2, 0.3, 0.2, 0.05);
            }
        }

        @Override
        public boolean isDurationEffectTick(int duration, int amplifier) {
            return duration % 20 == 0; // Gây sát thương mỗi 1 giây
        }
    }

    // 3. ⚡ Hiệu Ứng Sát Thương Chuẩn (True Damage Xuyên Giáp)
    public static class MagicTrueDmgDotEffect extends MobEffect {
        public MagicTrueDmgDotEffect() {
            super(MobEffectCategory.HARMFUL, 0x9932CC);
        }

        @Override
        public void applyEffectTick(LivingEntity entity, int amplifier) {
            float damage = 1.0f + (amplifier * 0.5f); // 1 True Dmg/s gốc + 0.5/cấp
            
            ServerPlayer caster = getCasterPlayer(entity);
            if (caster != null) {
                if (com.taobitk.originstats.handler.MagicAssassinHandler.isFriendly(caster, entity)) {
                    logDebug("Skipped TrueDmg DoT on friendly " + entity.getScoreboardName() + " from caster " + caster.getScoreboardName());
                    removeAllDoTEffects(entity);
                    return;
                }
                entity.hurt(entity.damageSources().indirectMagic(caster, caster), damage);
                logDebug("Applied " + damage + " TrueDmg DoT to " + entity.getScoreboardName() + " from caster " + caster.getScoreboardName());
            } else {
                entity.hurt(entity.damageSources().magic(), damage);
                logDebug("Applied " + damage + " TrueDmg DoT (No Caster) to " + entity.getScoreboardName());
            }

            com.taobitk.originstats.util.EffekseerVFXHelper.spawnVFX(entity, "aaa_particles:effeks/debug.efkefc");

            if (entity.level() instanceof ServerLevel serverLevel) {
                serverLevel.sendParticles(ParticleTypes.ENCHANTED_HIT, entity.getX(), entity.getY() + 1.0, entity.getZ(), 10, 0.2, 0.3, 0.2, 0.1);
            }
        }

        @Override
        public boolean isDurationEffectTick(int duration, int amplifier) {
            return duration % 20 == 0; // Gây sát thương mỗi 1 giây
        }
    }

    // 4. 🩸 Hiệu Ứng Tước Đoạt (DoT Hút Máu & Stamina)
    public static class MagicStealDotEffect extends MobEffect {
        public MagicStealDotEffect() {
            super(MobEffectCategory.HARMFUL, 0x8B0000);
        }

        @Override
        public void applyEffectTick(LivingEntity entity, int amplifier) {
            float damage = 1.0f + (amplifier * 0.5f); // 1 Dame/s gốc + 0.5/cấp
            
            ServerPlayer caster = getCasterPlayer(entity);
            if (caster != null) {
                if (com.taobitk.originstats.handler.MagicAssassinHandler.isFriendly(caster, entity)) {
                    logDebug("Skipped Steal DoT on friendly " + entity.getScoreboardName() + " from caster " + caster.getScoreboardName());
                    removeAllDoTEffects(entity);
                    return;
                }
                entity.hurt(entity.damageSources().indirectMagic(caster, caster), damage);
                logDebug("Applied " + damage + " Steal DoT to " + entity.getScoreboardName() + " from caster " + caster.getScoreboardName());
            } else {
                entity.hurt(entity.damageSources().magic(), damage);
                logDebug("Applied " + damage + " Steal DoT (No Caster) to " + entity.getScoreboardName());
            }

            // Tìm Sát Thủ xung quanh để truyền Máu (HP) & Stamina hút được về mỗi giây!
            net.minecraft.world.phys.AABB searchBox = entity.getBoundingBox().inflate(12.0);
            List<ServerPlayer> players = entity.level().getEntitiesOfClass(ServerPlayer.class, searchBox,
                    p -> !com.taobitk.originstats.handler.MagicAssassinHandler.isFriendly(p, entity));
            for (ServerPlayer p : players) {
                p.heal(1.0f); // Chỉ hồi đúng 1.0 HP (0.5 Tim) duy nhất!

                net.minecraft.world.entity.ai.attributes.Attribute staminarAttr = net.minecraftforge.registries.ForgeRegistries.ATTRIBUTES.getValue(new net.minecraft.resources.ResourceLocation("epicfight", "staminar"));
                if (staminarAttr != null) {
                    net.minecraft.world.entity.ai.attributes.AttributeInstance inst = p.getAttribute(staminarAttr);
                    if (inst != null) {
                        p.heal(0.5f);
                    }
                }
            }

            com.taobitk.originstats.util.EffekseerVFXHelper.spawnVFX(entity, "aaa_particles:effeks/debug.efkefc");

            if (entity.level() instanceof ServerLevel serverLevel) {
                serverLevel.sendParticles(ParticleTypes.HEART, entity.getX(), entity.getY() + 1.0, entity.getZ(), 6, 0.2, 0.3, 0.2, 0.05);
            }
        }

        @Override
        public boolean isDurationEffectTick(int duration, int amplifier) {
            return duration % 20 == 0; // Gây sát thương mỗi 1 giây
        }
    }
}
