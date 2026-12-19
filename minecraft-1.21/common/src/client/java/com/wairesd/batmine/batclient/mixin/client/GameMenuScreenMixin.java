package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.gui.BatClientScreen;
import com.wairesd.batmine.batclient.client.gui.UpdateButtonBadge;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameMenuScreen.class)
public abstract class GameMenuScreenMixin {

    @Inject(method = "init", at = @At("TAIL"))
    private void batclient$addButton(CallbackInfo ci) {
        Screen self = (Screen)(Object) this;

        int btnWidth  = 98;
        int btnHeight = 20;
        int btnX = self.width / 2 - btnWidth / 2;
        int btnY = self.height / 4 + 168 + 12;

        ScreenAccessor accessor = (ScreenAccessor)(Object) this;
        MinecraftClient mc = accessor.getClient();
        ClickableWidget anchor = accessor.invokeAddDrawableChild(
            ButtonWidget.builder(
                Text.literal("⚡ BatClient").styled(s -> s.withColor(0xEF4444).withBold(true)),
                btn -> mc.setScreen(new BatClientScreen(mc.currentScreen))
            )
            .dimensions(btnX, btnY, btnWidth, btnHeight)
            .build()
        );
        // Тот же бейдж «есть обновление», что и на кнопке главного меню.
        accessor.invokeAddDrawableChild(new UpdateButtonBadge(anchor.getX(), anchor.getY(), anchor.getWidth()));
    }
}
