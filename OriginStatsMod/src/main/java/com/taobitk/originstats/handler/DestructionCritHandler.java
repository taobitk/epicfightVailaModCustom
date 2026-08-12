package com.taobitk.originstats.handler;

import com.taobitk.originstats.capability.PlayerStatsProvider;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "originstats", bus = Mod.EventBusSubscriber.Bus.FORGE)
public class DestructionCritHandler {

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.getSource().getEntity() instanceof ServerPlayer player) {
            player.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(cap -> {
                if ("tier2_destruction".equalsIgnoreCase(cap.getEvolvedClass())) {
                    int rateLvl = cap.getStatLevel("destruction_crit_rate");
                    int dmgLvl = cap.getStatLevel("destruction_crit_dmg");

                    // Tỷ lệ chí mạng: 10% gốc + 5%/cấp (tối đa 100%)
                    float critChance = 0.10f + (rateLvl * 0.05f);

                    if (player.getRandom().nextFloat() < critChance) {
                        // Sát thương chí mạng: 150% gốc + 10%/cấp (tối đa 300%)
                        float critMultiplier = 1.50f + (dmgLvl * 0.10f);

                        event.setAmount(event.getAmount() * critMultiplier);

                        // Phát âm thanh chém chí mạng
                        player.level().playSound(
                                null,
                                event.getEntity().getX(),
                                event.getEntity().getY(),
                                event.getEntity().getZ(),
                                SoundEvents.PLAYER_ATTACK_CRIT,
                                SoundSource.PLAYERS,
                                1.0f,
                                1.0f
                        );

                        // Bắn hạt particle CRIT xung quanh nạn nhân
                        if (player.level() instanceof ServerLevel serverLevel) {
                            serverLevel.sendParticles(
                                    ParticleTypes.CRIT,
                                    event.getEntity().getX(),
                                    event.getEntity().getY() + 1.0,
                                    event.getEntity().getZ(),
                                    20,
                                    0.3,
                                    0.5,
                                    0.3,
                                    0.2
                            );
                        }
                    }
                }
            });
        }
    }
}
