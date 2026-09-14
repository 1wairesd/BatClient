package com.wairesd.batmine.batclient.mc12111;

import com.wairesd.batmine.batclient.client.chat.BatChatRenderer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.Style;

/**
 * Версионная (1.21.11) реализация обработки клика по стилю чата.
 * Компилируется под 1.21.11 — вызов Screen.handleClickEvent маппится напрямую,
 * без рефлексии (которая ломается на обфусцированных именах).
 */
public final class StyleClickInit {

    private static boolean registered = false;

    public static void register() {
        if (registered) return;
        registered = true;

        BatChatRenderer.get().setStyleClickHandler(style -> {
            ClickEvent click = style.getClickEvent();
            if (click == null) return false;
            MinecraftClient mc = MinecraftClient.getInstance();
            Screen screen = mc.currentScreen;
            if (screen == null) return false;
            com.wairesd.batmine.batclient.mixin.mc12111.ScreenClickAccessor
                .batclient$handleClickEvent(click, mc, screen);
            return true;
        });
    }
}
