package com.wairesd.batmine.batclient.client.gui;

import com.wairesd.batmine.batclient.client.update.UpdateManager;
import com.wairesd.batmine.batclient.core.ui.NotificationLayout;
import com.wairesd.batmine.batclient.core.ui.UiTheme;
import com.wairesd.batmine.batclient.core.update.UpdatePresentation;
import com.wairesd.batmine.batclient.core.update.UpdateSnapshot;
import java.util.List;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.sound.SoundManager;
import net.minecraft.text.Text;

/**
 * Компактная карточка уведомления об обновлении в главном меню (1.21.11).
 * Показывается один раз за сессию, не издаёт звук, не открывает экран сама и
 * не перекрывает ванильные кнопки (размещение — {@link NotificationLayout}).
 */
public class UpdateNotificationCard extends ClickableWidget {

    private static final int TEXT_INSET = 8;
    private static final int CLOSE_W = 14;

    private final Screen parent;
    private UpdateSnapshot shown;

    public UpdateNotificationCard(Screen parent, int x, int y) {
        super(x, y, NotificationLayout.CARD_WIDTH, NotificationLayout.CARD_HEIGHT, Text.empty());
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
    public void renderWidget(DrawContext ctx, int mouseX, int mouseY, float delta) {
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
        TextRenderer renderer = MinecraftClient.getInstance().textRenderer;
        String title = renderer.trimToWidth(
                translate(UpdatePresentation.notificationTitle(current.release().version())), maxTextW);
        String subtitle = renderer.trimToWidth(
                translate(UpdatePresentation.notificationSubtitle(current.release().channel())), maxTextW);

        ctx.drawTextWithShadow(renderer,
                Text.literal(title).styled(s -> s.withColor(UiTheme.TEXT)),
                getX() + TEXT_INSET, getY() + 3, UiTheme.TEXT);
        ctx.drawTextWithShadow(renderer,
                Text.literal(subtitle).styled(s -> s.withColor(UiTheme.MUTED)),
                getX() + TEXT_INSET, getY() + 12, UiTheme.MUTED);
        ctx.drawTextWithShadow(renderer,
                Text.literal("×").styled(s -> s.withColor(closeHover ? UiTheme.ACCENT : UiTheme.MUTED)),
                closeX() + 4, getY() + 8, closeHover ? UiTheme.ACCENT : UiTheme.MUTED);
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (!active || !visible || shown == null) return false;
        if (click.button() != 0) return false;
        if (!isMouseOver(click.x(), click.y())) return false;
        UpdateSnapshot current = shown;
        shown = null;
        active = false;
        if (click.x() >= closeX() && click.x() < getX() + getWidth()) {
            UpdateManager.get().dismissNotification();
        } else {
            MinecraftClient.getInstance().setScreen(new UpdateScreen(parent, current));
        }
        return true;
    }

    @Override
    public void playDownSound(SoundManager soundManager) {
        // Уведомление не издаёт звуков.
    }

    @Override
    public void appendClickableNarrations(NarrationMessageBuilder builder) {
    }

    private static String translate(UpdatePresentation.Line line) {
        List<String> args = line.args();
        Text text = args.isEmpty()
                ? Text.translatable(line.key())
                : Text.translatable(line.key(), args.toArray());
        return text.getString();
    }
}
