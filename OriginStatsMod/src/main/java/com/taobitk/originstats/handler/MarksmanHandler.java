package com.taobitk.originstats.handler;

import com.taobitk.originstats.OriginStatsMod;
import com.taobitk.originstats.capability.PlayerStatsProvider;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "originstats", bus = Mod.EventBusSubscriber.Bus.FORGE)
public class MarksmanHandler {

    /**
     * Tự động kích hoạt Vô Hạn Tiễn (Infinity) khi Xạ Thủ cầm Cung (Vanilla & Epic Fight p1nero_bow)
     */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.player instanceof ServerPlayer player) {
            if (player.tickCount % 10 == 0) {
                player.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(cap -> {
                    String origin = OriginStatsMod.getPlayerOriginClass(player);
                    String evolved = cap.getEvolvedClass();

                    boolean isArcherClass = "archer".equalsIgnoreCase(origin) ||
                            "tier2_marksman".equalsIgnoreCase(evolved) ||
                            "tier2_elemental_archer".equalsIgnoreCase(evolved);

                    if (isArcherClass) {
                        ItemStack main = player.getMainHandItem();
                        ItemStack off = player.getOffhandItem();

                        ensureInfinityEnchantment(main);
                        ensureInfinityEnchantment(off);
                    }
                });
            }
        }
    }

    private static void ensureInfinityEnchantment(ItemStack stack) {
        if (stack.isEmpty()) return;
        if (stack.getItem() instanceof BowItem || stack.getItem() instanceof CrossbowItem || stack.getItem().toString().toLowerCase().contains("bow")) {
            if (stack.getEnchantmentLevel(Enchantments.INFINITY_ARROWS) < 1) {
                stack.enchant(Enchantments.INFINITY_ARROWS, 1);
            }
        }
    }

    /**
     * Khóa không cho nhặt lại tên để tránh người chơi duplicate tên khi bắn vô hạn
     */
    @SubscribeEvent
    public static void onArrowSpawn(EntityJoinLevelEvent event) {
        if (event.getLevel() == null || event.getLevel().isClientSide()) return;
        if (event.getEntity() instanceof AbstractArrow arrow) {
            if (arrow.getOwner() instanceof ServerPlayer player) {
                player.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(cap -> {
                    String origin = OriginStatsMod.getPlayerOriginClass(player);
                    String evolved = cap.getEvolvedClass();
                    boolean isArcherClass = "archer".equalsIgnoreCase(origin) ||
                            "tier2_marksman".equalsIgnoreCase(evolved) ||
                            "tier2_elemental_archer".equalsIgnoreCase(evolved);

                    if (isArcherClass) {
                        arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
                    }
                });
            }
        }
    }
}
