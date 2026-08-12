package com.taobitk.originstats.handler;

import com.taobitk.originstats.capability.PlayerStatsProvider;
import com.taobitk.originstats.stats.EvolutionConfigLoader;
import com.taobitk.originstats.stats.EvolutionDefinition;
import com.taobitk.originstats.stats.StatConfigLoader;
import com.taobitk.originstats.stats.StatDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

@Mod.EventBusSubscriber(modid = "originstats", bus = Mod.EventBusSubscriber.Bus.FORGE)
public class WarriorPassiveHandler {

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.player == null || event.player.level() == null || event.player.level().isClientSide()) return;

        if (event.player.tickCount % 40 == 0 && event.player instanceof ServerPlayer player) {
            player.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(cap -> {
                // 1. Quét passiveEffects từ class tiến hóa trong evolutions.json
                String evolvedClass = cap.getEvolvedClass();
                if (evolvedClass != null && !evolvedClass.isEmpty()) {
                    EvolutionDefinition evo = EvolutionConfigLoader.getEvolution(evolvedClass);
                    if (evo != null && evo.getPassiveEffects() != null) {
                        for (EvolutionDefinition.PassiveEffect pe : evo.getPassiveEffects()) {
                            applyEffect(player, pe.getEffect(), pe.getAmplifier(), pe.isAmbient(), pe.isVisible(), pe.isShowIcon());
                        }
                    }
                }

                // 2. Quét passiveEffects từ các chỉ số đã nâng trong stats.json
                for (StatDefinition stat : StatConfigLoader.getAllStats()) {
                    int lvl = cap.getStatLevel(stat.getId());
                    if (lvl > 0 && stat.getPassiveEffects() != null) {
                        for (StatDefinition.PassiveEffect pe : stat.getPassiveEffects()) {
                            applyEffect(player, pe.getEffect(), pe.getAmplifier(), pe.isAmbient(), pe.isVisible(), pe.isShowIcon());
                        }
                    }
                }
            });
        }
    }

    private static void applyEffect(ServerPlayer player, String effectId, int amplifier, boolean ambient, boolean visible, boolean showIcon) {
        if (effectId == null) return;
        MobEffect effect = ForgeRegistries.MOB_EFFECTS.getValue(new ResourceLocation(effectId));
        if (effect == null) return;

        MobEffectInstance cur = player.getEffect(effect);
        if (cur == null || cur.getAmplifier() < amplifier) {
            player.addEffect(new MobEffectInstance(effect, 300, amplifier, ambient, visible, showIcon));
        }
    }
}
