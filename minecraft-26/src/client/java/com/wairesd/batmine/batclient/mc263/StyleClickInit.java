package com.wairesd.batmine.batclient.mc263;

import com.wairesd.batmine.batclient.client.chat.BatChatRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.ClickEvent;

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
            Minecraft mc = Minecraft.getInstance();
            Screen screen = mc.gui.screen();
            if (screen == null) return false;
            com.wairesd.batmine.batclient.mixin.mc263.ScreenClickAccessor
                .batclient$handleClickEvent(click, mc, screen);
            return true;
        });
    }
}
