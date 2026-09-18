package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.gui.BatClientScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Добавляет кнопку "⚡ BatClient" в главное меню (TitleScreen).
 *
 * Раскладка TitleScreen меняется от версии к версии (положение логотипа и
 * кнопок), поэтому Y не угадывается константой. Вместо этого мы находим самую
 * НИЖНЮЮ уже добавленную ванильную кнопку и ставим свою под ней с отступом —
 * так она гарантированно не наезжает на "Одиночная игра"/"Настройки"/"Выйти
 * из игры" на любой версии.
 */
@Mixin(TitleScreen.class)
public abstract class TitleScreenMixin {

    @Inject(method = "init", at = @At("TAIL"))
    private void batclient$addButton(CallbackInfo ci) {
        Screen self = (Screen)(Object) this;

        int btnWidth  = 98;
        int btnHeight = 20;
        int gap       = 4;
        int btnX = self.width / 2 - btnWidth / 2;

        // Ищем нижний край РЯДА обычных кнопок меню, а не любого виджета:
        // берём только кнопки стандартной высоты (20px), пересекающие центр
        // экрана по X. Это отсекает полноэкранные/боковые виджеты (сплэш,
        // иконки языка/аксессибилити), из-за которых кнопка уезжала к краю.
        // Обычные кнопки меню: высота 20px и заметная ширина (> 40px).
        // Это отсекает полноэкранные виджеты (сплэш) и узкие иконки 20x20
        // (язык/аксессибилити), из-за которых кнопка уезжала к краю экрана.
        int bottomButtonY = Integer.MIN_VALUE;
        for (Element el : self.children()) {
            if (!(el instanceof ClickableWidget w)) continue;
            if (w.getHeight() != 20 || w.getWidth() <= 40) continue;
            int wBottom = w.getY() + w.getHeight();
            if (wBottom > bottomButtonY) bottomButtonY = wBottom;
        }

        int btnY;
        if (bottomButtonY != Integer.MIN_VALUE) {
            // Небольшой фиксированный отступ под нижним рядом кнопок меню.
            btnY = bottomButtonY + gap;
        } else {
            // Fallback: если кнопок почему-то нет.
            btnY = self.height / 4 + 48 + 72 + 12;
        }
        // Страховка от вылезания за нижний край экрана.
        if (btnY + btnHeight > self.height - 2) btnY = self.height - btnHeight - 2;

        ScreenAccessor accessor = (ScreenAccessor)(Object) this;
        MinecraftClient mc = accessor.getClient();
        accessor.invokeAddDrawableChild(
            ButtonWidget.builder(
                Text.literal("⚡ BatClient").styled(s -> s.withColor(0xEF4444).withBold(true)),
                btn -> mc.setScreen(new BatClientScreen(mc.currentScreen))
            )
            .dimensions(btnX, btnY, btnWidth, btnHeight)
            .build()
        );
    }
}
