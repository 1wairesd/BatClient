package com.wairesd.batmine.batclient.core.ui;

import java.util.ArrayList;
import java.util.List;

/**
 * Арифметика прокрутки списков (§11, «состояние экранов»): высота содержимого,
 * границы смещения, размер и положение ползунка, отсечение строк.
 *
 * <p>Формулы взяты из двух копий {@code BatClientScreen.renderOptScrollbar} и
 * {@code renderQuickChatPreview} (ползунок 16px и 14px — это параметр, а не две
 * разные правки) и из цикла {@code buildOptimizationTab}.</p>
 *
 * <p><b>Частично видимые строки.</b> Строка, пересекающая окно прокрутки, остаётся
 * в раскладке со своим фактическим верхним y (он может быть выше {@code top} или
 * выходить за низ окна). Отсечение выполняет вызывающий код — областью отсечения
 * содержимого, — как в обычном списке: верхняя строка не пропадает, пока видна её
 * часть, а недорисованная часть не залезает на шапку и подвал панели.</p>
 */
public final class ScrollGeometry {

    private ScrollGeometry() {}

    /** Строка, попавшая в видимую область: её индекс и верхний y. */
    public record PlacedRow(int index, int y, int height) {}

    public static int totalHeight(int[] heights) {
        int total = 0;
        for (int h : heights) total += h;
        return total;
    }

    /** Максимальное смещение прокрутки в пикселях; не меньше нуля. */
    public static int maxScroll(int totalHeight, int visibleHeight) {
        return Math.max(0, totalHeight - visibleHeight);
    }

    public static int clampScroll(int scroll, int totalHeight, int visibleHeight) {
        int max = maxScroll(totalHeight, visibleHeight);
        return Math.max(0, Math.min(scroll, max));
    }

    /**
     * Длина ползунка. {@code total} должен быть больше {@code visible} — вызывающий
     * код оба раза проверяет это перед отрисовкой (иначе деление на ноль).
     */
    public static int thumb(int area, int visible, int total, int minThumb) {
        return Math.max(minThumb, area * visible / total);
    }

    /** Смещение ползунка внутри области; при нулевом {@code maxScroll} ползунок сверху. */
    public static int thumbOffset(int area, int thumb, int scroll, int maxScroll) {
        return maxScroll == 0 ? 0 : (area - thumb) * scroll / maxScroll;
    }

    /**
     * Строки, пересекающие окно {@code [top, top + visibleHeight)} с учётом
     * прокрутки. Строки, начинающиеся выше окна или выходящие за его низ,
     * возвращаются со своим фактическим верхним y — их видимую часть отсекает
     * вызывающий код. Для {@code visibleHeight <= 0} список пуст.
     */
    public static List<PlacedRow> layout(int[] heights, int top, int scroll, int visibleHeight) {
        List<PlacedRow> placed = new ArrayList<>();
        if (visibleHeight <= 0) return placed;
        int bottom = top + visibleHeight;
        int cy = top - scroll;
        for (int i = 0; i < heights.length; i++) {
            int h = heights[i];
            if (cy >= bottom) break;
            if (cy + h > top) placed.add(new PlacedRow(i, cy, h));
            cy += h;
        }
        return placed;
    }
}
