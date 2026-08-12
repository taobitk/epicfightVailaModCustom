package com.taobitk.originstats.handler;

import com.taobitk.originstats.OriginStatsMod;
import com.taobitk.originstats.capability.ManaProvider;
import com.taobitk.originstats.capability.PlayerStatsProvider;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = OriginStatsMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class HighLordSkillHandler {

    private static final UUID BUFF_ATK_UUID = UUID.nameUUIDFromBytes("OriginStats:HighLordPetBuffAtk".getBytes());

    public static void useHealSkill(ServerPlayer player) {
        player.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(stats -> {
            if (!"tier2_high_lord".equalsIgnoreCase(stats.getEvolvedClass()))
                return;

            int healLvl = stats.getStatLevel("highlord_pet_heal");
            if (healLvl <= 0) {
                player.sendSystemMessage(Component.literal("§cBạn chưa học Kỹ Năng Trị Thương Đệ!"));
                return;
            }

            player.getCapability(ManaProvider.MANA_CAPABILITY).ifPresent(mana -> {
                if (mana.getCurrentMana() < 40.0f) {
                    player.sendSystemMessage(Component.literal("§cKhông đủ Mana! (Cần 40 Mana)"));
                    return;
                }

                mana.consumeMana(40.0f);
                OriginStatsMod.syncPlayerMana(player);

                float healAmount = Math.min(30.0f, 3.0f * healLvl); // Base 3 + 3/cấp -> Level 10 = 30 HP

                ServerLevel level = player.serverLevel();
                AABB area = player.getBoundingBox().inflate(15.0);
                List<LivingEntity> companions = level.getEntitiesOfClass(LivingEntity.class, area,
                        entity -> isOwnerCompanion(entity, player));

                int healedCount = 0;
                for (LivingEntity minion : companions) {
                    minion.heal(healAmount);
                    level.sendParticles(ParticleTypes.HEART, minion.getX(), minion.getY() + 1.2, minion.getZ(), 8, 0.4,
                            0.4, 0.4, 0.1);
                    healedCount++;
                }

                level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME,
                        SoundSource.PLAYERS, 1.0f, 1.2f);
                level.sendParticles(ParticleTypes.HAPPY_VILLAGER, player.getX(), player.getY() + 1.0, player.getZ(), 30,
                        1.0, 1.0, 1.0, 0.1);

                player.sendSystemMessage(Component.literal("§a§l[THÁNH HỘ VƯƠNG] §fĐã trị thương §e"
                        + String.format("%.1f", healAmount) + " HP §fcho §b" + healedCount + " §fđệ lính xung quanh!"));
            });
        });
    }

    public static void useBuffSkill(ServerPlayer player) {
        player.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(stats -> {
            if (!"tier2_high_lord".equalsIgnoreCase(stats.getEvolvedClass()))
                return;

            int buffLvl = stats.getStatLevel("highlord_pet_buff_atk");
            if (buffLvl <= 0) {
                player.sendSystemMessage(Component.literal("§cBạn chưa học Kỹ Năng Buff Sát Thương Đệ!"));
                return;
            }

            player.getCapability(ManaProvider.MANA_CAPABILITY).ifPresent(mana -> {
                if (mana.getCurrentMana() < 35.0f) {
                    player.sendSystemMessage(Component.literal("§cKhông đủ Mana! (Cần 35 Mana)"));
                    return;
                }

                mana.consumeMana(35.0f);
                OriginStatsMod.syncPlayerMana(player);

                double atkBonus = Math.min(10.0, buffLvl); // +1 đến +10 ATK
                int durationSeconds = (int) (15 + (buffLvl * 1.5)); // 15s đến 30s
                int durationTicks = durationSeconds * 20;

                ServerLevel level = player.serverLevel();
                AABB area = player.getBoundingBox().inflate(15.0);
                List<LivingEntity> companions = level.getEntitiesOfClass(LivingEntity.class, area,
                        entity -> isOwnerCompanion(entity, player));

                int buffedCount = 0;
                for (LivingEntity minion : companions) {
                    AttributeInstance inst = minion.getAttribute(Attributes.ATTACK_DAMAGE);
                    if (inst != null) {
                        inst.removeModifier(BUFF_ATK_UUID);
                        inst.addTransientModifier(new AttributeModifier(BUFF_ATK_UUID, "HighLordPetAtkBuff", atkBonus,
                                AttributeModifier.Operation.ADDITION));
                        minion.getPersistentData().putInt("HighLordAtkBuffTicks", durationTicks);
                        level.sendParticles(ParticleTypes.FLAME, minion.getX(), minion.getY() + 1.2, minion.getZ(), 10,
                                0.4, 0.4, 0.4, 0.1);
                        buffedCount++;
                    }
                }

                level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WITHER_SPAWN,
                        SoundSource.PLAYERS, 0.5f, 1.8f);
                level.sendParticles(ParticleTypes.ENCHANTED_HIT, player.getX(), player.getY() + 1.0, player.getZ(), 35,
                        1.0, 1.0, 1.0, 0.1);

                player.sendSystemMessage(Component.literal("§c§l[CUỒNG NỔI] §fĐã tăng §e+" + (int) atkBonus
                        + " ATK §ftrong §b" + durationSeconds + "s §fcho §b" + buffedCount + " §fđệ lính!"));
            });
        });
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity == null || entity.level() == null || entity.level().isClientSide())
            return;

        if (entity.getPersistentData().contains("HighLordAtkBuffTicks")) {
            int ticks = entity.getPersistentData().getInt("HighLordAtkBuffTicks");
            if (ticks > 0) {
                entity.getPersistentData().putInt("HighLordAtkBuffTicks", ticks - 1);
            } else {
                entity.getPersistentData().remove("HighLordAtkBuffTicks");
                AttributeInstance inst = entity.getAttribute(Attributes.ATTACK_DAMAGE);
                if (inst != null) {
                    inst.removeModifier(BUFF_ATK_UUID);
                }
            }
        }
    }

    private static boolean isOwnerCompanion(LivingEntity entity, ServerPlayer player) {
        if (entity == player || !entity.isAlive())
            return false;
        return CompanionStatHandler.isCompanionOf(entity, player.getUUID());
    }
}
