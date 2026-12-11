package com.wairesd.batmine.batclient.client;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.wairesd.batmine.batclient.core.config.ClientSettings;
import com.wairesd.batmine.batclient.core.physgun.ViewModelProfile;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.text.Text;

/**
 * /batview: положение рук от первого лица, как viewmodel в CS. Только на клиенте, хранится локально.
 * <ul>
 *   <li>/batview — текущие значения</li>
 *   <li>/batview edit — редактор со слайдерами (руку видно сразу)</li>
 *   <li>/batview physgun|hand — значения одного набора</li>
 *   <li>/batview physgun|hand &lt;вправо&gt; &lt;вперёд&gt; &lt;вверх&gt; — сдвиг в блоках (-1..1)</li>
 *   <li>/batview physgun|hand x|y|z &lt;число&gt; — одна ось</li>
 *   <li>/batview physgun|hand fov &lt;30..120 | 0&gt; — поле зрения руки, 0 = как в игре</li>
 *   <li>/batview physgun|hand reset, /batview reset — по умолчанию</li>
 * </ul>
 * "physgun" — физган (луч сдвигается вместе с пушкой), "hand" — любой другой предмет и пустая рука.
 *
 * <p>Каждая правка идёт через {@code cfg.update(...)} — один вызов на запись, валидацию и сохранение;
 * текст строки состояния отдаёт {@link ViewModelProfile#describe}, чтобы в обеих версиях он не разъезжался.</p>
 */
public final class PhysgunViewCommand {
    private static boolean openEditor;

    private PhysgunViewCommand() {
    }

    public static void register() {
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (openEditor) {
                openEditor = false;
                client.setScreen(new com.wairesd.batmine.batclient.client.gui.PhysgunViewScreen(client.currentScreen));
            }
        });
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> {
            LiteralArgumentBuilder<FabricClientCommandSource> root = ClientCommandManager.literal("batview")
                    .executes(ctx -> showAll(ctx.getSource()))
                    .then(ClientCommandManager.literal("edit").executes(ctx -> {
                        // opened on the next tick: the chat screen closes itself right after the command
                        openEditor = true;
                        return 1;
                    }))
                    .then(ClientCommandManager.literal("reset").executes(ctx -> {
                        BatClientConfig.get().update(cfg -> {
                            for (ViewModelProfile p : ViewModelProfile.values()) {
                                p.reset(cfg);
                            }
                        });
                        return showAll(ctx.getSource());
                    }));
            for (ViewModelProfile p : ViewModelProfile.values()) {
                root.then(profile(p));
            }
            dispatcher.register(root);
        });
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> profile(ViewModelProfile p) {
        return ClientCommandManager.literal(p.key)
                .executes(ctx -> show(ctx.getSource(), p))
                .then(ClientCommandManager.literal("reset").executes(ctx -> {
                    BatClientConfig.get().update(p::reset);
                    return show(ctx.getSource(), p);
                }))
                .then(ClientCommandManager.literal("fov")
                        .then(ClientCommandManager.argument("value", DoubleArgumentType.doubleArg(0, ViewModelProfile.FOV_MAX))
                                .executes(ctx -> {
                                    double fov = ViewModelProfile.normalizeFov(DoubleArgumentType.getDouble(ctx, "value"));
                                    BatClientConfig.get().update(cfg -> p.write(cfg, 'f', fov));
                                    return show(ctx.getSource(), p);
                                })))
                .then(axis(p, 'x'))
                .then(axis(p, 'y'))
                .then(axis(p, 'z'))
                .then(ClientCommandManager.argument("right",
                        DoubleArgumentType.doubleArg(-ViewModelProfile.OFFSET_LIMIT, ViewModelProfile.OFFSET_LIMIT))
                        .then(ClientCommandManager.argument("forward",
                                DoubleArgumentType.doubleArg(-ViewModelProfile.OFFSET_LIMIT, ViewModelProfile.OFFSET_LIMIT))
                                .then(ClientCommandManager.argument("up",
                                        DoubleArgumentType.doubleArg(-ViewModelProfile.OFFSET_LIMIT, ViewModelProfile.OFFSET_LIMIT))
                                        .executes(ctx -> {
                                            double right = DoubleArgumentType.getDouble(ctx, "right");
                                            double forward = DoubleArgumentType.getDouble(ctx, "forward");
                                            double up = DoubleArgumentType.getDouble(ctx, "up");
                                            // одна запись файла на три оси — как и раньше
                                            BatClientConfig.get().update(cfg -> {
                                                p.write(cfg, 'x', right);
                                                p.write(cfg, 'y', forward);
                                                p.write(cfg, 'z', up);
                                            });
                                            return show(ctx.getSource(), p);
                                        }))));
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> axis(ViewModelProfile p, char axis) {
        return ClientCommandManager.literal(String.valueOf(axis))
                .then(ClientCommandManager.argument("value",
                        DoubleArgumentType.doubleArg(-ViewModelProfile.OFFSET_LIMIT, ViewModelProfile.OFFSET_LIMIT))
                        .executes(ctx -> {
                            double v = DoubleArgumentType.getDouble(ctx, "value");
                            BatClientConfig.get().update(cfg -> p.write(cfg, axis, v));
                            return show(ctx.getSource(), p);
                        }));
    }

    private static int showAll(FabricClientCommandSource src) {
        for (ViewModelProfile p : ViewModelProfile.values()) {
            line(src, p);
        }
        src.sendFeedback(Text.literal("/batview edit — редактор. /batview physgun|hand <вправо> <вперёд> <вверх>, "
                + "x|y|z <число>, fov <30..120 | 0>, reset"));
        return 1;
    }

    private static int show(FabricClientCommandSource src, ViewModelProfile p) {
        line(src, p);
        return 1;
    }

    private static void line(FabricClientCommandSource src, ViewModelProfile p) {
        ClientSettings cfg = BatClientConfig.get();
        src.sendFeedback(Text.literal(p.describe(cfg)));
    }
}
