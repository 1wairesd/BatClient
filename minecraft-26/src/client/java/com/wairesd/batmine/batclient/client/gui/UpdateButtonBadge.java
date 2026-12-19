package com.wairesd.batmine.batclient.client.gui;

import com.wairesd.batmine.batclient.client.update.UpdateManager;
import com.wairesd.batmine.batclient.core.ui.NotificationIndicator;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/**
 * Постоянный бейдж «доступно обновление» в правом верхнем углу кнопки
 * «⚡ BatClient» на главном меню (26.3). Рисуется, пока
 * {@link UpdateManager#isUpdateIndicatorVisible()} истинно: даже если карточку
 * закрыли крестиком или для неё не нашлось места. Виджет декоративный —
 * неактивен (клики проходят сквозь него на кнопку), размер 1×1 в углу кнопки.
 */
public class UpdateButtonBadge extends AbstractWidget {

    private final int centerX;
    private final int centerY;

    public UpdateButtonBadge(int anchorX, int anchorY, int anchorWidth) {
        super(anchorX, anchorY, 1, 1, Component.empty());
        this.centerX = NotificationIndicator.badgeCenterX(anchorX + anchorWidth);
        this.centerY = NotificationIndicator.badgeCenterY(anchorY);
        this.active = false;
        this.visible = true;
    }

    @Override
    public void extractWidgetRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        if (!UpdateManager.get().isUpdateIndicatorVisible()) return;
        RenderUtil.drawUpdateBadge(ctx, centerX, centerY, System.currentTimeMillis());
    }

    @Override
    public void updateWidgetNarration(NarrationElementOutput output) {
    }
}
