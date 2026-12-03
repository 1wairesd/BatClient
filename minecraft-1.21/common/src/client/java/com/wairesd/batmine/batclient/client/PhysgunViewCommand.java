package com.wairesd.batmine.batclient.client;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.wairesd.batmine.batclient.client.PhysgunViewModel.Profile;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.text.Text;

import java.util.Locale;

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
 */
public final class PhysgunViewCommand {
    private static final double LIMIT = 1.0;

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
                        for (Profile p : Profile.values()) {
                            p.reset();
                        }
                        BatClientConfig.get().save();
                        return showAll(ctx.getSource());
                    }));
            for (Profile p : Profile.values()) {
                root.then(profile(p));
            }
            dispatcher.register(root);
        });
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> profile(Profile p) {
        return ClientCommandManager.literal(p.key)
                .executes(ctx -> show(ctx.getSource(), p))
                .then(ClientCommandManager.literal("reset").executes(ctx -> {
                    p.reset();
                    BatClientConfig.get().save();
                    return show(ctx.getSource(), p);
                }))
                .then(ClientCommandManager.literal("fov")
                        .then(ClientCommandManager.argument("value", DoubleArgumentType.doubleArg(0, 120))
                                .executes(ctx -> {
                                    double v = DoubleArgumentType.getDouble(ctx, "value");
                                    p.set('f', v < 30 ? 0 : v);
                                    BatClientConfig.get().save();
                                    return show(ctx.getSource(), p);
                                })))
                .then(axis(p, 'x'))
                .then(axis(p, 'y'))
                .then(axis(p, 'z'))
                .then(ClientCommandManager.argument("right", DoubleArgumentType.doubleArg(-LIMIT, LIMIT))
                        .then(ClientCommandManager.argument("forward", DoubleArgumentType.doubleArg(-LIMIT, LIMIT))
                                .then(ClientCommandManager.argument("up", DoubleArgumentType.doubleArg(-LIMIT, LIMIT))
                                        .executes(ctx -> {
                                            p.set('x', DoubleArgumentType.getDouble(ctx, "right"));
                                            p.set('y', DoubleArgumentType.getDouble(ctx, "forward"));
                                            p.set('z', DoubleArgumentType.getDouble(ctx, "up"));
                                            BatClientConfig.get().save();
                                            return show(ctx.getSource(), p);
                                        }))));
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> axis(Profile p, char axis) {
        return ClientCommandManager.literal(String.valueOf(axis))
                .then(ClientCommandManager.argument("value", DoubleArgumentType.doubleArg(-LIMIT, LIMIT))
                        .executes(ctx -> {
                            p.set(axis, DoubleArgumentType.getDouble(ctx, "value"));
                            BatClientConfig.get().save();
                            return show(ctx.getSource(), p);
                        }));
    }

    private static int showAll(FabricClientCommandSource src) {
        for (Profile p : Profile.values()) {
            line(src, p);
        }
        src.sendFeedback(Text.literal("/batview edit — редактор. /batview physgun|hand <вправо> <вперёд> <вверх>, "
                + "x|y|z <число>, fov <30..120 | 0>, reset"));
        return 1;
    }

    private static int show(FabricClientCommandSource src, Profile p) {
        line(src, p);
        return 1;
    }

    private static void line(FabricClientCommandSource src, Profile p) {
        src.sendFeedback(Text.literal(String.format(Locale.ROOT,
                "%s (%s): x (вправо) %.2f, y (вперёд) %.2f, z (вверх) %.2f, fov %s",
                p.title, p.key, p.x(), p.y(), p.z(),
                p.fov() >= 30 ? String.format(Locale.ROOT, "%.0f", p.fov()) : "как в игре")));
    }
}