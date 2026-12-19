package com.wairesd.batmine.batclient.core.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Характеризация прокрутки: раскладка строк с учётом прокрутки, границы
 * смещения и ползунок. Частично видимые строки не выбрасываются, а остаются в
 * раскладке со своим фактическим y — отсечение по границам области контента
 * делает экран, поэтому верхняя строка не пропадает, пока видна её часть.
 */
class ScrollGeometryTest {

    private static List<String> placed(ScrollGeometry.PlacedRow... rows) {
        List<String> out = new java.util.ArrayList<>();
        for (ScrollGeometry.PlacedRow r : rows) out.add(r.index() + "@" + r.y());
        return out;
    }

    private static List<String> layout(int[] heights, int top, int scroll, int visibleH) {
        return placed(ScrollGeometry.layout(heights, top, scroll, visibleH)
                .toArray(ScrollGeometry.PlacedRow[]::new));
    }

    @Test
    @DisplayName("на нулевой прокрутке строки, попавшие в окно, идут от его верха")
    void layoutAtZeroScrollStartsFromTop() {
        int[] heights = { 38, 26, 26 };
        assertEquals(List.of("0@100", "1@138", "2@164"), layout(heights, 100, 0, 100));
    }

    @Test
    @DisplayName("частично ушедшая наверх строка остаётся в раскладке со своим y")
    void layoutKeepsPartiallyScrolledRowAtTop() {
        int[] heights = { 38, 26, 26 };
        // scroll=10: первая строка начинается на y=90 и пересекает окно [100, 200),
        // поэтому остаётся в раскладке — экран сам отсечёт её верхнюю часть.
        assertEquals(List.of("0@90", "1@128", "2@154"), layout(heights, 100, 10, 100));
        // Пока окно [100, 128) пересекает только первая строка, она не исчезает.
        assertEquals(List.of("0@90"), layout(heights, 100, 10, 28));
    }

    @Test
    @DisplayName("строка, выходящая за низ окна, тоже остаётся частично видимой")
    void layoutKeepsPartiallyVisibleRowAtBottom() {
        int[] heights = { 38, 26, 26 };
        // окно [100, 170): вторая строка [138, 164) видна целиком,
        // третья [164, 190) пересекает низ окна и не выбрасывается.
        assertEquals(List.of("0@100", "1@138", "2@164"), layout(heights, 100, 0, 70));
        // окно [100, 150): третья строка начинается на 164 — за окном.
        assertEquals(List.of("0@100", "1@138"), layout(heights, 100, 0, 50));
    }

    @Test
    @DisplayName("строки целиком вне окна пропускаются, пустое окно даёт пустой список")
    void layoutSkipsRowsOutsideViewport() {
        int[] heights = { 38, 26, 26 };
        // scroll=70: строки 0 и 1 целиком выше top=100 (30..68 и 68..94),
        // строка 2 начинается на 94 и пересекает окно.
        assertEquals(List.of("2@94"), layout(heights, 100, 70, 50));
        // Строка, вплотную прижатая к top снизу/сверху, не считается видимой.
        assertEquals(List.of("1@100"), layout(new int[] { 26, 26 }, 100, 26, 50));
        // Вся прокрутка ушла за верх — пусто.
        assertEquals(List.of(), layout(heights, 100, 200, 50));
        assertEquals(List.of(), layout(heights, 100, 0, 0));
        assertEquals(List.of(), layout(heights, 100, 0, -5));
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
