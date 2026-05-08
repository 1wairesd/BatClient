package com.wairesd.batmine.batclient.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.network.ClientPlayerEntity;
import org.lwjgl.glfw.GLFW;

public class QuickChatHandler {

    private static final boolean[] WAS_PRESSED = new boolean[9];

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null || client.currentScreen != null) return;

            long window = client.getWindow().getHandle();
            BatClientConfig cfg = BatClientConfig.get();

            for (int i = 0; i < Math.min(9, cfg.quickChatKeys.length); i++) {
                int key = cfg.quickChatKeys[i];
                if (key < 0) { WAS_PRESSED[i] = false; continue; }

                boolean pressed = GLFW.glfwGetKey(window, key) == GLFW.GLFW_PRESS;
                if (pressed && !WAS_PRESSED[i]) {
                    String cmd = cfg.quickChatCommands[i];
                    if (cmd != null && !cmd.isBlank()) {
                        send(client.player, cmd.trim());
                    }
                }
                WAS_PRESSED[i] = pressed;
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
