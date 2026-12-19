package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.gui.BatClientScreen;
import com.wairesd.batmine.batclient.client.gui.UpdateButtonBadge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PauseScreen.class)
public abstract class GameMenuScreenMixin {

    @Inject(method = "init", at = @At("TAIL"))
    private void batclient$addButton(CallbackInfo ci) {
        Screen self = (Screen)(Object) this;

        int btnWidth  = 98;
        int btnHeight = 20;
        int btnX = self.width / 2 - btnWidth / 2;
        int btnY = self.height / 4 + 168 + 12;

        ScreenAccessor accessor = (ScreenAccessor)(Object) this;
        Minecraft mc = accessor.getClient();
        AbstractWidget anchor = accessor.invokeAddDrawableChild(
            Button.builder(
                Component.literal("⚡ BatClient").withStyle(s -> s.withColor(0xEF4444).withBold(true)),
                btn -> mc.gui.setScreen(new BatClientScreen(mc.gui.screen()))
            )
            .bounds(btnX, btnY, btnWidth, btnHeight)
            .build()
        );
        // Тот же бейдж «есть обновление», что и на кнопке главного меню.
        accessor.invokeAddDrawableChild(new UpdateButtonBadge(anchor.getX(), anchor.getY(), anchor.getWidth()));
    }
}
