package com.wairesd.batmine.batclient.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.wairesd.batmine.batclient.client.chat.ChatManager;
import com.wairesd.batmine.batclient.client.discord.DiscordRPCManager;
import com.wairesd.batmine.batclient.client.gui.BatClientScreen;
import com.wairesd.batmine.batclient.client.optimization.RenderCaches;
import com.wairesd.batmine.batclient.client.update.UpdateManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.resources.Identifier;

public class BatclientClient implements ClientModInitializer {

    public static KeyMapping openMenuKey;


    @Override
    public void onInitializeClient() {
        // Конфиг грузится один раз и на клиентском треде — до Discord RPC и проверки
        // обновлений, которые обращаются к нему из своих потоков.
        BatClientConfig.get();

        KeyMapping.Category batClientCategory = KeyMapping.Category.register(
            Identifier.fromNamespaceAndPath("batclient", "main")
        );

        openMenuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.batclient.open_menu",
            InputConstants.Type.KEYBOARD,
            InputConstants.KEY_B,
            batClientCategory
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openMenuKey.consumeClick()) {
                if (client.gui.screen() == null) {
                    client.gui.setScreen(new BatClientScreen(null));
                }
            }
            // Drag/resize окон чата теперь обрабатывается в ChatScreenMixin.render
            // (каждый кадр — плавно, без рывков)

        });

        QuickChatHandler.register();
        PhysgunScroll.register();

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
                    Minecraft mc = Minecraft.getInstance();
                    int ticks = mc.gui.hud.getGuiTicks();
                    boolean focused = mc.gui.screen() instanceof ChatScreen;
                    com.wairesd.batmine.batclient.client.chat.BatChatRenderer.get()
                        .renderAll(ctx, ticks, focused);
                } else {
                    original.extractRenderState(ctx, tickCounter);
                }
            }
        );

        // Discord RPC
        DiscordRPCManager.get().start();
        // Проверка обновлений стартует асинхронно и не блокирует инициализацию.
        UpdateManager.get().start();
        // Кадровые кеши рендера имеют смысл только внутри одного мира (§13).
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            RenderCaches.reset();
            DiscordRPCManager.get().update();
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            RenderCaches.reset();
            DiscordRPCManager.get().update();
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            DiscordRPCManager.get().stop();
            UpdateManager.get().shutdown();
        });
    }
}
