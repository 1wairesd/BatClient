package com.wairesd.batmine.batclient.client;

import com.wairesd.batmine.batclient.client.chat.ChatManager;
import com.wairesd.batmine.batclient.client.discord.DiscordRPCManager;
import com.wairesd.batmine.batclient.client.gui.BatClientScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public class BatclientClient implements ClientModInitializer {

    public static KeyBinding openMenuKey;

    // Предыдущее состояние клавиши SafeJoin-тумблера (edge detection)
    private static boolean safeJoinTogglePrev = false;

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
            while (openMenuKey.wasPressed()) {
                if (client.currentScreen == null) {
                    client.setScreen(new BatClientScreen(null));
                }
            }
            // Drag/resize окон чата теперь обрабатывается в ChatScreenMixin.render
            // (каждый кадр — плавно, без рывков)

            // SafeJoin: тик менеджера + ручной хоткей-тумблер
            BatClientConfig cfg = BatClientConfig.get();
            if (cfg.safeJoinEnabled) {
                SafeJoinManager.get().tick(client);

                int toggle = cfg.safeJoinToggleKey;
                if (toggle >= 0 && client.player != null) {
                    long window = client.getWindow().getHandle();
                    boolean pressed = GLFW.glfwGetKey(window, toggle) == GLFW.GLFW_PRESS;
                    if (pressed && !safeJoinTogglePrev) {
                        SafeJoinManager.get().toggle();
                    }
                    safeJoinTogglePrev = pressed;
                }
            }
        });

        QuickChatHandler.register();

        // Chat system
        ChatManager.get().ensureDefaults();

        // Запоминаем свои отправленные сообщения/команды — чтобы пинг не срабатывал
        // на эхо нашего собственного сообщения с ником.
        net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents.CHAT.register(
            msg -> ChatManager.get().onSelfSend(msg));
        net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents.COMMAND.register(
            cmd -> ChatManager.get().onSelfSend(cmd));

        // Заменяем ванильный CHAT элемент нашим рендером.
        // Когда кастомный чат включён — рисуем свой, иначе делегируем оригиналу.
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.replaceElement(
            net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements.CHAT,
            original -> (ctx, tickCounter) -> {
                ChatManager mgr = ChatManager.get();
                if (mgr.enabled) {
                    net.minecraft.client.MinecraftClient mc =
                        net.minecraft.client.MinecraftClient.getInstance();
                    int ticks = mc.inGameHud.getTicks();
                    mgr.currentTick = ticks;
                    boolean focused = mc.currentScreen
                        instanceof net.minecraft.client.gui.screen.ChatScreen;
                    com.wairesd.batmine.batclient.client.chat.BatChatRenderer.get()
                        .renderAll(ctx, ticks, focused);
                } else {
                    original.render(ctx, tickCounter);
                }
            }
        );

        // Discord RPC
        DiscordRPCManager.get().start();
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            DiscordRPCManager.get().update();
            SafeJoinManager.get().onJoin();
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            DiscordRPCManager.get().update();
            SafeJoinManager.get().unfreeze();
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client ->
            DiscordRPCManager.get().stop());
    }
}
