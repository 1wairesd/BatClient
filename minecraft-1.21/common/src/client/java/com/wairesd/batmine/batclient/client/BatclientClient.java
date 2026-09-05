package com.wairesd.batmine.batclient.client;

import com.wairesd.batmine.batclient.client.chat.ChatPosition;
import com.wairesd.batmine.batclient.client.discord.DiscordRPCManager;
import com.wairesd.batmine.batclient.client.gui.BatClientScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public class BatclientClient implements ClientModInitializer {

    public static KeyBinding openMenuKey;

    // ── Drag polling state ────────────────────────────────────────────────────
    private boolean prevLeftDown = false;
    private double  prevMouseX   = 0;
    private double  prevMouseY   = 0;

    @Override
    public void onInitializeClient() {
        KeyBinding.Category batClientCategory = KeyBinding.Category.create(
            Identifier.of("batclient", "main")
        );

        openMenuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.batclient.open_menu",
            InputUtil.Type.KEYSYM,
            GLFW.GLFW_KEY_B,
            batClientCategory
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            // Open menu key
            while (openMenuKey.wasPressed()) {
                if (client.currentScreen == null) {
                    client.setScreen(new BatClientScreen(null));
                }
            }

            // Chat drag polling — работает когда открыт чат
            if (client.currentScreen instanceof net.minecraft.client.gui.screen.ChatScreen) {
                pollChatDrag(client);
            } else if (prevLeftDown) {
                prevLeftDown = false;
                ChatPosition.get().dragging = false;
            }
        });

        QuickChatHandler.register();

        // Chat tabs
        com.wairesd.batmine.batclient.client.chat.ChatTabManager.get().ensureDefaults();

        // Discord RPC
        DiscordRPCManager.get().start();

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) ->
            DiscordRPCManager.get().update());

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
            DiscordRPCManager.get().update());

        ClientLifecycleEvents.CLIENT_STOPPING.register(client ->
            DiscordRPCManager.get().stop());
    }

    private void pollChatDrag(MinecraftClient client) {
        com.wairesd.batmine.batclient.client.chat.ChatPosition pos =
            com.wairesd.batmine.batclient.client.chat.ChatPosition.get();
        if (!pos.enabled) return;

        net.minecraft.client.util.Window window = client.getWindow();
        int mx = (int)(client.mouse.getX() * window.getScaledWidth()  / window.getWidth());
        int my = (int)(client.mouse.getY() * window.getScaledHeight() / window.getHeight());

        boolean leftDown = GLFW.glfwGetMouseButton(window.getHandle(),
                           GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;

        if (!leftDown) {
            // Кнопка отпущена — заканчиваем drag или resize
            if (pos.dragging || pos.resizing) {
                pos.dragging  = false;
                pos.resizing  = false;
                pos.save();
            }
            prevLeftDown = false;
            prevMouseX = mx;
            prevMouseY = my;
            return;
        }

        if (!prevLeftDown) {
            prevLeftDown = true;
            prevMouseX = mx;
            prevMouseY = my;
            return;
        }

        int dx = mx - (int) prevMouseX;
        int dy = my - (int) prevMouseY;

        if (pos.dragging) {
            pos.offsetX = mx - pos.dragOffX;
            pos.offsetY = my - pos.dragOffY;
        } else if (pos.resizing) {
            int dw = mx - pos.resizeStartMX;
            int dh = my - pos.resizeStartMY;
            if (pos.resizeRight)  pos.customWidth  = Math.max(80, pos.resizeStartW + dw);
            if (pos.resizeBottom) pos.customHeight = Math.max(40, pos.resizeStartH + dh);
        }

        prevMouseX = mx;
        prevMouseY = my;
    }
}
