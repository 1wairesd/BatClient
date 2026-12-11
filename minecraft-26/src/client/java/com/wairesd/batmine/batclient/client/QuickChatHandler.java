package com.wairesd.batmine.batclient.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.wairesd.batmine.batclient.core.quickchat.QuickChatBinds;
import com.wairesd.batmine.batclient.core.quickchat.QuickChatRepeats;
import com.wairesd.batmine.batclient.core.quickchat.QuickChatSender;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/**
 * Версионный адаптер QuickChat: чем опрашивать ввод и как отправить текст.
 *
 * <p>Диапазоны кодов, фронт нажатия, интервал повтора, выбор слота по колесу и
 * решение «команда или сообщение» — в {@code core/quickchat}.</p>
 */
public final class QuickChatHandler {

    /** Состояние повторов (было двумя static-массивами на каждое дерево) владеет ядро. */
    private static final QuickChatRepeats REPEATS = new QuickChatRepeats();

    /** 26.x: GLFW снят с classpath — клавиши через InputConstants, кнопки мыши копит трекер. */
    private static final QuickChatRepeats.InputProbe PROBE = new QuickChatRepeats.InputProbe() {
        @Override public boolean keyDown(int keyCode)  { return InputConstants.isKeyDown(keyCode); }
        @Override public boolean mouseDown(int button) { return MouseButtonTracker.isPressed(button); }
    };

    private QuickChatHandler() {}

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null || client.gui.screen() != null) return;
            BatClientConfig cfg = BatClientConfig.get();
            REPEATS.tick(cfg, PROBE, slot -> fire(client, cfg, slot));
        });
    }

    /**
     * Вызывается из миксина колеса мыши (MouseHandler.onScroll).
     * vertical > 0 — вверх, < 0 — вниз.
     */
    public static void onScroll(double vertical) {
        Minecraft client = Minecraft.getInstance();
        // Работает только в игре, не в меню/чате.
        if (client.player == null || client.gui.screen() != null) return;
        BatClientConfig cfg = BatClientConfig.get();
        REPEATS.fireScroll(cfg, vertical, slot -> fire(client, cfg, slot));
    }

    private static void fire(Minecraft client, BatClientConfig cfg, int slot) {
        LocalPlayer player = client.player;
        if (player == null) return;
        QuickChatSender.send(QuickChatBinds.commandAt(cfg, slot), new QuickChatSender.Sink() {
            @Override public void sendCommand(String commandWithoutSlash) {
                player.connection.sendCommand(commandWithoutSlash);
            }
            @Override public void sendChat(String message) {
                player.connection.sendChat(message);
            }
        });
    }
}
