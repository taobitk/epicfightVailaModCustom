package com.taobitk.originstats.handler;

import com.taobitk.originstats.OriginStatsMod;
import com.taobitk.originstats.capability.ManaProvider;
import com.taobitk.originstats.capability.PlayerStatsProvider;
import com.taobitk.originstats.stats.ElementalEffectConfigLoader;
import com.taobitk.originstats.stats.ElementalEffectDefinition;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

@Mod.EventBusSubscriber(modid = OriginStatsMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class ElementalArrowHandler {

    private static final Random RANDOM = new Random();

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.player != null && event.player.level() != null && !event.player.level().isClientSide()) {
            if (event.player instanceof ServerPlayer serverPlayer) {
                // Tự hồi Mana mỗi giây
                if (serverPlayer.tickCount % 20 == 0) {
                    serverPlayer.getCapability(ManaProvider.MANA_CAPABILITY).ifPresent(mana -> {
                        mana.regen(1.0f);
                        OriginStatsMod.syncPlayerMana(serverPlayer);
                    });
                }
            }
        }
    }

    @SubscribeEvent
    public static void onArrowShoot(EntityJoinLevelEvent event) {
        if (event.getLevel() == null || event.getLevel().isClientSide()) return;

        if (event.getEntity() instanceof AbstractArrow arrow) {
            if (arrow.getOwner() instanceof ServerPlayer player) {
                player.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(stats -> {
                    String evolved = stats.getEvolvedClass();
                    if (evolved != null && evolved.equalsIgnoreCase("tier2_elemental_archer")) {
                        player.getCapability(ManaProvider.MANA_CAPABILITY).ifPresent(mana -> {
                            // Tiêu hao 10 Mana mỗi phát bắn
                            if (mana.consumeMana(10.0f)) {
                                OriginStatsMod.syncPlayerMana(player);

                                CompoundTag tag = arrow.getPersistentData();
                                tag.putBoolean("ElementalArcherArrow", true);

                                CompoundTag weightsNbt = new CompoundTag();
                                for (Map.Entry<String, Integer> entry : mana.getElementWeights().entrySet()) {
                                    weightsNbt.putInt(entry.getKey(), entry.getValue());
                                }
                                tag.put("ElementWeights", weightsNbt);
                            }
                        });
                    }
                });
            }
        }
    }

    @SubscribeEvent
    public static void onArrowHit(LivingHurtEvent event) {
        if (event.getEntity() == null || event.getEntity().level() == null || event.getEntity().level().isClientSide()) return;

        if (event.getSource().getDirectEntity() instanceof AbstractArrow arrow) {
            CompoundTag tag = arrow.getPersistentData();
            if (tag.getBoolean("ElementalArcherArrow")) {
                LivingEntity target = event.getEntity();
                CompoundTag weightsNbt = tag.getCompound("ElementWeights");

                List<String> weightedPool = new ArrayList<>();
                for (ElementalEffectDefinition effect : ElementalEffectConfigLoader.getEffects()) {
                    int w = weightsNbt.getInt(effect.getId());
                    for (int i = 0; i < w; i++) {
                        weightedPool.add(effect.getId());
                    }
                }

                if (weightedPool.isEmpty()) return;

                String chosenId = weightedPool.get(RANDOM.nextInt(weightedPool.size()));
                ElementalEffectDefinition def = ElementalEffectConfigLoader.getEffect(chosenId);
                if (def == null) return;

                if (arrow.getOwner() instanceof ServerPlayer player) {
                    // Ghi Caster vào ModEffects registry & NBT nạn nhân
                    com.taobitk.originstats.effect.ModEffects.registerCaster(target, player);

                    player.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(stats -> {
                        int fireLvl = stats.getStatLevel("magic_fire");
                        int frostLvl = stats.getStatLevel("magic_frost");
                        int lightningLvl = stats.getStatLevel("magic_lightning");

                        // 1. 🔥 FIRE: Đốt Ma Hỏa FIRE_DOT 1-5 Dame/s trong 10 giây (max 10 cấp)
                        if ("FIRE".equalsIgnoreCase(def.getType())) {
                            int amp = Math.max(0, Math.min(4, fireLvl - 1));
                            target.addEffect(new MobEffectInstance(com.taobitk.originstats.effect.ModEffects.FIRE_DOT.get(), 200, amp));
                        }
                        // 2. ⚡ LIGHTNING: Sét ảo + Gây 5 - 25 Direct Lightning Damage (10 cấp)
                        else if ("LIGHTNING".equalsIgnoreCase(def.getType())) {
                            if (target.level() instanceof ServerLevel serverLevel) {
                                LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(serverLevel);
                                if (bolt != null) {
                                    bolt.moveTo(target.position());
                                    bolt.setVisualOnly(true);
                                    serverLevel.addFreshEntity(bolt);
                                }

                                float lightningDmg = 5.0f + (lightningLvl * 2.0f);
                                target.hurt(player.damageSources().indirectMagic(player, arrow), lightningDmg);

                                serverLevel.sendParticles(ParticleTypes.ELECTRIC_SPARK, target.getX(), target.getY() + 1, target.getZ(), 25, 0.4, 0.6, 0.4, 0.1);
                                serverLevel.sendParticles(ParticleTypes.FLASH, target.getX(), target.getY() + 1, target.getZ(), 1, 0, 0, 0, 0);
                                serverLevel.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, 1.0f, 1.0f);
                            }
                        }
                        // 3. 🧊 FROST / EFFECT: Slowness kẻ địch + Regen I cho người chơi từ 5s đến 30s
                        else if ("FROST".equalsIgnoreCase(def.getType()) || ("EFFECT".equalsIgnoreCase(def.getType()) && "minecraft:slowness".equalsIgnoreCase(def.getPotionId()))) {
                            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100, 1));
                            float regenSec = 5.0f + (frostLvl * 2.5f); // 5s -> 30s max at lvl 10
                            player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, (int)(regenSec * 20), 0));
                        }
                        else if ("EFFECT".equalsIgnoreCase(def.getType()) && def.getPotionId() != null && !def.getPotionId().isEmpty()) {
                            MobEffect mobEffect = ForgeRegistries.MOB_EFFECTS.getValue(new ResourceLocation(def.getPotionId()));
                            if (mobEffect != null) {
                                target.addEffect(new MobEffectInstance(mobEffect, def.getDurationSec() * 20, def.getAmplifier()));
                            }
                        }
                    });
                }

                // Hiển thị Hạt Particle nếu có
                if (def.getParticle() != null && !def.getParticle().isEmpty() && target.level() instanceof ServerLevel serverLevel) {
                    ParticleType<?> pType = ForgeRegistries.PARTICLE_TYPES.getValue(new ResourceLocation(def.getParticle()));
                    if (pType instanceof ParticleOptions pOptions) {
                        serverLevel.sendParticles(pOptions, target.getX(), target.getY() + 1, target.getZ(), 15, 0.3, 0.5, 0.3, 0.05);
                    }
                }
            }
        }
    }
}
