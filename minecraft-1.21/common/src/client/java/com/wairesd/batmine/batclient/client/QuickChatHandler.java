package com.wairesd.batmine.batclient.client;

import com.wairesd.batmine.batclient.core.quickchat.QuickChatBinds;
import com.wairesd.batmine.batclient.core.quickchat.QuickChatRepeats;
import com.wairesd.batmine.batclient.core.quickchat.QuickChatSender;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import org.lwjgl.glfw.GLFW;

/**
 * Версионный адаптер QuickChat: чем опрашивать ввод и как отправить текст.
 *
 * <p>Диапазоны кодов, фронт нажатия, интервал повтора, выбор слота по колесу и
 * решение «команда или сообщение» — в {@code core/quickchat}.</p>
 */
public final class QuickChatHandler {

    /** Состояние повторов (было двумя static-массивами на каждое дерево) владеет ядро. */
    private static final QuickChatRepeats REPEATS = new QuickChatRepeats();

    private QuickChatHandler() {}

    /** 1.21.x: ввод опрашивается GLFW напрямую у ручки окна. */
    private record GlfwProbe(long window) implements QuickChatRepeats.InputProbe {
        @Override public boolean keyDown(int keyCode) {
            return GLFW.glfwGetKey(window, keyCode) == GLFW.GLFW_PRESS;
        }
        @Override public boolean mouseDown(int button) {
            return GLFW.glfwGetMouseButton(window, button) == GLFW.GLFW_PRESS;
        }
    }

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null || client.currentScreen != null) return;
            BatClientConfig cfg = BatClientConfig.get();
            REPEATS.tick(cfg, new GlfwProbe(client.getWindow().getHandle()), slot -> fire(client, cfg, slot));
        });
    }

    /**
     * Вызывается из миксина колеса мыши (Mouse.onMouseScroll).
     * vertical > 0 — вверх, < 0 — вниз.
     */
    public static void onScroll(double vertical) {
        MinecraftClient client = MinecraftClient.getInstance();
        // Работает только в игре, не в меню/чате.
        if (client.player == null || client.currentScreen != null) return;
        BatClientConfig cfg = BatClientConfig.get();
        REPEATS.fireScroll(cfg, vertical, slot -> fire(client, cfg, slot));
    }

    private static void fire(MinecraftClient client, BatClientConfig cfg, int slot) {
        ClientPlayerEntity player = client.player;
        if (player == null) return;
        QuickChatSender.send(QuickChatBinds.commandAt(cfg, slot), new QuickChatSender.Sink() {
            @Override public void sendCommand(String commandWithoutSlash) {
                player.networkHandler.sendChatCommand(commandWithoutSlash);
            }
            @Override public void sendChat(String message) {
                player.networkHandler.sendChatMessage(message);
            }
        });
    }
}
