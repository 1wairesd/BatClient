package com.wairesd.batmine.batclient.core.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Адаптивная геометрия главного окна BatClient: на большом экране макет
 * совпадает с прежним (520×360, колонка 130, кнопки разделов 28 px с шагом 36),
 * на маленьком — панель, колонка и кнопки разделов помещаются в экран, а
 * содержимое вкладок получает меньше видимой высоты.
 */
class BatClientLayoutTest {

    @Test
    void largeScreenMatchesLegacyGeometry() {
        BatClientLayout l = BatClientLayout.fit(1280, 720);
        int x = 1280 / 2 - 520 / 2;
        int y = 720 / 2 - 360 / 2;

        assertEquals(1280, l.screenWidth());
        assertEquals(720, l.screenHeight());
        assertEquals(520, l.width());
        assertEquals(360, l.height());
        assertEquals(130, l.sidebarWidth());
        assertEquals(x, l.x());
        assertEquals(y, l.y());
        assertEquals(x + 520, l.right());
        assertEquals(y + 360, l.bottom());

        // Прежние px()/py()/contentX()/contentW()/contentY()/contentH().
        assertEquals(x + 14, l.left(), "px() + PAD");
        assertEquals(x + 130, l.contentX(), "contentX");
        assertEquals(520 - 130, l.contentW(), "contentW");
        assertEquals(y + 48, l.contentY(), "contentY");
        assertEquals(360 - 48 - 34, l.contentH(), "contentH");
        assertEquals(y + 48, l.headerBottom());
        assertEquals(y + 360 - 34, l.footerTop());
        assertEquals(x + 130 + 14, l.contentLeft(), "cx = contentX + PAD");
        assertEquals(y + 48 + 14, l.contentTop(), "cy = contentY + PAD");
        assertEquals(520 - 130 - 28, l.contentInnerW(), "tw");
        assertEquals(360 - 48 - 34 - 28, l.contentVisibleH(), "visibleH");

        // «Закрыть»: x + W / 2 - 44, y + H - FOOTER_H + (FOOTER_H - 20) / 2.
        assertEquals(x + 520 / 2 - 44, l.centeredX(88));
        assertEquals(y + 360 - 34 + (34 - 20) / 2, l.footerButtonY(20));
        assertEquals(x + 520 - 14 - 40, l.rightInsetX(40), "бейдж версии у правого края");

        // Кнопки разделов: x + 6, y + HEADER_H + i * 36 + 22, ширина 118, высота 28.
        assertEquals(x + 6, l.navX());
        assertEquals(130 - 12, l.navWidth());
        assertEquals(22, l.navTop());
        assertEquals(36, l.navPitch());
        assertEquals(28, l.navHeight());
        assertEquals(y + 48 + 22, l.navY(0));
        assertEquals(y + 48 + 4 * 36 + 22, l.navY(4));

        // Статус Discord: точка x + 12, y + H - FOOTER_H - 18.
        assertEquals(x + 12, l.discordDotX());
        assertEquals(y + 360 - 34 - 18, l.discordDotY());
        assertEquals(130 - 24, l.discordLabelMaxW());

        // Превью биндов: (contentH - PAD * 2 - 30) / 16.
        assertEquals(y + 48 + 14 + 30, l.previewListTop());
        assertEquals(16, l.rowHeight());
        assertEquals((278 - 28 - 30) / 16, l.previewRows());
    }

    @Test
    void legacyCenteringSurvivesOnRoomyScreens() {
        int[][] screens = { { 640, 480 }, { 800, 600 }, { 1280, 720 }, { 1920, 1080 } };
        for (int[] s : screens) {
            String label = s[0] + "x" + s[1];
            BatClientLayout l = BatClientLayout.fit(s[0], s[1]);
            assertEquals(520, l.width(), label);
            assertEquals(360, l.height(), label);
            assertEquals(130, l.sidebarWidth(), label);
            assertEquals(36, l.navPitch(), label);
            assertEquals(s[0] / 2 - 260, l.x(), label);
            assertEquals(s[1] / 2 - 180, l.y(), label);
        }
    }

    @Test
    void smallScreenShrinksPanelAndSidebar() {
        // 480x270 (масштаб 4): панель 464x254, колонка ещё полная (232 / 2 > 130).
        BatClientLayout scale4 = BatClientLayout.fit(480, 270);
        assertEquals(464, scale4.width());
        assertEquals(254, scale4.height());
        assertEquals(8, scale4.x());
        assertEquals(8, scale4.y());
        assertEquals(130, scale4.sidebarWidth());
        assertEquals(334, scale4.contentW());
        assertEquals(306, scale4.contentInnerW());
        assertEquals(172, scale4.contentH());
        assertEquals(144, scale4.contentVisibleH());

        // 426x240: панель 410x224.
        BatClientLayout small = BatClientLayout.fit(426, 240);
        assertEquals(410, small.width());
        assertEquals(224, small.height());
        assertEquals(8, small.x());
        assertEquals(8, small.y());
        assertEquals(130, small.sidebarWidth());
        assertEquals(280, small.contentW());
        assertEquals(142, small.contentH());

        // 320x240: панель 304 шириной, колонка по-прежнему 130 (половина — 152).
        BatClientLayout narrow = BatClientLayout.fit(320, 240);
        assertEquals(304, narrow.width());
        assertEquals(8, narrow.x());
        assertEquals(130, narrow.sidebarWidth());
        assertEquals(174, narrow.contentW());
        assertEquals(146, narrow.contentInnerW());

        // 240x200: колонка ужимается до половины панели (112), чтобы не съесть контент.
        BatClientLayout tiny = BatClientLayout.fit(240, 200);
        assertEquals(224, tiny.width());
        assertEquals(8, tiny.x());
        assertEquals(112, tiny.sidebarWidth());
        assertEquals(112, tiny.contentW());
        assertEquals(84, tiny.contentInnerW());

        // Совсем узкий экран: размеры не уходят в минус.
        BatClientLayout edge = BatClientLayout.fit(16, 240);
        assertEquals(0, edge.width());
        assertEquals(0, edge.sidebarWidth());
        assertEquals(0, edge.contentInnerW());
        assertEquals(0, edge.navWidth());
        BatClientLayout zero = BatClientLayout.fit(0, 0);
        assertEquals(0, zero.width());
        assertEquals(0, zero.height());
        assertEquals(0, zero.contentInnerW());
        assertEquals(0, zero.contentVisibleH());
    }

    @Test
    void navButtonsCompressOnTightHeight() {
        // Большой экран — прежние 22 / 36 / 28.
        BatClientLayout large = BatClientLayout.fit(1920, 1080);
        assertEquals(22, large.navTop());
        assertEquals(36, large.navPitch());
        assertEquals(28, large.navHeight());

        // 480x270: contentH 172 -> шаг 28, высота 20.
        BatClientLayout scale4 = BatClientLayout.fit(480, 270);
        assertEquals(17, scale4.navTop());
        assertEquals(28, scale4.navPitch());
        assertEquals(20, scale4.navHeight());

        // 426x240: contentH 142 -> шаг 23, высота 15.
        BatClientLayout small = BatClientLayout.fit(426, 240);
        assertEquals(14, small.navTop());
        assertEquals(23, small.navPitch());
        assertEquals(15, small.navHeight());

        // 320x180: contentH 82 -> шаг 10, высота 8 (все пять вкладок выше подвала).
        BatClientLayout tiny = BatClientLayout.fit(320, 180);
        assertEquals(14, tiny.navTop());
        assertEquals(10, tiny.navPitch());
        assertEquals(8, tiny.navHeight());

        int[][] screens = { { 1920, 1080 }, { 480, 270 }, { 426, 240 }, { 320, 180 }, { 240, 200 } };
        for (int[] s : screens) {
            String label = s[0] + "x" + s[1];
            BatClientLayout l = BatClientLayout.fit(s[0], s[1]);
            assertTrue(l.navPitch() <= 36, label);
            assertTrue(l.navHeight() >= 8 && l.navHeight() <= 28, label);
            assertTrue(l.navY(0) >= l.headerBottom(), label);
            assertTrue(l.navY(4) + l.navHeight() <= l.footerTop(), "последняя вкладка " + label);
            assertTrue(l.navY(4) + l.navHeight() <= l.discordDotY(), "вкладки не наезжают на статус " + label);
        }
    }

    @Test
    void panelAndWidgetsStayInsideScreenOnSmallScreens() {
        int[][] screens = {
                { 1920, 1080 }, { 1280, 720 }, { 854, 480 }, { 640, 360 },
                { 480, 270 }, { 426, 240 }, { 320, 240 }, { 320, 180 }, { 240, 200 }
        };
        for (int[] s : screens) {
            int sw = s[0];
            int sh = s[1];
            String label = sw + "x" + sh;
            BatClientLayout l = BatClientLayout.fit(sw, sh);

            assertTrue(l.x() >= 0, label);
            assertTrue(l.y() >= 0, label);
            assertTrue(l.right() <= sw, "ширина панели " + label);
            assertTrue(l.bottom() <= sh, "высота панели " + label);
            assertTrue(l.width() <= BatClientLayout.MAX_WIDTH, label);
            assertTrue(l.height() <= BatClientLayout.MAX_HEIGHT, label);
            assertTrue(l.sidebarWidth() <= 130, label);
            assertTrue(l.sidebarWidth() <= l.width() / 2, "колонка не шире половины " + label);

            assertTrue(l.headerBottom() <= l.footerTop(), "шапка выше подвала " + label);
            assertTrue(l.contentInnerW() > 0, "ширина содержимого " + label);
            assertTrue(l.contentVisibleH() > 0, "высота содержимого " + label);

            // Кнопки разделов и статус Discord не выходят из колонки и панели.
            assertTrue(l.navX() >= l.x(), label);
            assertTrue(l.navX() + l.navWidth() <= l.x() + l.sidebarWidth(), label);
            assertTrue(l.discordDotX() + 5 <= l.x() + l.sidebarWidth(), label);
            assertTrue(l.discordDotY() >= l.headerBottom(), label);
            assertTrue(l.discordDotY() + 5 <= l.footerTop(), label);

            // Кнопка «Закрыть» в подвале по центру.
            assertTrue(l.centeredX(88) >= l.x(), label);
            assertTrue(l.centeredX(88) + 88 <= l.right(), label);
            assertTrue(l.footerButtonY(20) >= l.footerTop(), label);
            assertTrue(l.footerButtonY(20) + 20 <= l.bottom(), label);

            // Превью биндов не залезает на подвал.
            assertTrue(l.previewRows() >= 0, label);
            assertTrue(l.previewListTop() >= l.contentTop(), label);
            assertTrue(l.previewListTop() + l.previewRows() * l.rowHeight()
                    <= l.contentTop() + l.contentVisibleH(), label);
            // Полоса прокрутки вкладок (right - 5, contentTop, высота contentVisibleH)
            // остаётся в правом краю содержимого.
            assertTrue(l.right() - 5 >= l.contentLeft(), label);
            assertTrue(l.right() - 2 <= l.right() - 1, label);
            assertTrue(l.contentTop() + l.contentVisibleH() <= l.footerTop(), label);
        }
    }

    @Test
    void previewRowsAdaptToContentHeight() {
        // На большом экране помещается 13 строк (прежняя формула).
        assertEquals(13, BatClientLayout.fit(1280, 720).previewRows());

        // 480x270: видимая высота 144 -> (144 - 30) / 16 = 7 строк.
        BatClientLayout scale4 = BatClientLayout.fit(480, 270);
        assertEquals(144, scale4.contentVisibleH());
        assertEquals(7, scale4.previewRows());
        assertEquals(scale4.contentTop() + 30, scale4.previewListTop());

        // 426x240: видимая высота 114 -> 5 строк.
        assertEquals(5, BatClientLayout.fit(426, 240).previewRows());

        // 320x180: видимая высота 54 -> 1 строка.
        assertEquals(1, BatClientLayout.fit(320, 180).previewRows());

        // 240x200: видимая высота 74 -> 2 строки.
        assertEquals(2, BatClientLayout.fit(240, 200).previewRows());

        // Экран ниже шапки, подвала и отступов: строк нет, отрицательных значений нет.
        BatClientLayout flat = BatClientLayout.fit(500, 100);
        assertEquals(0, flat.contentVisibleH());
        assertEquals(0, flat.previewRows());
    }
}
