package com.taobitk.shield;

import com.taobitk.shield.network.ShieldNetwork;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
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

        /**
         * Only true kill/void/starvation bypass the virtual shield.
         * Magic, Wither, Sonic Boom, Dragon Breath, Thorns, and modded boss skills
         * (many of which carry BYPASSES_EFFECTS) MUST be absorbed by the shield first.
         */
        private static boolean shouldBypassShield(DamageSource source) {
            return source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                    || source.is(DamageTypes.STARVE);
        }

        private static ShieldLogic.ShieldResult absorbWithShield(ServerPlayer player, DamageSource source, float amount) {
            CompoundTag pData = player.getPersistentData();
            double shieldCurrent = pData.getDouble("shieldCurrent");
            double shieldMax = pData.getDouble("shieldMax");
            int shieldIframe = pData.getInt("shieldIframe");
            float shieldLastDamage = pData.getFloat("shieldLastDamage");

            boolean hasShieldOrigin = player.getTags().contains(ShieldLogic.ORIGIN_SHIELD_TAG);
            ShieldLogic.ShieldResult result = ShieldLogic.processDamage(
                    shieldCurrent, shieldIframe, shieldLastDamage, amount, hasShieldOrigin);

            pData.putDouble("shieldCurrent", result.newShield);
            pData.putInt("shieldIframe", result.newIframe);
            pData.putFloat("shieldLastDamage", result.newLastDamage);
            ShieldNetwork.syncToPlayer(player, result.newShield, shieldMax);

            ServerLevel world = player.serverLevel();
            String attackerName = source.getEntity() != null ? source.getEntity().getName().getString()
                    : source.getMsgId();

            if (result.shieldBroken) {
                world.sendParticles(ParticleTypes.CRIT,
                        player.getX(), player.getY() + 1.0, player.getZ(),
                        25, 0.5, 0.5, 0.5, 0.1);
                world.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.ITEM_BREAK, SoundSource.PLAYERS, 1.0f, 0.8f);
                LOGGER.info("[Shield] SHIELD BROKEN! Leftover Damage: {}", result.leftoverDamage);
            } else if (!result.ignoredByIframe && result.canceled) {
                LOGGER.info("[Shield] Blocked impact: {} -> {} | Damage: {} (Eff: {}) | Shield Left: {}/{}",
                        attackerName, player.getScoreboardName(), amount, result.effectiveDamage, result.newShield, shieldMax);
                world.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                        player.getX(), player.getY() + 1.0, player.getZ(),
                        20, 0.4, 0.6, 0.4, 0.1);
                world.sendParticles(ParticleTypes.ENCHANTED_HIT,
                        player.getX(), player.getY() + 1.0, player.getZ(),
                        12, 0.3, 0.5, 0.3, 0.1);
                world.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 1.0f, 1.2f);
            }
            return result;
        }

        // ─── LAYER 1: LivingAttackEvent (LOWEST) ─────────────────────────────────
        // Running at LOWEST (receiveCanceled=false) lets Epic Fight Guard/Parry/Dodge
        // cancel successful defenses first (0 shield lost). Any failed guard, flank,
        // unblockable hit, or un-dodged attack reaches LOWEST and is absorbed by shield.
        @SubscribeEvent(priority = EventPriority.LOWEST)
        public static void onLivingAttack(LivingAttackEvent event) {
            if (!(event.getEntity() instanceof ServerPlayer player))
                return;
            if (player.level().isClientSide() || player.isDeadOrDying())
                return;

            DamageSource source = event.getSource();
            if (shouldBypassShield(source))
                return;

            CompoundTag pData = player.getPersistentData();
            double shieldCurrent = pData.getDouble("shieldCurrent");
            float amount = event.getAmount();

            if (shieldCurrent <= 0.0 || amount <= 0.0f)
                return;

            ShieldLogic.ShieldResult result = absorbWithShield(player, source, amount);
            if (result.shieldBroken) {
                pData.putFloat("shieldLeftover", result.leftoverDamage);
                pData.putInt("shieldLeftoverTick", player.tickCount);
            } else if (result.ignoredByIframe || result.canceled) {
                event.setCanceled(true);
            }
        }

        // ─── LAYER 2: LivingHurtEvent (LOWEST) ───────────────────────────────────
        // Forwards genuine same-tick shield-break overflow, and catches any mod that
        // skipped LivingAttackEvent (e.g. direct hurt/event dispatch).
        @SubscribeEvent(priority = EventPriority.LOWEST)
        public static void onLivingHurt(LivingHurtEvent event) {
            if (!(event.getEntity() instanceof ServerPlayer player))
                return;
            if (player.level().isClientSide() || player.isDeadOrDying())
                return;

            CompoundTag pData = player.getPersistentData();
            if (pData.contains("shieldLeftover")) {
                float leftover = pData.getFloat("shieldLeftover");
                int leftoverTick = pData.getInt("shieldLeftoverTick");
                pData.remove("shieldLeftover");
                pData.remove("shieldLeftoverTick");
                if (leftoverTick == player.tickCount) {
                    event.setAmount(leftover);
                    pData.putInt("shieldBreakTick", player.tickCount);
                    return;
                }
            }

            DamageSource source = event.getSource();
            if (shouldBypassShield(source))
                return;

            double shieldCurrent = pData.getDouble("shieldCurrent");
            float amount = event.getAmount();
            if (shieldCurrent <= 0.0 || amount <= 0.0f)
                return;

            ShieldLogic.ShieldResult result = absorbWithShield(player, source, amount);
            if (result.shieldBroken) {
                event.setAmount(result.leftoverDamage);
                pData.putInt("shieldBreakTick", player.tickCount);
            } else if (result.ignoredByIframe || result.canceled) {
                event.setCanceled(true);
            }
        }

        // ─── LAYER 3: LivingDamageEvent (LOWEST) ─────────────────────────────────
        // Final safety net right before setHealth(): catches mods calling actuallyHurt()
        // or firing LivingDamageEvent directly while shieldCurrent > 0.
        @SubscribeEvent(priority = EventPriority.LOWEST)
        public static void onLivingDamage(LivingDamageEvent event) {
            if (!(event.getEntity() instanceof ServerPlayer player))
                return;
            if (player.level().isClientSide() || player.isDeadOrDying())
                return;

            CompoundTag pData = player.getPersistentData();
            if (pData.contains("shieldBreakTick") && pData.getInt("shieldBreakTick") == player.tickCount) {
                pData.putInt("shieldBreakTick", -1);
                return;
            }

            DamageSource source = event.getSource();
            if (shouldBypassShield(source))
                return;

            double shieldCurrent = pData.getDouble("shieldCurrent");
            float amount = event.getAmount();
            if (shieldCurrent <= 0.0 || amount <= 0.0f)
                return;

            ShieldLogic.ShieldResult result = absorbWithShield(player, source, amount);
            if (result.shieldBroken) {
                event.setAmount(result.leftoverDamage);
            } else if (result.ignoredByIframe || result.canceled) {
                event.setCanceled(true);
            }
        }

        // ─── 4. Quản lý I-Frames, Dọn Leftover Cũ & Hồi Giáp Ảo (PlayerTickEvent) ─
        @SubscribeEvent
        public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
            if (event.phase != TickEvent.Phase.END)
                return;
            if (!(event.player instanceof ServerPlayer player))
                return;

            CompoundTag pData = player.getPersistentData();

            // Clear stale shieldLeftover if a shield-breaking attack was cancelled before LivingHurtEvent
            if (pData.contains("shieldLeftover") && pData.getInt("shieldLeftoverTick") < player.tickCount - 1) {
                pData.remove("shieldLeftover");
                pData.remove("shieldLeftoverTick");
            }

            // 1. Đếm lùi shieldIframe mỗi tick
            int iframe = pData.getInt("shieldIframe");
            if (iframe > 0) {
                iframe--;
                pData.putInt("shieldIframe", iframe);
                if (iframe == 0) {
                    pData.putFloat("shieldLastDamage", 0.0f);
                }
            }

            // 2. Hồi Giáp Ảo mượt mà 10 FPS (mỗi 2 tick)
            if (player.tickCount % 2 != 0)
                return;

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

            // Chỉ hồi Giáp Ảo khi không trong thời gian chịu đòn (iframe == 0)
            if (iframe == 0 && currentShield < maxShield) {
                float maxHP = player.getMaxHealth();
                boolean hasShieldOrigin = player.getTags().contains(ShieldLogic.ORIGIN_SHIELD_TAG);
                double regenPerStep = ShieldLogic.calculateRegenPerSecond(maxHP, armor, toughness, hasShieldOrigin) / 10.0;
                currentShield = Math.min(maxShield, currentShield + regenPerStep);
            }

            currentShield = Math.max(0, Math.min(maxShield, currentShield));

            pData.putDouble("shieldCurrent", currentShield);
            pData.putDouble("shieldMax", maxShield);

            ShieldNetwork.syncToPlayer(player, currentShield, maxShield);
        }
    }
}
