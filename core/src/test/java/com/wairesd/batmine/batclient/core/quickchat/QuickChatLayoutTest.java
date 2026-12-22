package com.wairesd.batmine.batclient.core.quickchat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Адаптивная геометрия редактора биндов: на большом экране макет совпадает с
 * прежним (500×425, 8 строк), на маленьком — панель целиком помещается в экран,
 * число строк подстраивается под высоту.
 */
class QuickChatLayoutTest {

    @Test
    void largeScreenMatchesLegacyGeometry() {
        QuickChatLayout l = QuickChatLayout.fit(1280, 720);
        int x = 1280 / 2 - 500 / 2;
        int y = 720 / 2 - 425 / 2;

        assertEquals(1280, l.screenWidth());
        assertEquals(720, l.screenHeight());
        assertEquals(500, l.width());
        assertEquals(425, l.height());
        assertEquals(8, l.visibleRows());
        assertEquals(x, l.x());
        assertEquals(y, l.y());

        // Шапка и строка поиска.
        assertEquals(x + 16, l.titleX());
        assertEquals(y + 12, l.titleY());
        assertEquals(y + 26, l.subtitleY());
        assertEquals(500 - 32, l.headerTextWidth());
        assertEquals(x + 12, l.contentLeft());
        assertEquals(x + 488, l.contentRight());
        assertEquals(y + 44, l.headerBottom());
        assertEquals(x + 12 + 16, l.searchX());
        assertEquals(y + 44 + 1 + (28 - 18) / 2, l.searchY());
        assertEquals(460, l.searchWidth());
        assertEquals(18, l.searchFieldHeight());
        assertEquals(y + 44 + 1 + 3, l.searchBoxTop());
        assertEquals(y + 44 + 1 + 28 - 3, l.searchBoxBottom());
        assertEquals(x + 12 + 3, l.searchIconX());
        assertEquals(y + 44 + 1 + (28 - 8) / 2, l.searchIconY());

        // Список и строка.
        assertEquals(y + 85, l.listTop());
        assertEquals(256, l.listAreaHeight());
        assertEquals(y + 353, l.footerTop());
        assertEquals(l.footerTop() + 72, l.y() + l.height());
        assertEquals(l.listTop(), l.rowY(0));
        assertEquals(l.listTop() + 7 * 32, l.rowY(7));
        assertEquals(l.listTop() + 6, l.rowWidgetY(0));
        assertEquals(l.listTop() + 32 - 2, l.rowBackgroundBottom(0));

        assertEquals(x + 12, l.keyX());
        assertEquals(64, l.keyWidth());
        assertEquals(x + 12 + 64 + 4, l.fieldX());
        assertEquals(356, l.fieldWidth());
        assertEquals(l.fieldX() + 356 + 4, l.repX());
        assertEquals(22, l.repWidth());
        assertEquals(l.repX() + 22 + 4, l.delX());
        assertEquals(22, l.delWidth());
        assertEquals(l.contentRight(), l.delX() + l.delWidth());
        assertEquals(20, l.buttonHeight());

        // Подвал.
        assertEquals(130, l.addButtonWidth());
        assertEquals(20, l.scrollButtonWidth());
        assertEquals(108, l.saveButtonWidth());
        assertEquals(x + 500 - 12 - 44, l.scrollUpX());
        assertEquals(x + 500 - 12 - 22, l.scrollDownX());
        assertEquals(l.footerTop() + 22, l.intervalRowY());
        assertEquals(x + 12 + 150, l.intervalMinusX());
        assertEquals(x + 12 + 212, l.intervalPlusX());
        assertEquals(x + 12 + 192, l.intervalValueX());
        assertEquals(x + 12 + 236, l.intervalRateX());
        assertEquals(x + 250 - 54, l.saveX());
        assertEquals(l.footerTop() + 46, l.saveY());
    }

    @Test
    void legacyCenteringSurvivesOnAnyRoomyScreen() {
        int[][] screens = { { 640, 480 }, { 800, 600 }, { 1280, 720 }, { 1920, 1080 } };
        for (int[] s : screens) {
            QuickChatLayout l = QuickChatLayout.fit(s[0], s[1]);
            assertEquals(500, l.width(), s[0] + "x" + s[1]);
            assertEquals(425, l.height(), s[0] + "x" + s[1]);
            assertEquals(8, l.visibleRows(), s[0] + "x" + s[1]);
            // Прежние px()/py(): screenW / 2 - W / 2 и screenH / 2 - totalH / 2.
            assertEquals(s[0] / 2 - 500 / 2, l.x(), s[0] + "x" + s[1]);
            assertEquals(s[1] / 2 - 425 / 2, l.y(), s[0] + "x" + s[1]);
        }
    }

    @Test
    void narrowScreenShrinksPanelWidth() {
        QuickChatLayout l = QuickChatLayout.fit(480, 270);
        assertEquals(464, l.width());
        assertEquals(8, l.x());
        assertEquals(320, l.fieldWidth());
        assertEquals(l.contentRight(), l.delX() + l.delWidth());

        QuickChatLayout smaller = QuickChatLayout.fit(320, 240);
        assertEquals(304, smaller.width());
        assertEquals(8, smaller.x());
        assertEquals(160, smaller.fieldWidth());
        assertEquals(smaller.contentRight(), smaller.delX() + smaller.delWidth());

        assertEquals(0, QuickChatLayout.fit(16, 240).width());
        assertEquals(0, QuickChatLayout.fit(0, 0).width(), "нулевой экран не должен падать");
    }

    @Test
    void visibleRowsAdaptToHeight() {
        QuickChatLayout scale3 = QuickChatLayout.fit(640, 360);
        assertEquals(5, scale3.visibleRows());
        assertEquals(329, scale3.height());

        QuickChatLayout scale4 = QuickChatLayout.fit(480, 270);
        assertEquals(2, scale4.visibleRows());
        assertEquals(233, scale4.height());

        QuickChatLayout small = QuickChatLayout.fit(426, 240);
        assertEquals(1, small.visibleRows());
        assertEquals(201, small.height());

        QuickChatLayout tall = QuickChatLayout.fit(1920, 1080);
        assertEquals(8, tall.visibleRows(), "больше восьми строк не показываем");
        assertEquals(425, tall.height());

        // Граница: 16 + 169 + 5*32 = 345 — ещё пять строк, 344 — уже четыре.
        assertEquals(5, QuickChatLayout.fit(500, 345).visibleRows());
        assertEquals(4, QuickChatLayout.fit(500, 344).visibleRows());
        assertEquals(1, QuickChatLayout.fit(500, 100).visibleRows(), "минимум одна строка");
    }

    @Test
    void panelAndWidgetsStayInsideScreenOnSmallScreens() {
        int[][] screens = {
                { 1920, 1080 }, { 1280, 720 }, { 854, 480 }, { 640, 360 },
                { 480, 270 }, { 426, 240 }, { 320, 240 }, { 280, 220 },
                { 240, 200 }
        };
        for (int[] s : screens) {
            int sw = s[0];
            int sh = s[1];
            String label = sw + "x" + sh;
            QuickChatLayout l = QuickChatLayout.fit(sw, sh);

            assertTrue(l.x() >= 0, label);
            assertTrue(l.y() >= 0, label);
            assertTrue(l.x() + l.width() <= sw, "ширина панели " + label);
            if (sh >= 240) {
                assertTrue(l.y() + l.height() <= sh, "высота панели " + label);
            }
            assertTrue(l.visibleRows() >= 1 && l.visibleRows() <= QuickChatLayout.MAX_ROWS, label);
            assertTrue(l.width() <= QuickChatLayout.MAX_WIDTH, label);

            assertTrue(l.searchWidth() > 0, "поле поиска " + label);
            assertTrue(l.fieldWidth() > 0, "поле команды " + label);
            assertEquals(l.contentLeft(), l.keyX(), label);
            assertEquals(l.contentRight(), l.delX() + l.delWidth(), label);
            assertTrue(l.repX() >= l.fieldX() + l.fieldWidth(), label);
            assertTrue(l.delX() >= l.repX() + l.repWidth(), label);
            assertTrue(l.listTop() < l.footerTop(), label);
            assertEquals(l.footerTop() + 72, l.y() + l.height(), label);

            assertTrue(l.scrollUpX() < l.scrollDownX(), label);
            assertTrue(l.scrollDownX() + l.scrollButtonWidth() <= l.contentRight(), label);
            assertTrue(l.intervalMinusX() >= l.contentLeft(), label);
            assertTrue(l.intervalMinusX() < l.intervalValueX(), label);
            assertTrue(l.intervalValueX() < l.intervalPlusX(), label);
            assertTrue(l.intervalPlusX() + l.scrollButtonWidth() <= l.intervalRateX(), label);
            assertTrue(l.saveX() >= l.x(), label);
            assertTrue(l.saveX() + l.saveButtonWidth() <= l.x() + l.width(), label);
        }
    }

    @Test
    void intervalBlockShiftsLeftWhenNarrow() {
        QuickChatLayout wide = QuickChatLayout.fit(640, 360);
        assertEquals(wide.contentLeft() + 150, wide.intervalMinusX());
        assertEquals(wide.contentLeft() + 212, wide.intervalPlusX());
        assertEquals(wide.contentLeft() + 192, wide.intervalValueX());
        assertEquals(wide.contentLeft() + 236, wide.intervalRateX());
        assertTrue(wide.intervalRateX() + 64 <= wide.contentRight());

        // 320x240: панель 304, не хватает 20px — блок сдвинут на 20 влево.
        QuickChatLayout narrow = QuickChatLayout.fit(320, 240);
        assertEquals(304, narrow.width());
        assertEquals(narrow.contentLeft() + 130, narrow.intervalMinusX());
        assertEquals(narrow.contentLeft() + 192, narrow.intervalPlusX());
        assertEquals(narrow.contentLeft() + 172, narrow.intervalValueX());
        assertEquals(narrow.contentLeft() + 216, narrow.intervalRateX());
        assertTrue(narrow.intervalRateX() + 64 <= narrow.contentRight());
        assertTrue(narrow.intervalMinusX() > narrow.contentLeft(), "подпись слева не перекрывается");

        // Совсем узкая панель: сдвиг ограничен, чтобы не налезть на «Интервал спама:».
        QuickChatLayout tiny = QuickChatLayout.fit(180, 240);
        assertEquals(164, tiny.width());
        assertEquals(tiny.contentLeft() + 150 - 44, tiny.intervalMinusX());
    }
}
