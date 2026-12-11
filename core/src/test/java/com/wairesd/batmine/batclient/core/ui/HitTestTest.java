package com.wairesd.batmine.batclient.core.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Характеризация попадания курсора: прежние инлайновые условия
 * {@code ChatSettingsScreen} (список окон, вкладки, фильтры, зона «×») и
 * {@code BatClientScreen} (полоса превью биндов) воспроизведены дословно,
 * включая разницу границ.
 */
class HitTestTest {

    private static final int LIST_W = 130, ROW_H = 18, PAD = 10;

    /** Прежнее условие строки списка окон. */
    private static boolean legacyWindowRow(double mx, double my, int x, int rowY) {
        return mx >= x + 2 && mx < x + LIST_W - 2 && my >= rowY && my < rowY + ROW_H;
    }

    /** Прежнее условие строки вкладок/фильтров (dx, dw). */
    private static boolean legacyDetailRow(double mx, double my, int dx, int dw, int rowY) {
        return mx >= dx && mx < dx + dw && my >= rowY && my < rowY + ROW_H;
    }

    /** Прежнее условие зоны удаления «×» внутри уже выбранной строки. */
    private static boolean legacyDelete(double mx, double my, int dX, int rowY) {
        return mx >= dX && mx < dX + 10 && my >= rowY && my < rowY + ROW_H;
    }

    /** Прежнее условие полосы превью биндов: правый край включается. */
    private static boolean legacyPreviewBand(double mx, double my, int cx, int contentW, int rowY, int rowH) {
        return mx >= cx + PAD && mx <= cx + contentW - PAD && my >= rowY && my < rowY + rowH;
    }

    @Test
    @DisplayName("строка списка окон: inRect(x+2, rowY, LIST_W-4, ROW_H) = прежняя граница")
    void windowRowMatchesLegacy() {
        int x = 485;
        for (int rowY = 100; rowY <= 120; rowY++) {
            for (int mx = x - 3; mx <= x + LIST_W + 3; mx++) {
                for (int my = rowY - 2; my <= rowY + ROW_H + 1; my++) {
                    assertEquals(legacyWindowRow(mx, my, x, rowY),
                            HitTest.inRect(mx, my, x + 2, rowY, LIST_W - 4, ROW_H),
                            "мышь " + mx + "/" + my + " строка " + rowY);
                }
            }
        }
    }

    @Test
    @DisplayName("строки деталей и зона удаления совпадают с прежними условиями")
    void detailRowsAndDeleteZoneMatchLegacy() {
        int dx = 625, dw = 220;
        for (int rowY = 140; rowY <= 150; rowY++) {
            int dX = dx + dw - 12;
            for (int mx = dx - 2; mx <= dx + dw + 2; mx++) {
                for (int my = rowY - 1; my <= rowY + ROW_H; my++) {
                    assertEquals(legacyDetailRow(mx, my, dx, dw, rowY),
                            HitTest.inRect(mx, my, dx, rowY, dw, ROW_H), "детали " + mx + "/" + my);
                    assertEquals(legacyDelete(mx, my, dX, rowY),
                            HitTest.inRect(mx, my, dX, rowY, 10, ROW_H), "удаление " + mx + "/" + my);
                }
            }
        }
    }

    @Test
    @DisplayName("полоса превью биндов включает правый край — прежняя граница сохранена")
    void previewBandKeepsInclusiveRightEdge() {
        int cx = 615, contentW = 390, rowH = 16;   // ROW_H в BatClientScreen — 16, не 18
        for (int mx = cx + PAD - 2; mx <= cx + contentW - PAD + 2; mx++) {
            for (int my = 100; my <= 100 + rowH; my++) {
                assertEquals(legacyPreviewBand(mx, my, cx, contentW, 100, rowH),
                        HitTest.betweenInclusive(mx, cx + PAD, cx + contentW - PAD)
                                && HitTest.between(my, 100, 100 + rowH),
                        "мышь " + mx + "/" + my);
            }
        }
        // ровно на правом краю прежний код считал наведение истинным
        assertEquals(true, HitTest.betweenInclusive(cx + contentW - PAD, cx + PAD, cx + contentW - PAD));
        assertEquals(false, HitTest.between(cx + contentW - PAD, cx + PAD, cx + contentW - PAD));
    }

    @Test
    @DisplayName("clamp индекса совпадает с прежними Math.min/Math.max в ChatSettingsScreen")
    void selectionClampMatchesLegacy() {
        for (int size = 1; size <= 6; size++) {
            for (int index = -2; index <= 8; index++) {
                // curWindow()/curTab(): Math.min(sel, size - 1) при непустом списке
                assertEquals(Math.min(index, size - 1), ListSelection.clamp(index, size),
                        "индекс " + index + " размер " + size);
            }
        }
        // после удаления: Math.min(sel, Math.max(0, size - 1)) — в том числе пустого списка
        for (int size = 0; size <= 6; size++) {
            for (int index = -2; index <= 8; index++) {
                assertEquals(Math.min(index, Math.max(0, size - 1)), ListSelection.clamp(index, size),
                        "после удаления индекс " + index + " размер " + size);
            }
        }
    }
}
