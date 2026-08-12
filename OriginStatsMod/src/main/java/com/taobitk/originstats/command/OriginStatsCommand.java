package com.taobitk.originstats.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.taobitk.originstats.OriginStatsMod;
import com.taobitk.originstats.capability.PlayerStatsProvider;
import com.taobitk.originstats.stats.StatConfigLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.Collection;

public class OriginStatsCommand {

    private static LiteralArgumentBuilder<CommandSourceStack> literal(String name) {
        return LiteralArgumentBuilder.literal(name);
    }

    private static <T> RequiredArgumentBuilder<CommandSourceStack, T> argument(String name, ArgumentType<T> type) {
        return RequiredArgumentBuilder.argument(name, type);
    }

    private static EntityArgument playersArgument() {
        try {
            java.lang.reflect.Constructor<EntityArgument> ctor = EntityArgument.class.getDeclaredConstructor(boolean.class, boolean.class);
            ctor.setAccessible(true);
            return ctor.newInstance(false, true);
        } catch (Exception e) {
            throw new RuntimeException("Failed to instantiate EntityArgument(false, true)", e);
        }
    }

    private static Collection<ServerPlayer> getPlayers(CommandContext<CommandSourceStack> ctx, String name) throws CommandSyntaxException {
        try {
            net.minecraft.commands.arguments.selector.EntitySelector selector = ctx.getArgument(name, net.minecraft.commands.arguments.selector.EntitySelector.class);
            return selector.findPlayers(ctx.getSource());
        } catch (Exception e) {
            if (e instanceof CommandSyntaxException cse) throw cse;
            throw new RuntimeException("Failed to resolve players argument: " + name, e);
        }
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(literal("originstats")
                .requires(source -> source.hasPermission(2))
                .then(literal("addpoints")
                        .then(argument("targets", playersArgument())
                                .then(argument("amount", IntegerArgumentType.integer(1))
                                        .executes(ctx -> addPoints(
                                                ctx.getSource(),
                                                getPlayers(ctx, "targets"),
                                                IntegerArgumentType.getInteger(ctx, "amount")
                                        ))
                                )
                        )
                )
                .then(literal("setpoints")
                        .then(argument("targets", playersArgument())
                                .then(argument("amount", IntegerArgumentType.integer(0))
                                        .executes(ctx -> setPoints(
                                                ctx.getSource(),
                                                getPlayers(ctx, "targets"),
                                                IntegerArgumentType.getInteger(ctx, "amount")
                                        ))
                                )
                        )
                )
                .then(literal("reset")
                        .then(argument("targets", playersArgument())
                                .executes(ctx -> resetStats(
                                        ctx.getSource(),
                                        getPlayers(ctx, "targets")
                                ))
                        )
                )
                .then(literal("reload")
                        .executes(ctx -> reloadConfig(ctx.getSource()))
                )
        );
    }

    private static int addPoints(CommandSourceStack source, Collection<ServerPlayer> targets, int amount) {
        for (ServerPlayer player : targets) {
            player.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(cap -> {
                cap.addStatPoints(amount);
                OriginStatsMod.syncPlayerStats(player);
            });
        }
        source.sendSuccess(() -> Component.literal("§aĐã cộng " + amount + " Điểm Stat cho " + targets.size() + " người chơi!"), true);
        return targets.size();
    }

    private static int setPoints(CommandSourceStack source, Collection<ServerPlayer> targets, int amount) {
        for (ServerPlayer player : targets) {
            player.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(cap -> {
                cap.setStatPoints(amount);
                OriginStatsMod.syncPlayerStats(player);
            });
        }
        source.sendSuccess(() -> Component.literal("§aĐã đặt Điểm Stat = " + amount + " cho " + targets.size() + " người chơi!"), true);
        return targets.size();
    }

    private static int resetStats(CommandSourceStack source, Collection<ServerPlayer> targets) {
        for (ServerPlayer player : targets) {
            player.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(cap -> {
                cap.resetAllStats(player);
                OriginStatsMod.syncPlayerStats(player);
            });
        }
        source.sendSuccess(() -> Component.literal("§aĐã reset chỉ số và hoàn lại điểm cho " + targets.size() + " người chơi!"), true);
        return targets.size();
    }

    private static int reloadConfig(CommandSourceStack source) {
        StatConfigLoader.loadConfig();
        source.sendSuccess(() -> Component.literal("§a[OriginStats] Đã tải lại thành công file stats.json!"), true);
        return 1;
    }
}
