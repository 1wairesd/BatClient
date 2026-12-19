package com.wairesd.batmine.batclient.client.gui;

import com.wairesd.batmine.batclient.client.update.UpdateManager;
import com.wairesd.batmine.batclient.core.ui.NotificationIndicator;
import com.wairesd.batmine.batclient.core.ui.NotificationLayout;
import com.wairesd.batmine.batclient.core.ui.UiTheme;
import com.wairesd.batmine.batclient.core.ui.UpdateIcon;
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
 * Рамка карточки пульсирует, слева от заголовка — стрелка обновления, внизу
 * кнопка «Открыть», крестик в правом верхнем углу закрывает карточку.
 */
public class UpdateNotificationCard extends ClickableWidget {

    private final Screen parent;
    private UpdateSnapshot shown;

    public UpdateNotificationCard(Screen parent, int x, int y) {
        super(x, y, NotificationLayout.CARD_WIDTH, NotificationLayout.CARD_HEIGHT, Text.empty());
        this.parent = parent;
        this.active = false;
        this.visible = true;
    }

    private int closeX() {
        return getX() + getWidth() - NotificationLayout.CLOSE_W;
    }

    private int actionX() {
        return getX() + NotificationLayout.ACTION_X;
    }

    private int actionY() {
        return getY() + NotificationLayout.ACTION_Y;
    }

    private boolean inClose(double mouseX, double mouseY) {
        return mouseX >= closeX() && mouseX < getX() + getWidth()
                && mouseY >= getY() && mouseY < getY() + NotificationLayout.CLOSE_H;
    }

    private boolean inAction(int mouseX, int mouseY) {
        return mouseX >= actionX() && mouseX < actionX() + NotificationLayout.ACTION_W
                && mouseY >= actionY() && mouseY < actionY() + NotificationLayout.ACTION_H;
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
        boolean closeHover = inClose(mouseX, mouseY);
        boolean actionHover = inAction(mouseX, mouseY);
        float pulse = NotificationIndicator.pulse(System.currentTimeMillis());
        TextRenderer renderer = MinecraftClient.getInstance().textRenderer;

        RenderUtil.drawRoundRect(ctx, getX(), getY(), getWidth(), getHeight(),
                UiTheme.notificationCardFill(hover), UiTheme.notificationCardBorder(hover, pulse));

        int ix = getX() + NotificationLayout.ICON_X;
        int iy = getY() + NotificationLayout.ICON_Y;
        for (int row = 0; row < UpdateIcon.HEIGHT; row++) {
            int[] runs = UpdateIcon.runs(row);
            for (int r = 0; r < runs.length; r += 2) {
                ctx.fill(ix + runs[r], iy + row, ix + runs[r + 1], iy + row + 1, UiTheme.ACCENT);
            }
        }

        String title = renderer.trimToWidth(
                translate(UpdatePresentation.notificationTitle(current.release().version())),
                NotificationLayout.TITLE_MAX_W);
        ctx.drawTextWithShadow(renderer,
                Text.literal(title).styled(s -> s.withColor(UiTheme.WHITE)),
                getX() + NotificationLayout.TITLE_X, getY() + NotificationLayout.TITLE_Y, UiTheme.WHITE);

        int ax = actionX();
        int ay = actionY();
        int actionText = UiTheme.buttonText(true, actionHover);
        RenderUtil.drawRoundRect(ctx, ax, ay, NotificationLayout.ACTION_W, NotificationLayout.ACTION_H,
                UiTheme.buttonFill(true, actionHover), UiTheme.buttonBorder(true, actionHover));
        if (actionHover) {
            RenderUtil.fillGradientV(ctx, ax + 1, ay + 1, ax + NotificationLayout.ACTION_W - 1,
                    ay + NotificationLayout.ACTION_H / 2, UiTheme.BUTTON_SHEEN, UiTheme.TRANSPARENT);
        }
        ctx.drawCenteredTextWithShadow(renderer,
                Text.literal(translate(UpdatePresentation.notificationAction()))
                        .styled(s -> s.withColor(actionText)),
                ax + NotificationLayout.ACTION_W / 2,
                ay + (NotificationLayout.ACTION_H - 8) / 2,
                actionText);

        int closeColor = closeHover ? UiTheme.ACCENT : UiTheme.MUTED;
        ctx.drawTextWithShadow(renderer,
                Text.literal("×").styled(s -> s.withColor(closeColor)),
                closeX() + 4, getY() + 3, closeColor);
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (!active || !visible || shown == null) return false;
        if (click.button() != 0) return false;
        if (!isMouseOver(click.x(), click.y())) return false;
        UpdateSnapshot current = shown;
        shown = null;
        active = false;
        if (inClose(click.x(), click.y())) {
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
