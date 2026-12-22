package com.wairesd.batmine.batclient.core.chat;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Подгонка чат-окон под размер экрана: прижатие позиции и размера к границам
 * экрана, ограничения жестов и раскладка полосы вкладок в шапке.
 */
class ChatGeometryScreenFitTest {

    // ── place(): окно, которое помещается, не меняется ────────────────────────

    @Test
    void windowInsideScreenIsPlacedUntouched() {
        ChatWindow win = new ChatWindow("w", 10, 40, 320, 90);
        ChatGeometry.Placement p = ChatGeometry.place(win, 640, 360);

        assertEquals(10, p.x());
        assertEquals(40, p.y());
        assertEquals(320, p.width());
        assertEquals(90, p.height());
        assertEquals(1.0, p.scale());
        assertEquals(360 - 40, p.bottom(360));
        assertEquals(320 - ChatGeometry.SIDE_PAD, p.textWidth());
        // Сохранённые значения окна подгонка не трогает.
        assertEquals(10, win.x);
        assertEquals(40, win.y);
        assertEquals(320, win.width);
        assertEquals(90, win.height);
    }

    @Test
    void placementGeometryMatchesRawGeometryWhenWindowFits() {
        ChatWindow win = new ChatWindow("w", 10, 40, 320, 90);
        win.scale = 1.5;
        ChatGeometry.Placement p = ChatGeometry.place(win, 640, 360);

        assertArrayEquals(ChatGeometry.titleBar(360, win, ChatGeometry.HEADER_HEIGHT),
                p.titleBar(360, ChatGeometry.HEADER_HEIGHT));
        assertArrayEquals(ChatGeometry.content(360, win), p.content(360));
        assertEquals(ChatGeometry.textWidth(win), p.textWidth());
    }

    @Test
    void invalidScaleIsTreatedAsOne() {
        ChatWindow win = new ChatWindow("w", 10, 40, 320, 90);
        win.scale = 0.0;

        ChatGeometry.Placement p = ChatGeometry.place(win, 640, 360);

        assertEquals(1.0, p.scale());
        assertEquals(ChatGeometry.textWidth(320, 1.0), p.textWidth());
    }

    // ── Горизонталь: прижатие и обратимое сжатие ──────────────────────────────

    @Test
    void negativeXAndOverflowingRightEdgeAreClamped() {
        ChatWindow left = new ChatWindow("w", -50, 40, 320, 90);
        assertEquals(0, ChatGeometry.place(left, 640, 360).x());

        ChatWindow right = new ChatWindow("w", 500, 40, 320, 90);
        ChatGeometry.Placement p = ChatGeometry.place(right, 640, 360);
        assertEquals(320, p.x(), "окно сдвигается влево, чтобы правый край совпал с экраном");
        assertEquals(320, p.width());
    }

    @Test
    void widthIsShrunkForNarrowScreenWithoutRewritingConfig() {
        ChatWindow win = new ChatWindow("w", 100, 40, 320, 90);

        ChatGeometry.Placement narrow = ChatGeometry.place(win, 200, 360);
        assertEquals(200, narrow.width());
        assertEquals(0, narrow.x());
        assertEquals(320, win.width, "желаемая ширина в конфиге не меняется");
        assertEquals(100, win.x);

        ChatGeometry.Placement wide = ChatGeometry.place(win, 640, 360);
        assertEquals(320, wide.width(), "после увеличения экрана окно возвращает ширину");
        assertEquals(100, wide.x());
    }

    @Test
    void tooSmallDimensionsAreRaisedToMinimum() {
        ChatWindow win = new ChatWindow("w", 0, 40, 20, 10);
        ChatGeometry.Placement p = ChatGeometry.place(win, 640, 360);
        assertEquals(ChatGeometry.MIN_WIDTH, p.width());
        assertEquals(ChatGeometry.MIN_HEIGHT, p.height());
    }

    @Test
    void textWidthFollowsEffectiveWidth() {
        ChatWindow win = new ChatWindow("w", 0, 40, 320, 90);
        ChatGeometry.Placement narrow = ChatGeometry.place(win, 160, 360);
        assertEquals(ChatGeometry.textWidth(160, 1.0), narrow.textWidth());
        assertTrue(narrow.textWidth() < ChatGeometry.textWidth(win));
    }

    // ── Вертикаль: шапка и минимальная область сообщений остаются на экране ──

    @Test
    void windowCannotBeDraggedBelowBottomOrAboveTop() {
        int screenH = 360;
        ChatWindow win = new ChatWindow("w", 4, -50, 320, 90);
        assertEquals(0, ChatGeometry.place(win, 640, screenH).y(), "ниже нуля окно не уходит");

        win.y = 500;
        ChatGeometry.Placement high = ChatGeometry.place(win, 640, screenH);
        assertEquals(0, high.headerTop(screenH, ChatGeometry.HEADER_HEIGHT),
                "шапка упирается в верхнюю границу экрана");
        assertEquals(ChatGeometry.MIN_HEIGHT, high.height());

        win.y = 0;
        win.height = 1000;
        ChatGeometry.Placement tall = ChatGeometry.place(win, 640, screenH);
        assertEquals(0, tall.headerTop(screenH, ChatGeometry.HEADER_HEIGHT));
        assertEquals(screenH - ChatGeometry.HEADER_HEIGHT - 1, tall.height(),
                "высота вписывается в экран за вычетом шапки");
    }

    @Test
    void scaleConvertsMinimumHeightToPixels() {
        ChatWindow win = new ChatWindow("w", 4, 500, 320, 30);
        win.scale = 2.0;
        ChatGeometry.Placement p = ChatGeometry.place(win, 640, 360);

        // 30 единиц высоты при scale=2 занимают 60px, шапка (13px) остаётся на экране.
        assertEquals(0, p.headerTop(360, ChatGeometry.HEADER_HEIGHT));
        assertEquals(60, (int) (p.height() * p.scale()));
        assertEquals(360 - ChatGeometry.HEADER_HEIGHT - 1 - 60, p.y());
    }

    // ── Жесты: перетаскивание и ресайз не выпускают окно за экран ─────────────

    @Test
    void dragClampsWindowToScreenEdges() {
        int screenW = 640, screenH = 360;
        ChatWindow win = new ChatWindow("w", 100, 100, 320, 90);
        ChatInteraction it = new ChatInteraction();
        int grabX = 110, grabY = 162; // внутри шапки
        ChatGeometry.Placement start = ChatGeometry.place(win, screenW, screenH);
        it.beginDrag(win, grabX, grabY, start.x(), start.bottom(screenH));

        // Тянем далеко влево-вниз: окно упирается в левый и нижний край.
        it.move(-500, 500, screenW, screenH);
        assertEquals(0, win.x);
        assertEquals(0, win.y);

        // Тянем далеко вправо-вверх: окно упирается в правый край, шапка не уходит за верх.
        it.move(5000, -5000, screenW, screenH);
        assertEquals(screenW - win.width, win.x);
        assertEquals(0, ChatGeometry.place(win, screenW, screenH).headerTop(screenH, ChatGeometry.HEADER_HEIGHT));
        assertEquals(320, win.width, "перетаскивание не меняет ширину");
        assertEquals(90, win.height, "перетаскивание не переписывает желаемую высоту");
        assertTrue(win.anchorRight, "окно у правого края прилипает к нему");
        assertTrue(win.anchorTop, "окно у верхнего края прилипает к нему");
        it.release();
    }

    @Test
    void resizeRightStopsAtScreenEdge() {
        int screenW = 640, screenH = 360;
        ChatWindow win = new ChatWindow("w", 300, 100, 200, 90);
        ChatInteraction it = new ChatInteraction();
        it.beginResize(win, true, false, 500, 200);

        it.move(5000, 200, screenW, screenH);
        assertEquals(300, win.x, "левый край при ресайзе не сдвигается");
        assertEquals(screenW - 300, win.width, "правая граница упирается в край экрана");

        it.move(-5000, 200, screenW, screenH);
        assertEquals(ChatGeometry.MIN_WIDTH, win.width);
        it.release();
    }

    @Test
    void resizeUsesClampedLeftEdgeWhenWindowWasPushedLeft() {
        int screenW = 640, screenH = 360;
        ChatWindow win = new ChatWindow("w", 500, 100, 320, 90);
        ChatGeometry.Placement before = ChatGeometry.place(win, screenW, screenH);
        assertEquals(320, before.x(), "окно, вылезающее вправо, прижато к краю");

        ChatInteraction it = new ChatInteraction();
        it.beginResize(win, true, false, before.x() + before.width(), 200);
        it.move(before.x() + before.width() - 40, 200, screenW, screenH);

        assertEquals(320, win.x);
        assertEquals(280, win.width);
        assertEquals(screenW - 40, win.x + win.width, "правый край сдвинулся на 40px влево");
        it.release();
    }

    @Test
    void resizeTopStopsAtScreenTopAndMinimum() {
        int screenW = 640, screenH = 360;
        ChatWindow win = new ChatWindow("w", 10, 100, 320, 90);
        ChatInteraction it = new ChatInteraction();
        it.beginResize(win, false, true, 200, 170);

        // Тянем вверх далеко за экран: шапка упирается в верхнюю границу.
        it.move(200, -5000, screenW, screenH);
        ChatGeometry.Placement p = ChatGeometry.place(win, screenW, screenH);
        assertEquals(0, p.headerTop(screenH, ChatGeometry.HEADER_HEIGHT));
        assertEquals(screenH - ChatGeometry.HEADER_HEIGHT - 1 - win.y,
                (int) (win.height * win.scale));

        // Тянем вниз: меньше минимальной высоты окно не становится.
        it.move(200, 5000, screenW, screenH);
        assertEquals(ChatGeometry.MIN_HEIGHT, win.height);
        assertEquals(100, win.y);
        it.release();
    }

    // ── Привязка к правому и верхнему краю ───────────────────────────────────

    @Test
    void rightAnchoredWindowFollowsScreenWidth() {
        ChatWindow win = new ChatWindow("w", 657, 40, 300, 90);
        win.anchorRight = true;

        assertEquals(960 - 300, ChatGeometry.place(win, 960, 400).x());
        assertEquals(1652 - 300, ChatGeometry.place(win, 1652, 400).x(),
                "при растягивании окна игры окно остаётся у правого края");
        assertEquals(657, win.x, "сохранённый x подгонка не трогает");

        // На узком экране окно ужимается и по-прежнему прижато к правому краю.
        ChatGeometry.Placement narrow = ChatGeometry.place(win, 200, 400);
        assertEquals(200, narrow.width());
        assertEquals(0, narrow.x());
    }

    @Test
    void topAnchoredWindowStaysAtTopWhenScreenHeightChanges() {
        ChatWindow win = new ChatWindow("w", 10, 40, 320, 90);
        win.anchorTop = true;

        ChatGeometry.Placement p = ChatGeometry.place(win, 640, 360);
        assertEquals(0, p.headerTop(360, ChatGeometry.HEADER_HEIGHT));
        assertEquals(360 - ChatGeometry.HEADER_HEIGHT - 1 - 90, p.y());

        ChatGeometry.Placement taller = ChatGeometry.place(win, 640, 500);
        assertEquals(0, taller.headerTop(500, ChatGeometry.HEADER_HEIGHT),
                "при увеличении высоты экрана шапка остаётся у верхнего края");
        assertEquals(500 - ChatGeometry.HEADER_HEIGHT - 1 - 90, taller.y());

        // Высота, не влезающая в экран, ужимается, верх остаётся на месте.
        win.height = 1000;
        ChatGeometry.Placement shortScreen = ChatGeometry.place(win, 640, 200);
        assertEquals(200 - ChatGeometry.HEADER_HEIGHT - 1, shortScreen.height());
        assertEquals(0, shortScreen.headerTop(200, ChatGeometry.HEADER_HEIGHT));
    }

    @Test
    void topAnchoredScaleStaysWithinScreen() {
        ChatWindow win = new ChatWindow("w", 10, 40, 320, 30);
        win.scale = 2.0;
        win.anchorTop = true;

        ChatGeometry.Placement p = ChatGeometry.place(win, 640, 360);
        assertEquals(0, p.headerTop(360, ChatGeometry.HEADER_HEIGHT));
        assertEquals(360 - ChatGeometry.HEADER_HEIGHT - 1 - 60, p.y());
    }

    @Test
    void adoptEdgesAnchorsLegacyWindowNearRightEdge() {
        // Как в старом конфиге: экран 960px, окно стоит в 3px от правого края.
        ChatWindow win = new ChatWindow("w", 657, 15, 300, 90);

        assertTrue(ChatGeometry.adoptEdges(win, 960, 400));
        assertTrue(win.anchorRight);
        assertFalse(win.anchorTop);
        assertEquals(1652 - 300, ChatGeometry.place(win, 1652, 400).x(),
                "после растягивания окно остаётся у правого края");
        assertFalse(ChatGeometry.adoptEdges(win, 960, 400), "повторный вызов идемпотентен");
    }

    @Test
    void adoptEdgesLeavesLeftAndMiddleWindowsAlone() {
        // Окно у левого края не привязывается к правому, даже если почти всю ширину занимает.
        ChatWindow left = new ChatWindow("w", 2, 15, 300, 90);
        assertFalse(ChatGeometry.adoptEdges(left, 302, 400));
        assertFalse(left.anchorRight);

        // Окно в середине экрана не привязано ни к одному краю.
        ChatWindow middle = new ChatWindow("w", 100, 40, 300, 90);
        assertFalse(ChatGeometry.adoptEdges(middle, 960, 400));
        assertFalse(middle.anchorRight);
        assertFalse(middle.anchorTop);

        // Окно у нижнего края к верхнему не привязывается.
        ChatWindow bottom = new ChatWindow("w", 100, 0, 300, 90);
        assertFalse(ChatGeometry.adoptEdges(bottom, 960, 400));
        assertFalse(bottom.anchorTop);
    }

    @Test
    void adoptEdgesAnchorsWindowNearTopEdge() {
        // headerTop = screenH - y - height - 13 = 400 - 297 - 90 - 13 = 0
        ChatWindow top = new ChatWindow("w", 10, 297, 300, 90);
        assertTrue(ChatGeometry.adoptEdges(top, 960, 400));
        assertTrue(top.anchorTop);
        assertFalse(top.anchorRight);

        ChatWindow nearTop = new ChatWindow("w", 10, 294, 300, 90); // зазор шапки 3px
        assertTrue(ChatGeometry.adoptEdges(nearTop, 960, 400));
        assertTrue(nearTop.anchorTop);

        ChatWindow freeTop = new ChatWindow("w", 10, 292, 300, 90); // зазор шапки 5px
        assertFalse(ChatGeometry.adoptEdges(freeTop, 960, 400));
        assertFalse(freeTop.anchorTop);
    }

    // ── Магнит и привязка в жестах ────────────────────────────────────────────

    @Test
    void dragSnapsAndAnchorsWindowNearRightEdge() {
        int screenW = 640, screenH = 360;
        ChatWindow win = new ChatWindow("w", 100, 100, 320, 90);
        ChatInteraction it = new ChatInteraction();
        ChatGeometry.Placement start = ChatGeometry.place(win, screenW, screenH);
        int grabX = start.x() + 10;
        int grabY = start.headerTop(screenH, ChatGeometry.HEADER_HEIGHT) + 3;
        it.beginDrag(win, grabX, grabY, start.x(), start.bottom(screenH));

        // Ведём мышь так, чтобы правый край остановился в 3px от правой границы.
        int rawX = screenW - 3 - 320;
        it.move(rawX + 10, 200, screenW, screenH);
        assertTrue(win.anchorRight, "окно в 3px от правого края прилипает к нему");
        assertEquals(screenW - 320, win.x, "правый край совпал с границей экрана");
        assertEquals(1000 - 320, ChatGeometry.place(win, 1000, screenH).x(),
                "растянутый экран — окно у правого края");

        // Утаскиваем в центр — привязка снимается, позиция снова абсолютная.
        it.move(110, 200, screenW, screenH);
        assertFalse(win.anchorRight);
        assertEquals(100, win.x);
        it.release();
    }

    @Test
    void dragOfRightAnchoredWindowUsesPlacedLeftEdge() {
        int screenW = 1652, screenH = 400;
        ChatWindow win = new ChatWindow("w", 657, 40, 300, 90);
        win.anchorRight = true;
        ChatGeometry.Placement p = ChatGeometry.place(win, screenW, screenH);
        assertEquals(screenW - 300, p.x(), "окно показано у правого края, а не по устаревшему x");

        ChatInteraction it = new ChatInteraction();
        int grabX = p.x() + 15;
        int grabY = p.headerTop(screenH, ChatGeometry.HEADER_HEIGHT) + 2;
        it.beginDrag(win, grabX, grabY, p.x(), p.bottom(screenH));
        it.move(grabX - 100, grabY, screenW, screenH);

        assertFalse(win.anchorRight);
        assertEquals(p.x() - 100, win.x, "окно сдвинулось ровно на 100px, без скачка к старому x");
        assertEquals(40, win.y);
        it.release();
    }

    @Test
    void dragSnapsAndAnchorsWindowNearTopEdge() {
        int screenW = 640, screenH = 360;
        ChatWindow win = new ChatWindow("w", 100, 100, 320, 90);
        ChatInteraction it = new ChatInteraction();
        ChatGeometry.Placement start = ChatGeometry.place(win, screenW, screenH);
        int grabX = start.x() + 10;
        int grabY = start.headerTop(screenH, ChatGeometry.HEADER_HEIGHT) + 3;
        it.beginDrag(win, grabX, grabY, start.x(), start.bottom(screenH));

        // Шапка останавливается в 2px от верхней границы: y = 360 - 90 - 13 - 2 = 255
        // (offsetY = grabY - bottom = -100; y = screenH - (mouseY - offsetY)).
        it.move(grabX, 5, screenW, screenH);
        assertTrue(win.anchorTop);
        assertFalse(win.anchorRight, "окно в середине по горизонтали");
        ChatGeometry.Placement p = ChatGeometry.place(win, screenW, screenH);
        assertEquals(0, p.headerTop(screenH, ChatGeometry.HEADER_HEIGHT));
        assertEquals(360 - ChatGeometry.HEADER_HEIGHT - 1 - 90, win.y);

        // Опускаем вниз — привязка снимается.
        it.move(grabX, 200, screenW, screenH);
        assertFalse(win.anchorTop);
        assertEquals(60, win.y);
        it.release();
    }

    @Test
    void resizeRightOfRightAnchoredWindowKeepsLeftEdgeAndSnapsBack() {
        int screenW = 1652, screenH = 400;
        ChatWindow win = new ChatWindow("w", 657, 40, 300, 90);
        win.anchorRight = true;
        ChatGeometry.Placement p = ChatGeometry.place(win, screenW, screenH);
        int left = p.x();
        int right = p.x() + p.width();

        ChatInteraction it = new ChatInteraction();
        it.beginResize(win, true, false, right, p.top(screenH) + 10);

        // Тянем правый край влево на 100px: левый край остаётся на месте, привязка снята.
        it.move(right - 100, p.top(screenH) + 10, screenW, screenH);
        assertFalse(win.anchorRight);
        assertEquals(left, win.x, "левый край не сдвигается");
        assertEquals(200, win.width);

        // Возвращаем правый край к границе (зазор 2px) — окно снова прилипает.
        it.move(right - 2, p.top(screenH) + 10, screenW, screenH);
        assertTrue(win.anchorRight);
        assertEquals(300, win.width, "ширина доведена до границы экрана");
        assertEquals(screenW - 300, ChatGeometry.place(win, screenW, screenH).x());
        it.release();
    }

    @Test
    void resizeTopOfTopAnchoredWindowKeepsBottomFixedAndSnapsBack() {
        int screenW = 640, screenH = 360;
        ChatWindow win = new ChatWindow("w", 10, 40, 320, 90);
        win.anchorTop = true;
        ChatGeometry.Placement p = ChatGeometry.place(win, screenW, screenH);
        assertEquals(0, p.headerTop(screenH, ChatGeometry.HEADER_HEIGHT));
        int bottomY = p.y();

        ChatInteraction it = new ChatInteraction();
        it.beginResize(win, false, true, 200, p.top(screenH));

        // Тянем верхний край вниз на 20px: нижний край остаётся на месте, привязка снята.
        it.move(200, p.top(screenH) + 20, screenW, screenH);
        assertFalse(win.anchorTop);
        assertEquals(bottomY, win.y, "нижний край не сдвинулся");
        assertEquals(70, win.height);

        // Возвращаем верх к границе (зазор 2px) — окно снова прилипает к верху.
        it.move(200, p.top(screenH) - 2, screenW, screenH);
        assertTrue(win.anchorTop);
        assertEquals(0, ChatGeometry.place(win, screenW, screenH)
                .headerTop(screenH, ChatGeometry.HEADER_HEIGHT));
        assertEquals(90, win.height, "высота снова вписалась до верхней границы");
        it.release();
    }

    // ── Полоса вкладок в шапке ────────────────────────────────────────────────

    @Test
    void tabStripShowsAllTabsWhenTheyFit() {
        int[] widths = { 40, 50, 60 };
        ChatGeometry.TabStrip strip = ChatGeometry.tabStrip(widths, 100, 400, 0, 0);
        assertEquals(0, strip.first());
        assertEquals(3, strip.end());
        assertEquals(100, strip.startX());
        assertFalse(strip.hiddenLeft());
        assertFalse(strip.hiddenRight());
        assertFalse(strip.isEmpty());
    }

    @Test
    void tabStripHidesOverflowBehindEllipsis() {
        int[] widths = { 40, 50, 60, 70 };
        // startX=100, rightEdge=250: 40 + 2 + 50 = 92, третья (60) уже не влезает.
        ChatGeometry.TabStrip strip = ChatGeometry.tabStrip(widths, 100, 250, 0, 0);
        assertEquals(0, strip.first());
        assertEquals(2, strip.end());
        assertFalse(strip.hiddenLeft());
        assertTrue(strip.hiddenRight());

        // Активная вкладка левее прокрутки не пропадает: полоса подтягивается к ней.
        ChatGeometry.TabStrip pulledBack = ChatGeometry.tabStrip(widths, 100, 250, 0, 1);
        assertEquals(0, pulledBack.first(), "активная вкладка слева не должна пропадать");
        assertEquals(2, pulledBack.end());

        // Активная вкладка правее видимой части сдвигает полосу к себе.
        ChatGeometry.TabStrip withSelected = ChatGeometry.tabStrip(widths, 100, 250, 3, 0);
        assertEquals(3, withSelected.first());
        assertEquals(4, withSelected.end());
        assertTrue(withSelected.hiddenLeft());
        assertFalse(withSelected.hiddenRight());
        assertEquals(100 + ChatGeometry.TAB_ELLIPSIS, withSelected.startX());
    }

    @Test
    void tabStripScrollsForwardWhenSelectedTabIsVisible() {
        int[] widths = { 40, 50, 60, 70 };
        ChatGeometry.TabStrip strip = ChatGeometry.tabStrip(widths, 100, 250, 1, 1);
        assertEquals(1, strip.first());
        assertEquals(3, strip.end());
        assertTrue(strip.hiddenLeft());
        assertTrue(strip.hiddenRight());
        assertEquals(100 + ChatGeometry.TAB_ELLIPSIS, strip.startX());
    }

    @Test
    void tabStripKeepsSelectedTabInTinyWindow() {
        int[] widths = { 60, 60, 60 };
        ChatGeometry.TabStrip empty = ChatGeometry.tabStrip(new int[0], 10, 100, 0, 0);
        assertTrue(empty.isEmpty());

        ChatGeometry.TabStrip noSpace = ChatGeometry.tabStrip(widths, 100, 100, 0, 0);
        assertTrue(noSpace.isEmpty());
        assertTrue(noSpace.hiddenRight());

        // Вкладка не помещается целиком — всё равно попадает в полосу (рендер обрежет).
        ChatGeometry.TabStrip clipped = ChatGeometry.tabStrip(widths, 10, 50, 1, 1);
        assertEquals(1, clipped.first());
        assertEquals(2, clipped.end());
        assertTrue(clipped.hiddenRight());
    }
}
