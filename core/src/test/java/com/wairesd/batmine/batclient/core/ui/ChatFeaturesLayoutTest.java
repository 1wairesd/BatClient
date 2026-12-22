package com.wairesd.batmine.batclient.core.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Адаптивная геометрия экрана «Фичи чата»: на большом экране макет совпадает
 * с прежним (340×356, 10 строк), на маленьком — панель помещается в экран,
 * число строк подстраивается под высоту, лишние доступны прокруткой.
 */
class ChatFeaturesLayoutTest {

    @Test
    void largeScreenMatchesLegacyGeometry() {
        ChatFeaturesLayout l = ChatFeaturesLayout.fit(1280, 720);
        int x = 1280 / 2 - 340 / 2;
        int y = 720 / 2 - 356 / 2;

        assertEquals(1280, l.screenWidth());
        assertEquals(720, l.screenHeight());
        assertEquals(340, l.width());
        assertEquals(356, l.height());
        assertEquals(10, l.visibleRows());
        assertEquals(x, l.x());
        assertEquals(y, l.y());

        // Прежние px()/py()/layout() из ChatFeaturesScreen.
        assertEquals(x + 12, l.contentLeft(), "px() + PAD");
        assertEquals(340 - 24, l.contentInnerWidth(), "W - PAD * 2");
        assertEquals(y + 34, l.headerBottom());
        assertEquals(x + 12, l.titleX());
        assertEquals(y + 12, l.titleY());
        assertEquals(y + 34 + 12, l.listTop(), "py() + HEADER_H + PAD");
        assertEquals(l.listTop(), l.rowY(0));
        assertEquals(l.listTop() + 9 * 26, l.rowY(9));
        assertEquals(26, l.rowHeight());
        assertEquals(20, l.buttonHeight());
        assertEquals(12, l.indent());

        // Вложенная строка (формат, опции пинга): x + 12, w - 12.
        assertEquals(x + 12 + 12, l.rowX(true));
        assertEquals(340 - 24 - 12, l.rowWidth(true));
        assertEquals(x + 12, l.rowX(false));
        assertEquals(340 - 24, l.rowWidth(false));

        // Подвал и «Закрыть».
        assertEquals(y + 356 - 32, l.footerTop());
        assertEquals(x + 340 / 2 - 84 / 2, l.closeX());
        assertEquals(l.footerTop() + 6, l.closeY());
        assertEquals(84, l.closeWidth());

        // Вся 10-я строка выше подвала: y + 46 + 9*26 + 20 = y + 300 < y + 324.
        assertEquals(l.footerTop() - l.listTop(), 10 * 26 + 18);
        assertTrue(l.rowY(9) + l.buttonHeight() <= l.footerTop());

        assertEquals(x + 340 - 12 - 2, l.scrollbarX());
        assertEquals(l.listTop(), l.scrollbarTop());
        assertEquals(10 * 26 - 6, l.scrollbarHeight());
    }

    @Test
    void legacyCenteringSurvivesOnRoomyScreens() {
        int[][] screens = { { 640, 480 }, { 800, 600 }, { 1280, 720 }, { 1920, 1080 } };
        for (int[] s : screens) {
            ChatFeaturesLayout l = ChatFeaturesLayout.fit(s[0], s[1]);
            String label = s[0] + "x" + s[1];
            assertEquals(340, l.width(), label);
            assertEquals(356, l.height(), label);
            assertEquals(10, l.visibleRows(), label);
            assertEquals(s[0] / 2 - 170, l.x(), label);
            assertEquals(s[1] / 2 - 178, l.y(), label);
        }
    }

    @Test
    void narrowScreenShrinksPanelWidth() {
        ChatFeaturesLayout narrow = ChatFeaturesLayout.fit(320, 240);
        assertEquals(304, narrow.width());
        assertEquals(8, narrow.x());
        assertEquals(280, narrow.contentInnerWidth());
        assertEquals(280, narrow.rowWidth(false));
        assertEquals(268, narrow.rowWidth(true));

        ChatFeaturesLayout tiny = ChatFeaturesLayout.fit(240, 200);
        assertEquals(224, tiny.width());
        assertEquals(8, tiny.x());
        assertEquals(200, tiny.contentInnerWidth());

        // Совсем узкий экран: ширина не уходит в минус.
        assertEquals(0, ChatFeaturesLayout.fit(16, 240).width());
        assertEquals(0, ChatFeaturesLayout.fit(0, 0).width(), "нулевой экран не должен падать");
        assertEquals(0, ChatFeaturesLayout.fit(0, 0).contentInnerWidth());
    }

    @Test
    void visibleRowsAdaptToHeight() {
        // 640x360 (масштаб 3): (360 - 16 - 96) / 26 = 9 строк, высота 330.
        ChatFeaturesLayout scale3 = ChatFeaturesLayout.fit(640, 360);
        assertEquals(9, scale3.visibleRows());
        assertEquals(330, scale3.height());

        // 480x270 (масштаб 4): 6 строк, высота 252.
        ChatFeaturesLayout scale4 = ChatFeaturesLayout.fit(480, 270);
        assertEquals(6, scale4.visibleRows());
        assertEquals(252, scale4.height());

        ChatFeaturesLayout small = ChatFeaturesLayout.fit(426, 240);
        assertEquals(4, small.visibleRows());
        assertEquals(200, small.height());

        ChatFeaturesLayout tall = ChatFeaturesLayout.fit(1920, 1080);
        assertEquals(10, tall.visibleRows(), "больше десяти строк не показываем");
        assertEquals(356, tall.height());

        // Граница: 16 + 96 + 5*26 = 242 — ещё пять строк, 241 — уже четыре.
        assertEquals(5, ChatFeaturesLayout.fit(500, 242).visibleRows());
        assertEquals(4, ChatFeaturesLayout.fit(500, 241).visibleRows());
        assertEquals(1, ChatFeaturesLayout.fit(500, 100).visibleRows(), "минимум одна строка");
        assertEquals(122, ChatFeaturesLayout.fit(500, 100).height());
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
            ChatFeaturesLayout l = ChatFeaturesLayout.fit(sw, sh);

            assertTrue(l.x() >= 0, label);
            assertTrue(l.y() >= 0, label);
            assertTrue(l.x() + l.width() <= sw, "ширина панели " + label);
            assertTrue(l.y() + l.height() <= sh, "высота панели " + label);
            assertTrue(l.visibleRows() >= 1 && l.visibleRows() <= ChatFeaturesLayout.MAX_ROWS, label);
            assertTrue(l.width() <= ChatFeaturesLayout.MAX_WIDTH, label);

            assertTrue(l.contentInnerWidth() > 0, "ширина содержимого " + label);
            assertEquals(l.contentLeft(), l.rowX(false), label);
            assertTrue(l.rowX(true) + l.rowWidth(true) <= l.contentLeft() + l.contentInnerWidth(), label);
            assertTrue(l.listTop() < l.footerTop(), label);

            // Последняя видимая строка не залезает на разделитель подвала.
            int lastRow = l.visibleRows() - 1;
            assertTrue(l.rowY(lastRow) + l.buttonHeight() <= l.footerTop(), label);
            // Полоса прокрутки не выходит за панель и лежит правее содержимого.
            assertTrue(l.scrollbarX() >= l.contentLeft(), label);
            assertTrue(l.scrollbarX() + 2 <= l.contentLeft() + l.contentInnerWidth(), label);
            assertTrue(l.scrollbarTop() + l.scrollbarHeight() <= l.footerTop(), label);

            assertTrue(l.closeX() >= l.x(), label);
            assertTrue(l.closeX() + l.closeWidth() <= l.x() + l.width(), label);
            assertTrue(l.closeY() >= l.footerTop(), label);
            assertTrue(l.closeY() + l.buttonHeight() <= l.y() + l.height(), label);
        }
    }

    @Test
    void scrollWindowClampsToRows() {
        ChatFeaturesLayout scale4 = ChatFeaturesLayout.fit(480, 270);
        // Все 10 строк при 6 видимых: смещение 0..4.
        assertEquals(6, scale4.visibleRows());
        assertEquals(4, scale4.maxScroll(10));
        assertEquals(0, scale4.maxScroll(5), "когда строк меньше окна, прокрутки нет");
        assertEquals(4, scale4.clampScroll(9, 10));
        assertEquals(0, scale4.clampScroll(-3, 10));
        assertEquals(0, scale4.clampScroll(2, 5));

        assertEquals(6, scale4.windowEnd(0, 10));
        assertEquals(10, scale4.windowEnd(4, 10));
        assertEquals(7, scale4.windowEnd(3, 7));
        assertEquals(0, scale4.windowEnd(0, 0));

        ChatFeaturesLayout large = ChatFeaturesLayout.fit(1920, 1080);
        assertEquals(0, large.maxScroll(10), "на большом экране видны все десять строк");
        assertEquals(10, large.windowEnd(0, 10));
    }
}
