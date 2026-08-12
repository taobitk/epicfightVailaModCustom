package com.taobitk.originstats.handler;

import com.taobitk.originstats.capability.PlayerStatsProvider;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.UUID;

@Mod.EventBusSubscriber(modid = "originstats", bus = Mod.EventBusSubscriber.Bus.FORGE)
public class MagicAssassinHandler {

    /**
     * Kiểm tra vũ khí bị cấm dành cho Sát Thủ Ma Thuật (Cung, Nỏ, Kiếm Mortis)
     */
    public static boolean isForbiddenWeapon(ItemStack stack) {
        if (stack == null || stack.isEmpty())
            return false;
        Item item = stack.getItem();
        if (item instanceof BowItem || item instanceof CrossbowItem) {
            return true;
        }

        ResourceLocation rl = ForgeRegistries.ITEMS.getKey(item);
        if (rl != null) {
            String path = rl.toString().toLowerCase();
            if (path.contains("bow") || path.contains("crossbow") || path.contains("mortis")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Kiểm tra và bảo vệ đồng đội FTB Teams & đệ lính Petting/HumCP
     */
    public static boolean isFriendly(ServerPlayer attacker, LivingEntity target) {
        if (target == null || attacker == null)
            return true;
        if (target == attacker)
            return true;

        // 1. Vanilla Minecraft Team check
        if (target.isAlliedTo(attacker) || attacker.isAlliedTo(target))
            return true;

        // 2. FTB Teams Mod Team check via Reflection (Tránh lỗi IDE compile classpath)
        try {
            if (net.minecraftforge.fml.ModList.get().isLoaded("ftbteams")) {
                Class<?> apiClass = Class.forName("dev.ftb.mods.ftbteams.api.FTBTeamsAPI");
                Object apiInstance = apiClass.getMethod("api").invoke(null);
                Boolean isLoaded = (Boolean) apiClass.getMethod("isManagerLoaded").invoke(apiInstance);
                if (Boolean.TRUE.equals(isLoaded)) {
                    Object manager = apiClass.getMethod("getManager").invoke(apiInstance);
                    if (target instanceof ServerPlayer targetPlayer) {
                        java.lang.reflect.Method sameTeamMethod = manager.getClass().getMethod("arePlayersInSameTeam",
                                java.util.UUID.class, java.util.UUID.class);
                        Boolean sameTeam = (Boolean) sameTeamMethod.invoke(manager, attacker.getUUID(),
                                targetPlayer.getUUID());
                        if (Boolean.TRUE.equals(sameTeam)) {
                            return true;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }

        // 3. Petting / OwnableEntity check
        if (target instanceof OwnableEntity ownable) {
            UUID ownerUuid = ownable.getOwnerUUID();
            if (attacker.getUUID().equals(ownerUuid))
                return true;

            if (ownerUuid != null && attacker.getServer() != null) {
                ServerPlayer ownerPlayer = attacker.getServer().getPlayerList().getPlayer(ownerUuid);
                if (ownerPlayer != null && isFriendly(attacker, ownerPlayer)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Khóa Chuột Trái tấn công mục tiêu (Attack Entity) bằng Cung & Kiếm Mortis
     */
    @SubscribeEvent
    public static void onAttackEntity(AttackEntityEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            player.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(cap -> {
                if ("tier2_magic_assassin".equalsIgnoreCase(cap.getEvolvedClass())) {
                    if (isForbiddenWeapon(player.getMainHandItem())) {
                        event.setCanceled(true);
                        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                                SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.8f, 1.0f);
                        player.sendSystemMessage(
                                Component.literal("§c⛔ Sát Thủ Ma Thuật bị CẤM sử dụng Cung và Kiếm Mortis!"), true);
                    }
                }
            });
        }
    }

    /**
     * Khóa Chuột Trái vung chém / click item (Left Click Empty & Right Click Item)
     * bằng Cung & Kiếm Mortis
     */
    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            player.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(cap -> {
                if ("tier2_magic_assassin".equalsIgnoreCase(cap.getEvolvedClass())) {
                    if (isForbiddenWeapon(event.getItemStack())) {
                        event.setCanceled(true);
                        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                                SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.8f, 1.0f);
                        player.sendSystemMessage(
                                Component.literal("§c⛔ Sát Thủ Ma Thuật bị CẤM sử dụng Cung và Kiếm Mortis!"), true);
                    }
                }
            });
        }
    }

    /**
     * Ngăn cấm Sát Thủ Ma Thuật kéo/sử dụng Cung & Kiếm Mortis (Right Click Hold)
     */
    @SubscribeEvent
    public static void onUseItemStart(LivingEntityUseItemEvent.Start event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            player.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(cap -> {
                if ("tier2_magic_assassin".equalsIgnoreCase(cap.getEvolvedClass())) {
                    if (isForbiddenWeapon(event.getItem())) {
                        event.setCanceled(true);
                        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                                SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.8f, 1.0f);
                        player.sendSystemMessage(
                                Component.literal("§c⛔ Sát Thủ Ma Thuật bị CẤM sử dụng Cung và Kiếm Mortis!"), true);
                    }
                }
            });
        }
    }

    /**
     * Xử lý sát thương đòn chém cận chiến & Kích hoạt kỹ năng bị động độc lập
     */
    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.getSource().getEntity() instanceof ServerPlayer player) {
            LivingEntity victim = event.getEntity();
            if (isFriendly(player, victim))
                return;

            player.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(cap -> {
                if ("tier2_magic_assassin".equalsIgnoreCase(cap.getEvolvedClass())) {

                    // 1. KIỂM TRA CẤM VŨ KHÍ: Cung & Kiếm Mortis không được phép gây sát thương
                    if (isForbiddenWeapon(player.getMainHandItem())) {
                        event.setCanceled(true);
                        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                                SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.8f, 1.0f);
                        player.sendSystemMessage(
                                Component.literal("§c⛔ Sát Thủ Ma Thuật bị CẤM sử dụng Cung và Kiếm Mortis!"), true);
                        return;
                    }

                    // 2. CÁCH LY PHÉP THUẬT: Chiêu chủ động gây sát thương phép (MAGIC) sẽ KHÔNG tự
                    // động kích hoạt chiêu bị động
                    if (event.getSource().is(DamageTypes.MAGIC) || event.getSource().is(DamageTypes.INDIRECT_MAGIC)) {
                        return;
                    }

                    int fireLvl = cap.getStatLevel("magic_fire");
                    int frostLvl = cap.getStatLevel("magic_frost");
                    int trueLvl = cap.getStatLevel("magic_truedmg");
                    int stealLvl = cap.getStatLevel("magic_steal");

                    // Ghi Caster vào ModEffects registry & NBT nạn nhân
                    com.taobitk.originstats.effect.ModEffects.registerCaster(victim, player);

                    // 3. 🔥 Hệ Lửa Bị Động
                    if (fireLvl > 0 && cap.isPassiveEquipped("fire")) {
                        int durationTicks = (fireLvl >= 10 ? 10 : 5) * 20; // Lv 1-9 = 5s, Lv 10 (Max) = 10s
                        victim.addEffect(new MobEffectInstance(com.taobitk.originstats.effect.ModEffects.FIRE_DOT.get(),
                                durationTicks, fireLvl - 1, false, true));
                    }

                    // 4. 🧊 Hệ Băng Bị Động
                    if (frostLvl > 0 && cap.isPassiveEquipped("frost")) {
                        int durationTicks = (frostLvl >= 10 ? 10 : 5) * 20; // Lv 1-9 = 5s, Lv 10 (Max) = 10s
                        victim.addEffect(
                                new MobEffectInstance(com.taobitk.originstats.effect.ModEffects.FROST_DOT.get(),
                                        durationTicks, frostLvl - 1, false, true));
                    }

                    // 5. ⚡ Sát Thương Chuẩn Bị Động
                    if (trueLvl > 0 && cap.isPassiveEquipped("truedmg")) {
                        int durationTicks = (trueLvl >= 10 ? 10 : 5) * 20; // Lv 1-9 = 5s, Lv 10 (Max) = 10s
                        victim.addEffect(
                                new MobEffectInstance(com.taobitk.originstats.effect.ModEffects.TRUE_DMG_DOT.get(),
                                        durationTicks, trueLvl - 1, false, true));
                    }

                    // 6. 🩸 Hệ Tước Đoạt Bị Động
                    if (stealLvl > 0 && cap.isPassiveEquipped("steal")) {
                        int durationTicks = (stealLvl >= 10 ? 10 : 5) * 20; // Lv 1-9 = 5s, Lv 10 (Max) = 10s
                        victim.addEffect(
                                new MobEffectInstance(com.taobitk.originstats.effect.ModEffects.STEAL_DOT.get(),
                                        durationTicks, stealLvl - 1, false, true));

                        // Hồi máu & Stamina cho người chơi (Chỉ hồi 1.0 HP = 0.5 Tim cố định!)
                        player.heal(1.0f);

                        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                                SoundEvents.WITCH_DRINK, SoundSource.PLAYERS, 0.5f, 1.2f);
                        if (player.level() instanceof ServerLevel serverLevel) {
                            serverLevel.sendParticles(ParticleTypes.HEART, player.getX(), player.getY() + 1.0,
                                    player.getZ(), 5, 0.2, 0.3, 0.2, 0.05);
                        }
                    }
                }
            });
        }
    }

    /**
     * HỦY HOÀN TOÀN HIỆU ỨNG DOT NGAY TRƯỚC KHI GÁN VÀO ĐỒNG ĐỘI/PET
     */
    @SubscribeEvent
    public static void onEffectApplicable(net.minecraftforge.event.entity.living.MobEffectEvent.Applicable event) {
        if (event.getEntity() == null) return;
        net.minecraft.world.effect.MobEffect effect = event.getEffectInstance().getEffect();
        if (effect == com.taobitk.originstats.effect.ModEffects.FIRE_DOT.get() ||
            effect == com.taobitk.originstats.effect.ModEffects.FROST_DOT.get() ||
            effect == com.taobitk.originstats.effect.ModEffects.TRUE_DMG_DOT.get() ||
            effect == com.taobitk.originstats.effect.ModEffects.STEAL_DOT.get()) {
            
            LivingEntity victim = event.getEntity();
            ServerPlayer caster = com.taobitk.originstats.effect.ModEffects.getCasterPlayer(victim);
            if (caster != null && isFriendly(caster, victim)) {
                event.setResult(net.minecraftforge.eventbus.api.Event.Result.DENY);
            }
        }
    }
}
