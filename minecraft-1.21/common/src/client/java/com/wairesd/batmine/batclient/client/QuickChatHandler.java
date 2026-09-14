package com.wairesd.batmine.batclient.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.network.ClientPlayerEntity;
import org.lwjgl.glfw.GLFW;

public class QuickChatHandler {

    // Динамический массив состояний — размер подстраивается под кол-во биндов
    private static boolean[] wasPressed = new boolean[0];

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null || client.currentScreen != null) return;

            long window = client.getWindow().getHandle();
            BatClientConfig cfg = BatClientConfig.get();

            int count = Math.min(cfg.quickChatKeys.length, cfg.quickChatCommands.length);

            // Расширяем массив состояний если биндов стало больше
            if (wasPressed.length < count) {
                boolean[] resized = new boolean[count];
                System.arraycopy(wasPressed, 0, resized, 0, wasPressed.length);
                wasPressed = resized;
            }

            for (int i = 0; i < count; i++) {
                int key = cfg.quickChatKeys[i];
                if (key < 0) { wasPressed[i] = false; continue; }

                boolean pressed = GLFW.glfwGetKey(window, key) == GLFW.GLFW_PRESS;
                if (pressed && !wasPressed[i]) {
                    String cmd = cfg.quickChatCommands[i];
                    if (cmd != null && !cmd.isBlank()) {
                        send(client.player, cmd.trim());
                    }
                }
                wasPressed[i] = pressed;
            }
        });
    }

    private static void send(ClientPlayerEntity player, String cmd) {
        if (cmd.startsWith("/"))
            player.networkHandler.sendChatCommand(cmd.substring(1));
        else
            player.networkHandler.sendChatMessage(cmd);
    }
}
