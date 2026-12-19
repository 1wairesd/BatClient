package com.wairesd.batmine.batclient.core.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wairesd.batmine.batclient.core.ui.NotificationLayout.Placement;
import com.wairesd.batmine.batclient.core.ui.NotificationLayout.Rect;
import java.util.List;
import org.junit.jupiter.api.Test;

class NotificationLayoutTest {

    @Test
    void rectGeometryAndStrictIntersection() {
        Rect a = new Rect(0, 0, 10, 10);
        assertEquals(10, a.right());
        assertEquals(10, a.bottom());
        assertTrue(a.intersects(new Rect(9, 9, 5, 5)));
        assertFalse(a.intersects(new Rect(10, 0, 5, 5)));
        assertFalse(a.intersects(new Rect(0, 10, 5, 5)));
        assertFalse(a.intersects(null));
        assertThrows(IllegalArgumentException.class, () -> new Rect(0, 0, -1, 5));
        assertThrows(IllegalArgumentException.class, () -> new Rect(0, 0, 5, -1));
    }

    @Test
    void prefersRightSideThenLeftBelowAbove() {
        Rect anchor = new Rect(300, 100, 98, 20);
        Placement right = NotificationLayout.place(anchor, List.of(), 800, 600);
        assertNotNull(right);
        assertEquals(anchor.right() + NotificationLayout.GAP, right.x());
        assertEquals(anchor.y() + anchor.height() / 2 - NotificationLayout.CARD_HEIGHT / 2, right.y());

        // Занятые боковые места моделируем кнопками высоты якоря (20 px), как в ванильном ряду.
        Rect rightBlocker = new Rect(right.x(), anchor.y(), NotificationLayout.CARD_WIDTH, anchor.height());
        Placement left = NotificationLayout.place(anchor, List.of(rightBlocker), 800, 600);
        assertNotNull(left);
        assertEquals(anchor.x() - NotificationLayout.GAP - NotificationLayout.CARD_WIDTH, left.x());
        assertEquals(right.y(), left.y());

        Rect leftBlocker = new Rect(left.x(), anchor.y(), NotificationLayout.CARD_WIDTH, anchor.height());
        Placement below = NotificationLayout.place(anchor, List.of(rightBlocker, leftBlocker), 800, 600);
        assertNotNull(below);
        assertEquals(anchor.x() + anchor.width() / 2 - NotificationLayout.CARD_WIDTH / 2, below.x());
        assertEquals(anchor.bottom() + NotificationLayout.GAP, below.y());

        Rect belowBlocker = new Rect(below.x(), below.y(), NotificationLayout.CARD_WIDTH, NotificationLayout.CARD_HEIGHT);
        Placement above = NotificationLayout.place(anchor, List.of(rightBlocker, leftBlocker, belowBlocker), 800, 600);
        assertNotNull(above);
        assertEquals(anchor.y() - NotificationLayout.GAP - NotificationLayout.CARD_HEIGHT, above.y());
    }

    @Test
    void clampsToScreenMargins() {
        Rect anchor = new Rect(700, 560, 98, 20);
        Placement placement = NotificationLayout.place(anchor, List.of(), 800, 600);
        assertNotNull(placement);
        // Справа места нет — карточка встаёт слева от якоря и не выходит за отступы.
        assertEquals(anchor.x() - NotificationLayout.GAP - NotificationLayout.CARD_WIDTH, placement.x());
        Rect placed = new Rect(placement.x(), placement.y(), NotificationLayout.CARD_WIDTH, NotificationLayout.CARD_HEIGHT);
        assertFalse(placed.intersects(anchor));
        assertTrue(placed.x() >= NotificationLayout.MARGIN);
        assertTrue(placed.y() >= NotificationLayout.MARGIN);
        assertTrue(placed.right() <= 800 - NotificationLayout.MARGIN);
        assertTrue(placed.bottom() <= 600 - NotificationLayout.MARGIN);

        Rect corner = new Rect(0, 0, 98, 20);
        Placement cornerPlacement = NotificationLayout.place(corner, List.of(), 400, 300);
        assertNotNull(cornerPlacement);
        assertTrue(cornerPlacement.x() >= NotificationLayout.MARGIN);
        assertTrue(cornerPlacement.y() >= NotificationLayout.MARGIN);
    }

    @Test
    void returnsNullWhenNoSafePlaceOrInvalidInput() {
        assertNull(NotificationLayout.place(null, List.of(), 800, 600));
        assertNull(NotificationLayout.place(new Rect(0, 0, 10, 10), List.of(), 0, 600));
        assertNull(NotificationLayout.place(new Rect(0, 0, 10, 10), List.of(), 800, 0));
        assertNull(NotificationLayout.place(new Rect(0, 0, 10, 10), List.of(), 100, 20));
        assertNull(NotificationLayout.place(new Rect(0, 0, 10, 10), List.of(), 800, 600, 0, 24));

        // Экран меньше карточки с отступами.
        assertNull(NotificationLayout.place(new Rect(0, 0, 4, 4), List.of(), 163, 28));

        Rect anchor = new Rect(300, 100, 98, 20);
        Placement right = NotificationLayout.place(anchor, List.of(), 800, 600);
        Rect blocker = new Rect(0, 0, 800, 600);
        assertNull(NotificationLayout.place(anchor, List.of(blocker), 800, 600));
        assertNotNull(right);
    }

    @Test
    void titleScreen427x240PlacesCardNextToBatClientButton() {
        // TitleScreen при GUI scale, дающем 427x240: верхняя кнопка якоря у нижнего ряда.
        Rect anchor = new Rect(164, 216, 98, 20);
        List<Rect> obstacles = List.of(
                new Rect(164, 192, 98, 20),
                new Rect(60, 190, 80, 20),
                new Rect(286, 190, 80, 20),
                new Rect(164, 112, 98, 20));
        Placement placement = NotificationLayout.place(anchor, obstacles, 427, 240);
        assertNotNull(placement);
        Rect rect = new Rect(placement.x(), placement.y(), NotificationLayout.CARD_WIDTH, NotificationLayout.CARD_HEIGHT);
        assertFalse(rect.intersects(anchor));
        for (Rect obstacle : obstacles) {
            assertFalse(rect.intersects(obstacle));
        }
        assertTrue(rect.x() >= NotificationLayout.MARGIN);
        assertTrue(rect.y() >= NotificationLayout.MARGIN);
        assertTrue(rect.right() <= 427 - NotificationLayout.MARGIN);
        assertTrue(rect.bottom() <= 240 - NotificationLayout.MARGIN);
        assertEquals(265, placement.x());
        // Высота 28: у нижнего края экрана карточка поднимается на 210..238.
        assertEquals(210, placement.y());
    }

    @Test
    void cardGeometryFitsLayout() {
        // Пиктограмма обновления не наезжает на заголовок и не залезает на кнопку «Открыть».
        assertTrue(NotificationLayout.ICON_X >= 1);
        assertTrue(NotificationLayout.ICON_X + UpdateIcon.WIDTH <= NotificationLayout.TITLE_X);
        assertTrue(NotificationLayout.ICON_Y + UpdateIcon.HEIGHT <= NotificationLayout.ACTION_Y);
        // Заголовок помещается между пиктограммой и крестиком, строка текста (8 px) выше кнопки.
        assertTrue(NotificationLayout.TITLE_X + NotificationLayout.TITLE_MAX_W
                <= NotificationLayout.CARD_WIDTH - NotificationLayout.CLOSE_W);
        assertTrue(NotificationLayout.TITLE_MAX_W > 0);
        assertTrue(NotificationLayout.TITLE_Y + 8 < NotificationLayout.ACTION_Y);
        // Крестик не выходит за карточку и не перекрывает кнопку.
        assertTrue(NotificationLayout.CLOSE_W <= NotificationLayout.CARD_WIDTH);
        assertTrue(NotificationLayout.CLOSE_H <= NotificationLayout.ACTION_Y);
        // Кнопка действия внутри рамки и в неё помещается строка текста (8 px).
        assertTrue(NotificationLayout.ACTION_X >= 1);
        assertTrue(NotificationLayout.ACTION_X + NotificationLayout.ACTION_W
                <= NotificationLayout.CARD_WIDTH - 1);
        assertTrue(NotificationLayout.ACTION_H >= 8);
        assertTrue(NotificationLayout.ACTION_Y + NotificationLayout.ACTION_H
                <= NotificationLayout.CARD_HEIGHT - 1);
    }
}
