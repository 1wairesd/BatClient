package com.wairesd.batmine.batclient.core.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Характеризация прокрутки. Прежний код имел два правила отсечения строк:
 * 26.x пропускал строку, только если она целиком ушла за верх
 * ({@code cy + h <= top}), а 1.21.11 — если она начинается выше верха
 * ({@code cy < top}). Общая реализация принимает правило 1.21.11, и тест это
 * фиксирует: на нулевой прокрутке правила дают один и тот же результат,
 * значит начальный экран не меняется.
 */
class ScrollGeometryTest {

    /** Индексы и y строк, как их посчитал бы прежний цикл buildOptimizationTab. */
    private static List<String> legacyLayout(int[] heights, int top, int scroll, int visibleH,
                                             boolean ruleFrom26) {
        List<String> out = new ArrayList<>();
        int visible = visibleH;
        int cy = top - scroll;
        for (int i = 0; i < heights.length; i++) {
            int h = heights[i];
            if (ruleFrom26 ? (cy + h <= top) : (cy < top)) { cy += h; continue; }
            if (cy >= top + visible) break;
            if (cy + h > top + visible) { cy += h; continue; }
            out.add(i + "@" + cy);
            cy += h;
        }
        return out;
    }

    private static List<String> placed(ScrollGeometry.PlacedRow... rows) {
        List<String> out = new ArrayList<>();
        for (ScrollGeometry.PlacedRow r : rows) out.add(r.index() + "@" + r.y());
        return out;
    }

    private static List<String> layout(int[] heights, int top, int scroll, int visibleH) {
        return placed(ScrollGeometry.layout(heights, top, scroll, visibleH)
                .toArray(ScrollGeometry.PlacedRow[]::new));
    }

    @Test
    @DisplayName("результат = прежнее правило 1.21.11 на всех прокрутках")
    void layoutMatchesLegacyRuleOf121() {
        int[][] cases = {
            { 38, 26, 26, 26, 38 },
            { 24 },
            { 24, 24 },
            { 30, 30, 30, 30, 30, 30, 30, 30, 30 },
            { 38, 38, 38 },
            { 17, 17, 17, 17, 17, 17, 17, 17, 17, 17, 17 },
        };
        int top = 100;
        for (int[] heights : cases) {
            int total = ScrollGeometry.totalHeight(heights);
            for (int visibleH = 0; visibleH <= total + 20; visibleH += 10) {
                for (int scroll = 0; scroll <= total + 5; scroll += 5) {
                    assertEquals(legacyLayout(heights, top, scroll, visibleH, false),
                            layout(heights, top, scroll, visibleH),
                            "heights=" + java.util.Arrays.toString(heights)
                                    + " visible=" + visibleH + " scroll=" + scroll);
                }
            }
        }
    }

    @Test
    @DisplayName("на нулевой прокрутке оба прежних правила совпадают — старт экрана не меняется")
    void layoutAtZeroScrollIsIdenticalForBothLegacyRules() {
        int[][] cases = { { 38, 26, 26 }, { 24 }, { 17, 17, 17, 17, 17 } };
        for (int[] heights : cases) {
            int total = ScrollGeometry.totalHeight(heights);
            for (int visibleH = 10; visibleH <= total + 20; visibleH += 7) {
                assertEquals(legacyLayout(heights, 100, 0, visibleH, true),
                        legacyLayout(heights, 100, 0, visibleH, false),
                        "visible=" + visibleH);
                assertEquals(legacyLayout(heights, 100, 0, visibleH, true),
                        layout(heights, 100, 0, visibleH), "видимая область " + visibleH);
            }
        }
    }

    @Test
    @DisplayName("частично ушедшая наверх строка больше не рисуется поверх шапки (правило 1.21.11)")
    void partiallyScrolledRowIsCutOff() {
        int[] heights = { 38, 26, 26 };
        // При scroll=10 первая строка начинается на y=90: прежний код 26.x рисовал её и дальше,
        // выпуская содержимое в шапку; правило 1.21.11 оставляет только строки, вошедшие целиком.
        assertEquals(List.of("1@128", "2@154"), layout(heights, 100, 10, 100));
        assertEquals(List.of("0@90", "1@128", "2@154"), legacyLayout(heights, 100, 10, 100, true));
        assertFalse(layout(heights, 100, 10, 100).contains("0@90"),
                "строка, начинающаяся выше окна, исключена");
    }

    @Test
    @DisplayName("сумма высот и границы прокрутки совпадают с прежним clamp")
    void scrollBoundsMatchLegacy() {
        int[] heights = { 38, 26, 26, 26, 38, 26, 26, 26, 38 };
        assertEquals(270, ScrollGeometry.totalHeight(heights));

        for (int visibleH = 0; visibleH <= 320; visibleH += 11) {
            int total = ScrollGeometry.totalHeight(heights);
            int max = Math.max(0, total - visibleH);
            for (int scroll = -5; scroll <= total + 20; scroll += 5) {
                // Mth.clamp(scroll, 0, max) == Math.max(0, Math.min(scroll, max)) при max >= 0
                int legacy = scroll < 0 ? 0 : (scroll > max ? max : scroll);
                assertEquals(legacy, ScrollGeometry.clampScroll(scroll, total, visibleH),
                        "scroll=" + scroll + " visible=" + visibleH);
            }
            assertEquals(max, ScrollGeometry.maxScroll(total, visibleH));
        }
        assertEquals(0, ScrollGeometry.totalHeight(new int[0]));
    }

    @Test
    @DisplayName("ползунок: прежние Math.max(16, area * visible / total) и смещение")
    void scrollbarMatchesLegacy() {
        int area = 232, visible = 232, total = 270;
        assertEquals(Math.max(16, area * visible / total), ScrollGeometry.thumb(area, visible, total, 16));
        // превью биндов считает в строках, а не в пикселях
        assertEquals(Math.max(14, 128 * 8 / 13), ScrollGeometry.thumb(128, 8, 13, 14));

        for (int scroll = 0; scroll <= 40; scroll += 3) {
            int thumb = ScrollGeometry.thumb(area, visible, total, 16);
            int maxScroll = total - visible;
            assertEquals(maxScroll == 0 ? 0 : (area - thumb) * scroll / maxScroll,
                    ScrollGeometry.thumbOffset(area, thumb, scroll, maxScroll));
        }
        assertEquals(0, ScrollGeometry.thumbOffset(area, 16, 7, 0));
    }

    @Test
    @DisplayName("смещение ползунка превью совпадает с прежним делением на Math.max(1, total - rows)")
    void previewScrollbarMatchesLegacy() {
        int area = 8 * 16, rows = 8;
        for (int total = rows + 1; total <= 24; total++) {
            int barH = Math.max(14, area * rows / total);
            for (int scroll = 0; scroll <= total - rows; scroll++) {
                int legacy = (area - barH) * scroll / Math.max(1, total - rows);
                assertEquals(legacy, ScrollGeometry.thumbOffset(area, barH, scroll, total - rows),
                        "total=" + total + " scroll=" + scroll);
            }
        }
    }
}
