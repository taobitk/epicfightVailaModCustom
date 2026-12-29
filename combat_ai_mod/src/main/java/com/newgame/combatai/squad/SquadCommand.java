package com.newgame.combatai.squad;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.newgame.combatai.roster.OriginClassHelper;
import com.newgame.combatai.roster.SoldierRecord;
import com.newgame.combatai.roster.SquadConfigLoader;
import com.newgame.combatai.roster.SquadRosterManager;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Simple in-game command to summon an owned Squad Companion NPC.
 * Usage:
 *   /squad summon          (auto-picks Bodyguard [slot 0] if none nearby, else Flanker [slot 1])
 *   /squad summon hove     (Bodyguard, slot 0)
 *   /squad summon danhbien (Flanker, slot 1)
 */
public class SquadCommand {
    private static final String EASY_NPC_ID = "easy_npc:epic_fight_humanoid_raw";

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(
                Commands.literal("squad")
                        .executes(SquadCommand::openGuiForSender)
                        .then(Commands.literal("gui").executes(SquadCommand::openGuiForSender))
                        .then(Commands.literal("reload")
                                .requires(src -> src.hasPermission(2))
                                .executes(ctx -> {
                                    SquadConfigLoader.loadAll();
                                    ctx.getSource().sendSuccess(() -> Component.literal("§a[Squad] Đã tải lại config JSON!"), false);
                                    return 1;
                                }))
                        .then(Commands.literal("resetcd")
                                .requires(src -> src.hasPermission(2))
                                .executes(SquadCommand::resetCdForSender))
                        .then(Commands.literal("testswap")
                                .requires(src -> src.hasPermission(2))
                                .then(Commands.literal("on").executes(ctx -> setTestSwap(ctx, true)))
                                .then(Commands.literal("off").executes(ctx -> setTestSwap(ctx, false))))
                        .then(Commands.literal("summon")
                                .executes(ctx -> summonForSender(ctx, -1))
                                .then(Commands.literal("hove").executes(ctx -> summonForSender(ctx, 0)))
                                .then(Commands.literal("danhbien").executes(ctx -> summonForSender(ctx, 1)))
                        )
        );
    }

    private static int openGuiForSender(CommandContext<CommandSourceStack> ctx) {
        try {
            ServerPlayer player = ctx.getSource().getPlayerOrException();
            SquadNetwork.sendOpenSnapshot(player);
            return 1;
        } catch (Exception e) {
            ctx.getSource().sendFailure(Component.literal("§cChỉ người chơi trong game mới mở được GUI."));
            return 0;
        }
    }

    private static int setTestSwap(CommandContext<CommandSourceStack> ctx, boolean enabled) {
        try {
            ServerPlayer player = ctx.getSource().getPlayerOrException();
            if (enabled) {
                player.addTag(OriginClassHelper.TAG_TEST_SWAP);
                ctx.getSource().sendSuccess(() -> Component.literal("§a[Squad] Đã BẬT nút đổi hệ ẩn (01 ⇄ 02 ⇄ 03) trong GUI!"), false);
            } else {
                player.removeTag(OriginClassHelper.TAG_TEST_SWAP);
                ctx.getSource().sendSuccess(() -> Component.literal("§e[Squad] Đã TẮT nút đổi hệ ẩn (khóa theo class Origin)."), false);
            }
            return 1;
        } catch (Exception e) {
            ctx.getSource().sendFailure(Component.literal("§cChỉ người chơi trong game mới dùng được lệnh này!"));
            return 0;
        }
    }

    private static int resetCdForSender(CommandContext<CommandSourceStack> ctx) {
        try {
            ServerPlayer player = ctx.getSource().getPlayerOrException();
            int cleared = SquadRosterManager.resetAllReviveCooldowns(player);
            if (cleared > 0) {
                ctx.getSource().sendSuccess(() -> Component.literal("§a[Squad] Đã huỷ cooldown hồi sinh cho " + cleared + " lính!"), false);
            } else {
                ctx.getSource().sendSuccess(() -> Component.literal("§e[Squad] Không có lính nào đang chờ hồi sinh."), false);
            }
            return cleared;
        } catch (Exception e) {
            ctx.getSource().sendFailure(Component.literal("§cChỉ người chơi trong game mới dùng được lệnh này!"));
            return 0;
        }
    }

    private static int summonForSender(CommandContext<CommandSourceStack> ctx, int forcedSlot) {
        CommandSourceStack src = ctx.getSource();
        ServerPlayer player;
        try {
            player = src.getPlayerOrException();
        } catch (Exception e) {
            src.sendFailure(Component.literal("§cChỉ người chơi trong game mới dùng được lệnh này!"));
            return 0;
        }

        SoldierRecord.SoldierRole role = (forcedSlot == 1)
                ? SoldierRecord.SoldierRole.FRONTLINE : SoldierRecord.SoldierRole.BODYGUARD;
        String msg = SquadRosterManager.recruit(player, "", role);
        src.sendSuccess(() -> Component.literal(msg), false);
        return msg.startsWith("§a") ? 1 : 0;
    }

    /**
     * Disables Easy NPC default invulnerability & enables monster/faction combat without a hard compile dep.
     */
    private static void configureEasyNpcCombatViaReflection(Mob npc) {
        try {
            Method getEA = npc.getClass().getMethod("getEntityAttributes");
            Object ea = getEA.invoke(npc);
            if (ea == null) return;
            Method getCA = ea.getClass().getMethod("getCombatAttributes");
            Object ca = getCA.invoke(ea);
            if (ca == null) return;

            ca = ca.getClass().getMethod("withIsInvulnerable", boolean.class).invoke(ca, false);
            ca = ca.getClass().getMethod("withIsAttackableByMonsters", boolean.class).invoke(ca, true);
            ca = ca.getClass().getMethod("withIsAttackableByFactions", boolean.class).invoke(ca, true);
            ca = ca.getClass().getMethod("withIsAttackableByPlayers", boolean.class).invoke(ca, false);

            for (Method m : ea.getClass().getMethods()) {
                if (m.getName().equals("setCombatAttributes") && m.getParameterCount() == 1) {
                    m.invoke(ea, ca);
                    break;
                }
            }
            for (Method m : npc.getClass().getMethods()) {
                if (m.getName().equals("setEntityAttributes") && m.getParameterCount() == 1) {
                    m.invoke(npc, ea);
                    break;
                }
            }
        } catch (Throwable ignored) {
            // Safe fallback if Easy NPC internals change in a future update
        }
    }
}
