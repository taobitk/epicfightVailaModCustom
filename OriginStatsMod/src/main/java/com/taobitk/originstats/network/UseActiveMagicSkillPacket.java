package com.taobitk.originstats.network;

import com.taobitk.originstats.OriginStatsMod;
import com.taobitk.originstats.capability.ManaProvider;
import com.taobitk.originstats.capability.PlayerStatsProvider;
import com.taobitk.originstats.effect.ModEffects;
import com.taobitk.originstats.handler.MagicAssassinHandler;
import com.taobitk.originstats.util.EffekseerVFXHelper;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.network.NetworkEvent;

import java.util.List;
import java.util.function.Supplier;

public class UseActiveMagicSkillPacket {
    private final int slotIndex; // 1 = Phím Z, 2 = Phím X

    public UseActiveMagicSkillPacket(int slotIndex) {
        this.slotIndex = slotIndex;
    }

    public UseActiveMagicSkillPacket(FriendlyByteBuf buf) {
        this.slotIndex = buf.readInt();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeInt(slotIndex);
    }

    public static void handle(UseActiveMagicSkillPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player == null)
                return;

            player.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(cap -> {
                if ("tier2_high_lord".equalsIgnoreCase(cap.getEvolvedClass())) {
                    if (msg.slotIndex == 1) {
                        com.taobitk.originstats.handler.HighLordSkillHandler.useHealSkill(player);
                    } else if (msg.slotIndex == 2) {
                        com.taobitk.originstats.handler.HighLordSkillHandler.useBuffSkill(player);
                    }
                    return;
                }

                if ("tier2_summoner_lord".equalsIgnoreCase(cap.getEvolvedClass())) {
                    if (msg.slotIndex == 1) {
                        com.taobitk.originstats.handler.SummonerStaffHandler.useSummonSkill(player);
                    }
                    return;
                }

                if ("tier2_elemental_archer".equalsIgnoreCase(cap.getEvolvedClass())) {
                    final int requiredMana = 50;
                    player.getCapability(ManaProvider.MANA_CAPABILITY).ifPresent(mana -> {
                        if (mana.getCurrentMana() < requiredMana) {
                            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                                    SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.8f, 1.0f);
                            player.sendSystemMessage(Component.literal("§c⚠️ Không đủ Mana! (Cần 50 Mana)"), true);
                            return;
                        }

                        mana.consumeMana(requiredMana);
                        OriginStatsMod.syncPlayerMana(player);

                        if (msg.slotIndex == 1) { // Phím Z: Hồi Máu (50 Mana)
                            player.heal(10.0f); // 10 HP
                            player.addEffect(new MobEffectInstance(net.minecraft.world.effect.MobEffects.REGENERATION, 20 * 20, 1)); // Regen II 20s
                            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0f, 1.2f);
                            if (player.level() instanceof ServerLevel serverLevel) {
                                serverLevel.sendParticles(ParticleTypes.HEART, player.getX(), player.getY() + 1.2, player.getZ(), 12, 0.4, 0.5, 0.4, 0.05);
                            }
                            player.sendSystemMessage(Component.literal("§a💖 Kích hoạt Hồi Máu Siêu Cấp! (+10 Máu & Regeneration II)"), true);
                        } else if (msg.slotIndex == 2) { // Phím X: Giáp Ảo (50 Mana)
                            player.setAbsorptionAmount(player.getAbsorptionAmount() + 20.0f); // 10 Tim Vàng
                            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                                    SoundEvents.ARMOR_EQUIP_DIAMOND, SoundSource.PLAYERS, 1.0f, 1.0f);
                            if (player.level() instanceof ServerLevel serverLevel) {
                                serverLevel.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, player.getX(), player.getY() + 1.2, player.getZ(), 15, 0.4, 0.5, 0.4, 0.1);
                            }
                            player.sendSystemMessage(Component.literal("§e🛡️ Kích hoạt Giáp Ảo Bảo Vệ! (+10 Tim Vàng)"), true);
                        }
                    });
                    return;
                }

                if ("tier2_magic_assassin".equalsIgnoreCase(cap.getEvolvedClass())) {
                    String equippedSkill = (msg.slotIndex == 1) ? cap.getActiveSkill1() : cap.getActiveSkill2();
                    if (equippedSkill == null || equippedSkill.isEmpty()) {
                        player.sendSystemMessage(Component.literal("§c⚠️ Slot " + msg.slotIndex + " chưa gán kỹ năng ma thuật!"), true);
                        return;
                    }

                    // --- 1. KIỂM TRA MANA THÍCH HỢP TỪNG KỸ NĂNG ---
                    int requiredMana = 30; // Mặc định Ma Hỏa (fire) & Băng Sương (frost) = 30 Mana
                    if ("truedmg".equalsIgnoreCase(equippedSkill) || "steal".equalsIgnoreCase(equippedSkill)) {
                        requiredMana = 40; // Sát Thương Chuẩn (truedmg) & Tước Đoạt (steal) = 40 Mana
                    }

                    final int finalManaCost = requiredMana;
                    player.getCapability(ManaProvider.MANA_CAPABILITY).ifPresent(mana -> {
                        if (mana.getCurrentMana() < finalManaCost) {
                            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                                    SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.8f, 1.0f);
                            player.sendSystemMessage(Component.literal("§c⚠️ Không đủ Mana! (Cần " + finalManaCost + " Mana)"), true);
                            return;
                        }

                        // Trừ Mana theo kỹ năng & Đồng bộ về Client
                        mana.consumeMana(finalManaCost);
                        OriginStatsMod.syncPlayerMana(player);

                        int fireLvl = cap.getStatLevel("magic_fire");
                        int frostLvl = cap.getStatLevel("magic_frost");
                        int trueLvl = cap.getStatLevel("magic_truedmg");
                        int stealLvl = cap.getStatLevel("magic_steal");

                        ServerLevel serverLevel = (ServerLevel) player.level();
                        double px = player.getX();
                        double py = player.getY();
                        double pz = player.getZ();

                        // --- 2. HIỆU ỨNG MA THUẬT RỰC RỠ NGAY VỊ TRÍ PLAYER CHỦ THỂ ---
                        EffekseerVFXHelper.spawnVFX(player, "aaa_particles:effeks/debug.efkefc");

                        if ("fire".equalsIgnoreCase(equippedSkill)) {
                            player.level().playSound(null, px, py, pz, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 1.2f, 0.9f);
                            player.level().playSound(null, px, py, pz, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.5f, 1.4f);
                            serverLevel.sendParticles(ParticleTypes.FLAME, px, py + 1.0, pz, 30, 0.6, 0.6, 0.6, 0.1);
                            serverLevel.sendParticles(ParticleTypes.LAVA, px, py + 1.0, pz, 15, 0.5, 0.5, 0.5, 0.05);
                        } else if ("frost".equalsIgnoreCase(equippedSkill)) {
                            player.level().playSound(null, px, py, pz, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.2f, 1.5f);
                            player.level().playSound(null, px, py, pz, SoundEvents.PLAYER_HURT_FREEZE, SoundSource.PLAYERS, 1.0f, 0.8f);
                            serverLevel.sendParticles(ParticleTypes.SNOWFLAKE, px, py + 1.0, pz, 35, 0.7, 0.7, 0.7, 0.08);
                            serverLevel.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, px, py + 1.0, pz, 15, 0.4, 0.4, 0.4, 0.05);
                        } else if ("truedmg".equalsIgnoreCase(equippedSkill)) {
                            player.level().playSound(null, px, py, pz, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 0.8f, 1.6f);
                            player.level().playSound(null, px, py, pz, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 1.2f, 1.2f);
                            serverLevel.sendParticles(ParticleTypes.DRAGON_BREATH, px, py + 1.0, pz, 30, 0.6, 0.6, 0.6, 0.1);
                            serverLevel.sendParticles(ParticleTypes.END_ROD, px, py + 1.0, pz, 20, 0.5, 0.5, 0.5, 0.1);
                        } else if ("steal".equalsIgnoreCase(equippedSkill)) {
                            player.level().playSound(null, px, py, pz, SoundEvents.WITCH_DRINK, SoundSource.PLAYERS, 1.2f, 0.9f);
                            player.level().playSound(null, px, py, pz, SoundEvents.WITHER_SHOOT, SoundSource.PLAYERS, 0.6f, 1.5f);
                            serverLevel.sendParticles(ParticleTypes.WITCH, px, py + 1.0, pz, 30, 0.6, 0.6, 0.6, 0.08);
                            serverLevel.sendParticles(ParticleTypes.HEART, px, py + 1.2, pz, 8, 0.3, 0.3, 0.3, 0.05);
                        }

                        // --- 3. QUÉT VÀ GÂY SÁT THƯƠNG MA THUẬT AOE XUNG QUANH 6 METERS ---
                        AABB box = player.getBoundingBox().inflate(6.0);
                        List<LivingEntity> targets = player.level().getEntitiesOfClass(LivingEntity.class, box,
                                e -> e != player && !MagicAssassinHandler.isFriendly(player, e));

                        for (LivingEntity target : targets) {
                            // Ghi Caster vào ModEffects registry & NBT nạn nhân
                            ModEffects.registerCaster(target, player);

                            if ("fire".equalsIgnoreCase(equippedSkill) && fireLvl > 0) {
                                float dmg = 10.0f + (fireLvl * 2.0f);
                                target.hurt(player.damageSources().indirectMagic(player, player), dmg);
                                target.addEffect(new MobEffectInstance(ModEffects.FIRE_DOT.get(), (10 + fireLvl) * 20, fireLvl - 1));
                                EffekseerVFXHelper.spawnVFX(target, "aaa_particles:effeks/debug.efkefc");
                            } else if ("frost".equalsIgnoreCase(equippedSkill) && frostLvl > 0) {
                                float dmg = 5.0f + (frostLvl * 1.0f);
                                target.hurt(player.damageSources().indirectMagic(player, player), dmg);
                                target.addEffect(new MobEffectInstance(ModEffects.FROST_DOT.get(), (10 + frostLvl) * 20, frostLvl - 1));
                                EffekseerVFXHelper.spawnVFX(target, "aaa_particles:effeks/debug.efkefc");
                            } else if ("truedmg".equalsIgnoreCase(equippedSkill) && trueLvl > 0) {
                                float dmg = 5.0f + (trueLvl * 1.0f);
                                target.hurt(player.damageSources().indirectMagic(player, player), dmg);
                                target.addEffect(new MobEffectInstance(ModEffects.TRUE_DMG_DOT.get(), (10 + trueLvl) * 20, trueLvl - 1));
                                EffekseerVFXHelper.spawnVFX(target, "aaa_particles:effeks/debug.efkefc");
                            } else if ("steal".equalsIgnoreCase(equippedSkill) && stealLvl > 0) {
                                float dmg = 5.0f + (stealLvl * 1.0f);
                                target.hurt(player.damageSources().indirectMagic(player, player), dmg);
                                target.addEffect(new MobEffectInstance(ModEffects.STEAL_DOT.get(), (10 + stealLvl) * 20, stealLvl - 1));

                                // GIẢM CHỈ SỐ HỒI PHỤC: CỐ ĐỊNH CHỈ HỒI 1.0 HP (0.5 TIM) VÀ CHỈ 1 THÔI!
                                player.heal(1.0f);
                                EffekseerVFXHelper.spawnVFX(target, "aaa_particles:effeks/debug.efkefc");
                            }
                        }
                    });
                }
            });
        });
        ctx.setPacketHandled(true);
    }
}
