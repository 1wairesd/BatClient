package com.wairesd.batmine.batclient.client.gui;

import com.wairesd.batmine.batclient.client.update.UpdateManager;
import com.wairesd.batmine.batclient.core.ui.NotificationLayout;
import com.wairesd.batmine.batclient.core.ui.UiTheme;
import com.wairesd.batmine.batclient.core.update.UpdatePresentation;
import com.wairesd.batmine.batclient.core.update.UpdateSnapshot;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;

/**
 * Компактная карточка уведомления об обновлении в главном меню (26.3).
 * Показывается один раз за сессию, не издаёт звук, не открывает экран сама и
 * не перекрывает ванильные кнопки (размещение — {@link NotificationLayout}).
 */
public class UpdateNotificationCard extends AbstractWidget {

    private static final int TEXT_INSET = 8;
    private static final int CLOSE_W = 14;

    private final Screen parent;
    private UpdateSnapshot shown;

    public UpdateNotificationCard(Screen parent, int x, int y) {
        super(x, y, NotificationLayout.CARD_WIDTH, NotificationLayout.CARD_HEIGHT, Component.empty());
        this.parent = parent;
        this.active = false;
        this.visible = true;
    }

    private int closeX() {
        return getX() + getWidth() - CLOSE_W;
    }

    private void claimIfNeeded() {
        UpdateManager manager = UpdateManager.get();
        UpdateSnapshot current = shown;
        if (current == null) {
            UpdateSnapshot claimed = manager.claimPendingNotification();
            if (claimed == null) {
                active = false;
                return;
            }
            shown = claimed;
            active = true;
            return;
        }
        if (!manager.isNotificationActive(current.release().version())) {
            shown = null;
            active = false;
        }
    }

    @Override
    public void extractWidgetRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        claimIfNeeded();
        UpdateSnapshot current = shown;
        if (current == null) return;

        boolean hover = isHovered();
        boolean closeHover = mouseX >= closeX() && mouseX < getX() + getWidth()
                && mouseY >= getY() && mouseY < getY() + getHeight();

        RenderUtil.drawRoundRect(ctx, getX(), getY(), getWidth(), getHeight(),
                UiTheme.PANEL, hover ? UiTheme.BORDER_LIGHT : UiTheme.BORDER);
        ctx.fill(getX() + 1, getY() + 3, getX() + 4, getY() + getHeight() - 3, UiTheme.ACCENT);

        int maxTextW = getWidth() - TEXT_INSET - CLOSE_W;
        Font renderer = Minecraft.getInstance().font;
        String title = renderer.plainSubstrByWidth(
                translate(UpdatePresentation.notificationTitle(current.release().version())), maxTextW);
        String subtitle = renderer.plainSubstrByWidth(
                translate(UpdatePresentation.notificationSubtitle(current.release().channel())), maxTextW);

        ctx.text(renderer,
                Component.literal(title).withStyle(s -> s.withColor(UiTheme.TEXT)),
                getX() + TEXT_INSET, getY() + 3, UiTheme.TEXT);
        ctx.text(renderer,
                Component.literal(subtitle).withStyle(s -> s.withColor(UiTheme.MUTED)),
                getX() + TEXT_INSET, getY() + 12, UiTheme.MUTED);
        ctx.text(renderer,
                Component.literal("×").withStyle(s -> s.withColor(closeHover ? UiTheme.ACCENT : UiTheme.MUTED)),
                closeX() + 4, getY() + 8, closeHover ? UiTheme.ACCENT : UiTheme.MUTED);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (!active || !visible || shown == null) return false;
        if (click.button() != 1) return false; // 26.x: нумерация SDL — ЛКМ=1
        if (!isMouseOver(click.x(), click.y())) return false;
        UpdateSnapshot current = shown;
        shown = null;
        active = false;
        if (click.x() >= closeX() && click.x() < getX() + getWidth()) {
            UpdateManager.get().dismissNotification();
        } else {
            Minecraft.getInstance().gui.setScreen(new UpdateScreen(parent, current));
        }
        return true;
    }

    @Override
    public void playDownSound(SoundManager soundManager) {
        // Уведомление не издаёт звуков.
    }

    @Override
    public void updateWidgetNarration(NarrationElementOutput output) {
    }

    private static String translate(UpdatePresentation.Line line) {
        List<String> args = line.args();
        Component text = args.isEmpty()
                ? Component.translatable(line.key())
                : Component.translatable(line.key(), args.toArray());
        return text.getString();
    }
}
