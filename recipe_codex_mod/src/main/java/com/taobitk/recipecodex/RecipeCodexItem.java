package com.taobitk.recipecodex;

import com.taobitk.recipecodex.client.RecipeCodexScreen;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import javax.annotation.Nullable;
import java.util.List;

public class RecipeCodexItem extends Item {
    public RecipeCodexItem() {
        super(new Properties().stacksTo(1).rarity(Rarity.RARE));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && player instanceof ServerPlayer sp) {
            RecipeCodexMod.syncPlayerStages(sp);
        } else if (level.isClientSide) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> RecipeCodexScreen::open);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.literal("Mở Sổ Công Thức theo bậc T2 → Siêu Đỉnh & Giáp").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("Tự động đồng bộ GameStages & ẩn đồ khoá trên JEI").withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.literal("Chuột phải để mở sổ").withStyle(ChatFormatting.GOLD));
    }
}
