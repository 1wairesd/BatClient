package com.wairesd.batmine.batclient.mixin.mc263;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.ClickEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Открывает доступ к protected static Screen.handleClickEvent для нашего кода.
 */
@Mixin(Screen.class)
public interface ScreenClickAccessor {

    @Invoker("defaultHandleGameClickEvent")
    static void batclient$handleClickEvent(ClickEvent event, Minecraft mc, Screen screen) {
        throw new AssertionError();
    }
}
