package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.gui.BatClientScreen;
import com.wairesd.batmine.batclient.client.gui.UpdateButtonBadge;
import com.wairesd.batmine.batclient.client.gui.UpdateNotificationCard;
import com.wairesd.batmine.batclient.core.ui.NotificationLayout;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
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
        for (GuiEventListener el : self.children()) {
            if (!(el instanceof AbstractWidget w)) continue;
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
        Minecraft mc = accessor.getClient();
        AbstractWidget anchor = accessor.invokeAddDrawableChild(
            Button.builder(
                Component.literal("⚡ BatClient").withStyle(s -> s.withColor(0xEF4444).withBold(true)),
                btn -> mc.gui.setScreen(new BatClientScreen(mc.gui.screen()))
            )
            .bounds(btnX, btnY, btnWidth, btnHeight)
            .build()
        );
        attachUpdateCard(self, accessor, anchor);
        // Бейдж «есть обновление» добавляется после расчёта карточки, чтобы не попасть в препятствия.
        accessor.invokeAddDrawableChild(new UpdateButtonBadge(anchor.getX(), anchor.getY(), anchor.getWidth()));
    }

    /** Карточка обновления ставится рядом с кнопкой BatClient и не перекрывает ванильные виджеты. */
    private static void attachUpdateCard(Screen self, ScreenAccessor accessor, AbstractWidget anchor) {
        List<NotificationLayout.Rect> obstacles = new ArrayList<>();
        for (GuiEventListener el : self.children()) {
            if (!(el instanceof AbstractWidget w) || w == anchor) continue;
            if (w.getWidth() <= 0 || w.getHeight() <= 0) continue;
            obstacles.add(new NotificationLayout.Rect(w.getX(), w.getY(), w.getWidth(), w.getHeight()));
        }
        NotificationLayout.Rect anchorRect = new NotificationLayout.Rect(
                anchor.getX(), anchor.getY(), anchor.getWidth(), anchor.getHeight());
        NotificationLayout.Placement placement =
                NotificationLayout.place(anchorRect, obstacles, self.width, self.height);
        if (placement != null) {
            accessor.invokeAddDrawableChild(new UpdateNotificationCard(self, placement.x(), placement.y()));
        }
    }
}
