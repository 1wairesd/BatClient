package com.wairesd.batmine.batclient.client.gui;

import com.wairesd.batmine.batclient.core.ui.NotificationIndicator;
import com.wairesd.batmine.batclient.core.ui.UiTheme;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Общие утилиты рендера — используются из GUI и chat-пакета.
 */
public final class RenderUtil {

    private RenderUtil() {}

    /** Прямоугольник со скруглёнными углами (radius≈2) и рамкой. */
    public static void drawRoundRect(GuiGraphicsExtractor ctx,
                                     int x, int y, int w, int h,
                                     int fill, int border) {
        ctx.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
        ctx.fill(x,         y + 1,     x + 1,     y + h - 1, border);
        ctx.fill(x + w - 1, y + 1,     x + w,     y + h - 1, border);
        ctx.fill(x + 1,     y,         x + w - 1, y + 1,     border);
        ctx.fill(x + 1,     y + h - 1, x + w - 1, y + h,     border);
        // corners
        ctx.fill(x,     y,         x + 2, y + 2,     fill);
        ctx.fill(x+w-2, y,         x + w, y + 2,     fill);
        ctx.fill(x,     y + h - 2, x + 2, y + h,     fill);
        ctx.fill(x+w-2, y + h - 2, x + w, y + h,     fill);
    }

    /** Вертикальный градиент. */
    public static void fillGradientV(GuiGraphicsExtractor ctx,
                                     int x1, int y1, int x2, int y2,
                                     int colorTop, int colorBot) {
        ctx.fillGradient(x1, y1, x2, y2, colorTop, colorBot);
    }

    /** Бейдж «доступно обновление»: пульсирующий ореол, тёмная подложка и красная точка по центру. */
    public static void drawUpdateBadge(GuiGraphicsExtractor ctx, int centerX, int centerY, long nowMs) {
        float pulse = NotificationIndicator.pulse(nowMs);
        int hx = centerX - NotificationIndicator.HALO_SIZE / 2;
        int hy = centerY - NotificationIndicator.HALO_SIZE / 2;
        int halo = UiTheme.notificationHalo(pulse);
        for (int y = 0; y < NotificationIndicator.HALO_SIZE; y++) {
            int[] runs = NotificationIndicator.haloRuns(y);
            for (int r = 0; r < runs.length; r += 2) {
                ctx.fill(hx + runs[r], hy + y, hx + runs[r + 1], hy + y + 1, halo);
            }
        }
        int bx = centerX - NotificationIndicator.BACKDROP_SIZE / 2;
        int by = centerY - NotificationIndicator.BACKDROP_SIZE / 2;
        for (int y = 0; y < NotificationIndicator.BACKDROP_SIZE; y++) {
            int[] runs = NotificationIndicator.backdropRuns(y);
            for (int r = 0; r < runs.length; r += 2) {
                ctx.fill(bx + runs[r], by + y, bx + runs[r + 1], by + y + 1, UiTheme.PANEL);
            }
        }
        int dx = centerX - NotificationIndicator.DOT_SIZE / 2;
        int dy = centerY - NotificationIndicator.DOT_SIZE / 2;
        for (int y = 0; y < NotificationIndicator.DOT_SIZE; y++) {
            int[] runs = NotificationIndicator.dotRuns(y);
            for (int r = 0; r < runs.length; r += 2) {
                ctx.fill(dx + runs[r], dy + y, dx + runs[r + 1], dy + y + 1, UiTheme.ACCENT);
            }
        }
    }
}
