package com.wairesd.batmine.batclient.mixin.mc12111;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.ClickEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Открывает доступ к protected static Screen.handleClickEvent для нашего кода.
 */
@Mixin(Screen.class)
public interface ScreenClickAccessor {

    @Invoker("handleClickEvent")
    static void batclient$handleClickEvent(ClickEvent event, MinecraftClient mc, Screen screen) {
        throw new AssertionError();
    }
}
