package com.newgame.combatai.roster;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Right-click item to recruit 1 new soldier into the player's Squad Roster.
 * Does NOT consume the item if the player is already at their max soldier cap.
 */
public class RecruitTokenItem extends Item {
    public RecruitTokenItem(Properties props) {
        super(props);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            return InteractionResultHolder.success(stack);
        }
        if (!(player instanceof ServerPlayer sp)) {
            return InteractionResultHolder.pass(stack);
        }

        String msg = SquadRosterManager.recruit(sp, "", SoldierRecord.SoldierRole.BODYGUARD);
        boolean ok = msg.startsWith("§a");
        sp.displayClientMessage(Component.literal(msg), true);

        if (ok) {
            if (!sp.getAbilities().instabuild) {
                stack.shrink(1);
            }
            level.playSound(null, sp.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.7f, 1.4f);
            return InteractionResultHolder.consume(stack);
        } else {
            level.playSound(null, sp.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.8f, 1.0f);
            return InteractionResultHolder.fail(stack);
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.literal("§7Chuột phải để chiêu mộ §e1 lính mới§7."));
        tooltip.add(Component.literal("§7Không tiêu hao nếu đội đã đầy."));
        tooltip.add(Component.literal("§bQuản lý bằng §f/squad §bhoặc phím tắt."));
    }
}
