package com.wairesd.batmine.batclient.client;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.minecraft.network.chat.Component;

/**
 * /batmuzzle: подбор точки выхода луча физгана в 3-м лице прямо в игре (без пересборки).
 * Без аргументов показывает текущие значения, "reset" возвращает стандартные.
 * Значения: положение ствола в системе координат руки модели, в пикселях (x вбок, y вдоль руки вниз, z вперёд).
 */
public final class PhysgunMuzzleCommand {
    private PhysgunMuzzleCommand() {
    }

    public static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> dispatcher.register(
                ClientCommands.literal("batmuzzle")
                        .executes(ctx -> {
                            show(ctx.getSource());
                            return 1;
                        })
                        .then(ClientCommands.literal("reset").executes(ctx -> {
                            BatClientConfig cfg = BatClientConfig.get();
                            cfg.physgunHandX = -1.5;
                            cfg.physgunFpRight = 0.30;
                            cfg.physgunFpDown = 0.25;
                            cfg.physgunFpForward = 0.60;
                            cfg.physgunHandY = 24.0;
                            cfg.physgunHandZ = -3.0;
                            cfg.save();
                            show(ctx.getSource());
                            return 1;
                        }))
                        .then(ClientCommands.literal("fp")
                                .then(ClientCommands.argument("right", DoubleArgumentType.doubleArg(-2, 2))
                                        .then(ClientCommands.argument("down", DoubleArgumentType.doubleArg(-2, 2))
                                                .then(ClientCommands.argument("forward", DoubleArgumentType.doubleArg(0, 3))
                                                        .executes(ctx -> {
                                                            BatClientConfig cfg = BatClientConfig.get();
                                                            cfg.physgunFpRight = DoubleArgumentType.getDouble(ctx, "right");
                                                            cfg.physgunFpDown = DoubleArgumentType.getDouble(ctx, "down");
                                                            cfg.physgunFpForward = DoubleArgumentType.getDouble(ctx, "forward");
                                                            cfg.save();
                                                            show(ctx.getSource());
                                                            return 1;
                                                        })))))
                        .then(ClientCommands.argument("x", DoubleArgumentType.doubleArg(-64, 64))
                                .then(ClientCommands.argument("y", DoubleArgumentType.doubleArg(-64, 64))
                                        .then(ClientCommands.argument("z", DoubleArgumentType.doubleArg(-64, 64))
                                                .executes(ctx -> {
                                                    BatClientConfig cfg = BatClientConfig.get();
                                                    cfg.physgunHandX = DoubleArgumentType.getDouble(ctx, "x");
                                                    cfg.physgunHandY = DoubleArgumentType.getDouble(ctx, "y");
                                                    cfg.physgunHandZ = DoubleArgumentType.getDouble(ctx, "z");
                                                    cfg.save();
                                                    show(ctx.getSource());
                                                    return 1;
                                                }))))));
    }

    private static void show(net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource src) {
        BatClientConfig cfg = BatClientConfig.get();
        src.sendFeedback(Component.literal(String.format(java.util.Locale.ROOT,
                "Первое лицо (/batmuzzle fp <вправо> <вниз> <вперёд>, блоки): %.2f, %.2f, %.2f",
                cfg.physgunFpRight, cfg.physgunFpDown, cfg.physgunFpForward)));
        src.sendFeedback(Component.literal(String.format(java.util.Locale.ROOT,
                "Ствол физгана относительно руки (px): x %.1f, y %.1f (вдоль руки вниз), z %.1f (вперёд). Изменить: /batmuzzle <x> <y> <z>, сброс: /batmuzzle reset",
                cfg.physgunHandX, cfg.physgunHandY, cfg.physgunHandZ)));
    }
}