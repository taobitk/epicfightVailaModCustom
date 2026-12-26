package com.taobitk.bosscompass;

import com.taobitk.bosscompass.client.BossAtlasScreen;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * Reusable endgame item crafted from Warden Heart + Dragon Egg + Nether Star.
 * Opens the Boss Atlas GUI to locate any Epic or Legendary boss structure.
 */
public class BossAtlasItem extends Item {

    public BossAtlasItem() {
        super(new Properties().stacksTo(1).rarity(Rarity.EPIC).fireResistant());
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            openClientScreen();
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @OnlyIn(Dist.CLIENT)
    private static void openClientScreen() {
        Minecraft.getInstance().setScreen(new BossAtlasScreen());
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.literal("Chuột phải để mở bản đồ định vị toàn bộ Boss.").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("✓ Boss Sử Thi (10) • Boss Huyền Thoại (9)").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal("✓ Dùng vĩnh viễn — không tiêu hao.").withStyle(ChatFormatting.GREEN));
    }
}
