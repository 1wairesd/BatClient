package com.wairesd.batmine.batclient.client;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.wairesd.batmine.batclient.core.config.ClientSettings;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.minecraft.text.Text;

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
                ClientCommandManager.literal("batmuzzle")
                        .executes(ctx -> {
                            show(ctx.getSource());
                            return 1;
                        })
                        .then(ClientCommandManager.literal("reset").executes(ctx -> {
                            // значения «из коробки» объявлены один раз в ClientSettings — иначе сброс
                            // тихо разойдётся с дефолтом нового batclient.json
                            BatClientConfig.get().update(ClientSettings::resetMuzzle);
                            show(ctx.getSource());
                            return 1;
                        }))
                        .then(ClientCommandManager.literal("fp")
                                .then(ClientCommandManager.argument("right", DoubleArgumentType.doubleArg(-2, 2))
                                        .then(ClientCommandManager.argument("down", DoubleArgumentType.doubleArg(-2, 2))
                                                .then(ClientCommandManager.argument("forward", DoubleArgumentType.doubleArg(0, 3))
                                                        .executes(ctx -> {
                                                            double right = DoubleArgumentType.getDouble(ctx, "right");
                                                            double down = DoubleArgumentType.getDouble(ctx, "down");
                                                            double forward = DoubleArgumentType.getDouble(ctx, "forward");
                                                            BatClientConfig.get().update(cfg -> {
                                                                cfg.physgunFpRight = right;
                                                                cfg.physgunFpDown = down;
                                                                cfg.physgunFpForward = forward;
                                                            });
                                                            show(ctx.getSource());
                                                            return 1;
                                                        })))))
                        .then(ClientCommandManager.argument("x", DoubleArgumentType.doubleArg(-64, 64))
                                .then(ClientCommandManager.argument("y", DoubleArgumentType.doubleArg(-64, 64))
                                        .then(ClientCommandManager.argument("z", DoubleArgumentType.doubleArg(-64, 64))
                                                .executes(ctx -> {
                                                    double x = DoubleArgumentType.getDouble(ctx, "x");
                                                    double y = DoubleArgumentType.getDouble(ctx, "y");
                                                    double z = DoubleArgumentType.getDouble(ctx, "z");
                                                    BatClientConfig.get().update(cfg -> {
                                                        cfg.physgunHandX = x;
                                                        cfg.physgunHandY = y;
                                                        cfg.physgunHandZ = z;
                                                    });
                                                    show(ctx.getSource());
                                                    return 1;
                                                }))))));
    }

    private static void show(net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource src) {
        BatClientConfig cfg = BatClientConfig.get();
        src.sendFeedback(Text.literal(String.format(java.util.Locale.ROOT,
                "Первое лицо (/batmuzzle fp <вправо> <вниз> <вперёд>, блоки): %.2f, %.2f, %.2f",
                cfg.physgunFpRight, cfg.physgunFpDown, cfg.physgunFpForward)));
        src.sendFeedback(Text.literal(String.format(java.util.Locale.ROOT,
                "Ствол физгана относительно руки (px): x %.1f, y %.1f (вдоль руки вниз), z %.1f (вперёд). Изменить: /batmuzzle <x> <y> <z>, сброс: /batmuzzle reset",
                cfg.physgunHandX, cfg.physgunHandY, cfg.physgunHandZ)));
    }
}