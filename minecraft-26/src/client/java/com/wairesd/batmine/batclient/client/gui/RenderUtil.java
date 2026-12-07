package com.wairesd.batmine.batclient.client.gui;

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
}
