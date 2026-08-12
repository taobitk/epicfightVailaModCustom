package com.taobitk.originstats.handler;

import com.taobitk.originstats.OriginStatsMod;
import com.taobitk.originstats.capability.PlayerStatsCapability;
import com.taobitk.originstats.capability.PlayerStatsProvider;
import com.taobitk.originstats.enchantment.ModEnchantments;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEquipmentChangeEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;

@Mod.EventBusSubscriber(modid = OriginStatsMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class EnchantmentRestrictionHandler {

    private static final UUID HEALBOOST_MODIFIER_UUID = UUID.fromString("c8378901-b753-4889-a54b-d784ef3381a1");
    private static final UUID MAXARMOR_MODIFIER_UUID  = UUID.fromString("d9489012-c864-5990-b65c-e895fa4492b2");

    @SubscribeEvent
    public static void onEquipmentChange(LivingEquipmentChangeEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            updateEnchantmentAttributes(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.player instanceof ServerPlayer serverPlayer) {
            // Tick kiểm tra định kỳ mỗi 20 ticks (1 giây)
            if (serverPlayer.tickCount % 20 == 0) {
                updateEnchantmentAttributes(serverPlayer);
            }
        }
    }

    public static void updateEnchantmentAttributes(ServerPlayer player) {
        if (player == null || !player.isAlive()) return;

        // Đếm tổng level healboost và max_armor trên 4 món giáp
        int rawHealBoost = 0;
        int rawMaxArmor = 0;

        EquipmentSlot[] armorSlots = new EquipmentSlot[]{
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
        };

        for (EquipmentSlot slot : armorSlots) {
            ItemStack stack = player.getItemBySlot(slot);
            if (!stack.isEmpty()) {
                if (ModEnchantments.HEAL_BOOST.isPresent()) {
                    rawHealBoost += stack.getEnchantmentLevel(ModEnchantments.HEAL_BOOST.get());
                }
                if (ModEnchantments.MAX_ARMOR.isPresent()) {
                    rawMaxArmor += stack.getEnchantmentLevel(ModEnchantments.MAX_ARMOR.get());
                }
            }
        }

        // Lấy Class của người chơi
        String currentClass = "";
        PlayerStatsCapability cap = player.getCapability(PlayerStatsProvider.PLAYER_STATS).orElse(null);
        if (cap != null) {
            currentClass = cap.getEvolvedClass();
        }
        if (currentClass == null || currentClass.isEmpty()) {
            currentClass = OriginStatsMod.getPlayerOriginClass(player);
        }

        int effectiveHealBoost = rawHealBoost;
        int effectiveMaxArmor = rawMaxArmor;

        // CHỈ RÀNG BUỘC KHỐNG CHẾ TỔNG CAP <= 4 DÀNH RIÊNG CHO LÃNH CHÚA VÀ VỆ BINH BẤT HOẠI
        boolean isRestrictedClass = "tier2_high_lord".equalsIgnoreCase(currentClass) || 
                                    "tier2_indestructible".equalsIgnoreCase(currentClass) ||
                                    "lord".equalsIgnoreCase(currentClass);

        if (isRestrictedClass) {
            int totalSum = rawHealBoost + rawMaxArmor;
            if (totalSum > 4) {
                // Tỉ lệ thu nhỏ tương ứng để tổng không vượt quá 4
                double ratio = 4.0 / totalSum;
                effectiveHealBoost = (int) Math.floor(rawHealBoost * ratio);
                effectiveMaxArmor = (int) Math.floor(rawMaxArmor * ratio);
                
                // Đảm bảo tổng tối đa là 4
                if (effectiveHealBoost + effectiveMaxArmor > 4) {
                    effectiveMaxArmor = 4 - effectiveHealBoost;
                }
            }
        }

        // Cập nhật Attribute Health (+1 HP mỗi cấp)
        AttributeInstance healthAttr = player.getAttribute(Attributes.MAX_HEALTH);
        if (healthAttr != null) {
            healthAttr.removeModifier(HEALBOOST_MODIFIER_UUID);
            if (effectiveHealBoost > 0) {
                healthAttr.addTransientModifier(new AttributeModifier(
                    HEALBOOST_MODIFIER_UUID, "HealBoost Enchant Bonus", effectiveHealBoost, AttributeModifier.Operation.ADDITION
                ));
            }
        }

        // Cập nhật Attribute Armor (+1 Giáp mỗi cấp)
        AttributeInstance armorAttr = player.getAttribute(Attributes.ARMOR);
        if (armorAttr != null) {
            armorAttr.removeModifier(MAXARMOR_MODIFIER_UUID);
            if (effectiveMaxArmor > 0) {
                armorAttr.addTransientModifier(new AttributeModifier(
                    MAXARMOR_MODIFIER_UUID, "MaxArmor Enchant Bonus", effectiveMaxArmor, AttributeModifier.Operation.ADDITION
                ));
            }
        }
    }
}
