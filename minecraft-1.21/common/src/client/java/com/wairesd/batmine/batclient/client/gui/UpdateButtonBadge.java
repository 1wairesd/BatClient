package com.wairesd.batmine.batclient.client.gui;

import com.wairesd.batmine.batclient.client.update.UpdateManager;
import com.wairesd.batmine.batclient.core.ui.NotificationIndicator;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;

/**
 * Постоянный бейдж «доступно обновление» в правом верхнем углу кнопки
 * «⚡ BatClient» на главном меню (1.21.11). Рисуется, пока
 * {@link UpdateManager#isUpdateIndicatorVisible()} истинно: даже если карточку
 * закрыли крестиком или для неё не нашлось места. Виджет декоративный —
 * неактивен (клики проходят сквозь него на кнопку), размер 1×1 в углу кнопки.
 */
public class UpdateButtonBadge extends ClickableWidget {

    private final int centerX;
    private final int centerY;

    public UpdateButtonBadge(int anchorX, int anchorY, int anchorWidth) {
        super(anchorX, anchorY, 1, 1, Text.empty());
        this.centerX = NotificationIndicator.badgeCenterX(anchorX + anchorWidth);
        this.centerY = NotificationIndicator.badgeCenterY(anchorY);
        this.active = false;
        this.visible = true;
    }

    @Override
    public void renderWidget(DrawContext ctx, int mouseX, int mouseY, float delta) {
        if (!UpdateManager.get().isUpdateIndicatorVisible()) return;
        RenderUtil.drawUpdateBadge(ctx, centerX, centerY, System.currentTimeMillis());
    }

    @Override
    public void appendClickableNarrations(NarrationMessageBuilder builder) {
    }
}
