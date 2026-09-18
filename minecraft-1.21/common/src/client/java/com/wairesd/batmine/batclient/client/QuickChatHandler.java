package com.wairesd.batmine.batclient.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import org.lwjgl.glfw.GLFW;

public class QuickChatHandler {

    // Динамические массивы состояний — размер подстраивается под кол-во биндов.
    // wasPressed: предыдущее состояние "нажато" для edge-detection (клавиши и кнопки мыши).
    private static boolean[] wasPressed = new boolean[0];
    // repeatCooldown: сколько тиков осталось до следующего повтора в режиме "зажать и спамить".
    private static int[]     repeatCooldown = new int[0];

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null || client.currentScreen != null) return;

            long window = client.getWindow().getHandle();
            BatClientConfig cfg = BatClientConfig.get();

            int count = Math.min(cfg.quickChatKeys.length, cfg.quickChatCommands.length);

            // Расширяем массивы состояний если биндов стало больше
            if (wasPressed.length < count) {
                boolean[] resized = new boolean[count];
                System.arraycopy(wasPressed, 0, resized, 0, wasPressed.length);
                wasPressed = resized;
            }
            if (repeatCooldown.length < count) {
                int[] resized = new int[count];
                System.arraycopy(repeatCooldown, 0, resized, 0, repeatCooldown.length);
                repeatCooldown = resized;
            }

            // Интервал повтора в тиках (защита от нуля/отрицательных значений).
            int interval = Math.max(1, cfg.quickChatRepeatIntervalTicks);

            for (int i = 0; i < count; i++) {
                int code = cfg.quickChatKeys[i];
                if (BindCodec.isUnset(code) || BindCodec.isScroll(code)) {
                    // Колёсико обрабатывается событием (onScroll), не поллингом.
                    wasPressed[i] = false;
                    repeatCooldown[i] = 0;
                    continue;
                }

                boolean pressed;
                if (BindCodec.isMouse(code)) {
                    pressed = GLFW.glfwGetMouseButton(window, BindCodec.mouseButton(code)) == GLFW.GLFW_PRESS;
                } else {
                    pressed = GLFW.glfwGetKey(window, code) == GLFW.GLFW_PRESS;
                }

                boolean repeat = i < cfg.quickChatRepeat.length && cfg.quickChatRepeat[i];

                if (pressed && !wasPressed[i]) {
                    // Переход "отпущено -> нажато": всегда стреляем сразу.
                    fireSlot(client, i);
                    repeatCooldown[i] = interval;
                } else if (pressed && repeat) {
                    // Клавиша удерживается и включён режим спама: повтор по интервалу.
                    if (--repeatCooldown[i] <= 0) {
                        fireSlot(client, i);
                        repeatCooldown[i] = interval;
                    }
                }

                wasPressed[i] = pressed;
            }
        });
    }

    /**
     * Вызывается из миксина колеса мыши (Mouse.onMouseScroll).
     * vertical > 0 — вверх, < 0 — вниз.
     */
    public static void onScroll(double vertical) {
        if (vertical == 0) return;
        MinecraftClient client = MinecraftClient.getInstance();
        // Работает только в игре, не в меню/чате.
        if (client.player == null || client.currentScreen != null) return;

        int target = vertical > 0 ? BindCodec.SCROLL_UP : BindCodec.SCROLL_DOWN;
        BatClientConfig cfg = BatClientConfig.get();
        int count = Math.min(cfg.quickChatKeys.length, cfg.quickChatCommands.length);
        for (int i = 0; i < count; i++) {
            if (cfg.quickChatKeys[i] == target) {
                fireSlot(client, i);
            }
        }
    }

    private static void fireSlot(MinecraftClient client, int i) {
        BatClientConfig cfg = BatClientConfig.get();
        if (i >= cfg.quickChatCommands.length) return;
        String cmd = cfg.quickChatCommands[i];
        if (cmd != null && !cmd.isBlank()) {
            send(client.player, cmd.trim());
        }
    }

    private static void send(ClientPlayerEntity player, String cmd) {
        if (player == null) return;
        if (cmd.startsWith("/"))
            player.networkHandler.sendChatCommand(cmd.substring(1));
        else
            player.networkHandler.sendChatMessage(cmd);
    }
}
