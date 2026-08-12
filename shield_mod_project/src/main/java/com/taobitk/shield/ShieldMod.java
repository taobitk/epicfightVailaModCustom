package com.taobitk.shield;

import com.taobitk.shield.network.ShieldNetwork;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod(ShieldMod.MODID)
public class ShieldMod {
    public static final String MODID = "shield_mod";
    private static final Logger LOGGER = LogManager.getLogger();

    public ShieldMod() {
        ShieldNetwork.register();
        LOGGER.info("Taobitk Shield Mod initialized cleanly!");
    }

    @EventBusSubscriber(modid = MODID, bus = EventBusSubscriber.Bus.FORGE)
    public static class Events {

        // ─── 1. HỦY ĐÒN ĐÁNH TỪ GIAI ĐOẠN VA CHẠM ĐẦU TIÊN (LivingAttackEvent) ───
        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public static void onLivingAttack(LivingAttackEvent event) {
            if (!(event.getEntity() instanceof ServerPlayer player))
                return;
            if (player.level().isClientSide() || player.isDeadOrDying())
                return;

            DamageSource source = event.getSource();
            if (source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_EFFECTS) ||
                    source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
                return;
            }

            // Nhường cho EpicFight nếu đang Parry/Guard
            try {
                if (ShieldModCompat.isGuarding(player))
                    return;
            } catch (Throwable t) {
                if (player.isBlocking())
                    return;
            }

            CompoundTag pData = player.getPersistentData();
            double shieldCurrent = pData.getDouble("shieldCurrent");
            double shieldMax = pData.getDouble("shieldMax");
            float amount = event.getAmount();

            if (shieldCurrent > 0.0 && amount > 0.0f) {
                ServerLevel world = player.serverLevel();
                String attackerName = source.getEntity() != null ? source.getEntity().getName().getString()
                        : "Unknown Source";

                if (shieldCurrent >= amount) {
                    // Giáp ảo gánh toàn bộ đòn đánh
                    shieldCurrent -= amount;
                    pData.putDouble("shieldCurrent", shieldCurrent);

                    // Đồng bộ 0ms về Client
                    ShieldNetwork.syncToPlayer(player, shieldCurrent, shieldMax);

                    LOGGER.info("[Shield] Blocked impact: {} -> {} | Damage: {} | Shield Left: {}/{}",
                            attackerName, player.getScoreboardName(), amount, shieldCurrent, shieldMax);

                    // Hiệu ứng hạt tia lửa điện + hạt ngọc + âm thanh đỡ đòn
                    world.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                            player.getX(), player.getY() + 1.0, player.getZ(),
                            20, 0.4, 0.6, 0.4, 0.1);
                    world.sendParticles(ParticleTypes.ENCHANTED_HIT,
                            player.getX(), player.getY() + 1.0, player.getZ(),
                            12, 0.3, 0.5, 0.3, 0.1);
                    world.playSound(null, player.getX(), player.getY(), player.getZ(),
                            SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 1.0f, 1.2f);

                    // HỦY ĐÒN ĐÁNH TỪ BƯỚC VA CHẠM ĐẦU TIÊN (HỦY THUẦN TÚY 100%)
                    event.setCanceled(true);
                } else {
                    // Giáp ảo vỡ, trừ sạch shieldCurrent và lưu phần sát thương dư thừa
                    float leftover = amount - (float) shieldCurrent;
                    pData.putDouble("shieldCurrent", 0.0);
                    pData.putFloat("shieldLeftover", leftover);

                    ShieldNetwork.syncToPlayer(player, 0.0, shieldMax);

                    world.sendParticles(ParticleTypes.CRIT,
                            player.getX(), player.getY() + 1.0, player.getZ(),
                            25, 0.5, 0.5, 0.5, 0.1);
                    world.playSound(null, player.getX(), player.getY(), player.getZ(),
                            SoundEvents.ITEM_BREAK, SoundSource.PLAYERS, 1.0f, 0.8f);

                    LOGGER.info("[Shield] SHIELD BROKEN! Leftover Damage: {}", leftover);
                }
            }
        }

        // ─── 2. Chuyển giao Sát thương Dư thừa khi Vỡ Giáp (LivingHurtEvent) ─────
        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public static void onLivingHurt(LivingHurtEvent event) {
            if (!(event.getEntity() instanceof ServerPlayer player))
                return;

            CompoundTag pData = player.getPersistentData();
            if (pData.contains("shieldLeftover")) {
                float leftover = pData.getFloat("shieldLeftover");
                pData.remove("shieldLeftover");

                // Đặt phần sát thương dư thừa đi tiếp vào HP
                event.setAmount(leftover);
            }
        }

        // ─── 3. Hồi Giáp Ảo (10 FPS Smooth Regen) ──────────────────────────────
        @SubscribeEvent
        public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
            if (event.phase != TickEvent.Phase.END)
                return;
            if (!(event.player instanceof ServerPlayer player))
                return;

            if (player.tickCount % 2 != 0)
                return;

            CompoundTag pData = player.getPersistentData();

            double armor = player.getAttributeValue(Attributes.ARMOR);
            double toughness = player.getAttributeValue(Attributes.ARMOR_TOUGHNESS);

            double maxShield = 0.0;
            if (armor > 0) {
                maxShield = (armor * 3.0) * (1.0 + toughness * 0.10);
            }

            if (!pData.contains("shieldCurrent")) {
                pData.putDouble("shieldCurrent", maxShield);
            }

            double currentShield = pData.getDouble("shieldCurrent");

            // Hồi Giáp Ảo mượt mà 10 FPS (5% HP / giây)
            if (currentShield < maxShield) {
                float maxHP = player.getMaxHealth();
                double regenPerStep = (maxHP * 0.05) / 10.0;
                currentShield = Math.min(maxShield, currentShield + regenPerStep);
            }

            currentShield = Math.max(0, Math.min(maxShield, currentShield));

            pData.putDouble("shieldCurrent", currentShield);
            pData.putDouble("shieldMax", maxShield);

            ShieldNetwork.syncToPlayer(player, currentShield, maxShield);
        }
    }
}
