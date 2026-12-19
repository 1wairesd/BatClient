package com.wairesd.batmine.batclient.core.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.Deque;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Маска пиктограммы повтора: размеры, целостность рисунка и совпадение
 * горизонтальных отрезков с пикселями строк.
 */
class RepeatIconTest {

    @Test
    @DisplayName("маска прямоугольная: HEIGHT строк ровно по WIDTH символов")
    void maskHasDeclaredSize() {
        assertEquals(RepeatIcon.HEIGHT, RepeatIcon.ROWS.length);
        for (int y = 0; y < RepeatIcon.ROWS.length; y++) {
            assertEquals(RepeatIcon.WIDTH, RepeatIcon.ROWS[y].length(), "строка " + y);
        }
    }

    @Test
    @DisplayName("иконка крупнее шрифтового глифа и влезает в кнопку 22×20")
    void iconFitsRowButton() {
        assertTrue(RepeatIcon.WIDTH >= 10, "ширина " + RepeatIcon.WIDTH);
        assertTrue(RepeatIcon.HEIGHT >= 10, "высота " + RepeatIcon.HEIGHT);
        assertTrue(RepeatIcon.WIDTH <= 22, "ширина " + RepeatIcon.WIDTH);
        assertTrue(RepeatIcon.HEIGHT <= 20, "высота " + RepeatIcon.HEIGHT);
    }

    @Test
    @DisplayName("отрезки строки в точности покрывают закрашенные пиксели")
    void runsMatchPixels() {
        for (int y = 0; y < RepeatIcon.HEIGHT; y++) {
            int[] runs = RepeatIcon.runs(y);
            assertEquals(0, runs.length % 2, "пары {x1, x2} в строке " + y);
            boolean[] covered = new boolean[RepeatIcon.WIDTH];
            for (int r = 0; r < runs.length; r += 2) {
                int x1 = runs[r];
                int x2 = runs[r + 1];
                assertTrue(x1 >= 0 && x1 < x2 && x2 <= RepeatIcon.WIDTH,
                        "отрезок вне маски в строке " + y);
                for (int x = x1; x < x2; x++) covered[x] = true;
            }
            for (int x = 0; x < RepeatIcon.WIDTH; x++) {
                assertEquals(covered[x], RepeatIcon.filled(x, y), "пиксель " + x + "," + y);
            }
        }
    }

    @Test
    @DisplayName("отрезки строки идут слева направо и разделены хотя бы одним пикселем")
    void runsAreSortedAndSeparated() {
        for (int y = 0; y < RepeatIcon.HEIGHT; y++) {
            int[] runs = RepeatIcon.runs(y);
            for (int r = 2; r < runs.length; r += 2) {
                assertTrue(runs[r] > runs[r - 1], "слипшиеся отрезки в строке " + y);
            }
        }
    }

    @Test
    @DisplayName("вне маски нет ни пикселей, ни отрезков")
    void outsideMaskIsEmpty() {
        assertFalse(RepeatIcon.filled(-1, 0));
        assertFalse(RepeatIcon.filled(0, -1));
        assertFalse(RepeatIcon.filled(RepeatIcon.WIDTH, 0));
        assertFalse(RepeatIcon.filled(0, RepeatIcon.HEIGHT));
        assertEquals(0, RepeatIcon.runs(-1).length);
        assertEquals(0, RepeatIcon.runs(RepeatIcon.HEIGHT).length);
    }

    @Test
    @DisplayName("рисунок — одна связная фигура (8-связность, как у пиксельных окружностей)")
    void maskIsOneConnectedShape() {
        boolean[][] seen = new boolean[RepeatIcon.HEIGHT][RepeatIcon.WIDTH];
        int total = 0;
        int startX = -1;
        int startY = -1;
        for (int y = 0; y < RepeatIcon.HEIGHT; y++) {
            for (int x = 0; x < RepeatIcon.WIDTH; x++) {
                if (RepeatIcon.filled(x, y)) {
                    total++;
                    if (startX < 0) {
                        startX = x;
                        startY = y;
                    }
                }
            }
        }
        assertTrue(total >= 30, "слишком мало пикселей: " + total);

        Deque<int[]> queue = new ArrayDeque<>();
        queue.add(new int[] { startX, startY });
        seen[startY][startX] = true;
        int reached = 0;
        while (!queue.isEmpty()) {
            int[] p = queue.poll();
            reached++;
            for (int dy = -1; dy <= 1; dy++) {
                for (int dx = -1; dx <= 1; dx++) {
                    int nx = p[0] + dx;
                    int ny = p[1] + dy;
                    if (dx == 0 && dy == 0) continue;
                    if (nx < 0 || ny < 0 || nx >= RepeatIcon.WIDTH || ny >= RepeatIcon.HEIGHT) continue;
                    if (seen[ny][nx] || !RepeatIcon.filled(nx, ny)) continue;
                    seen[ny][nx] = true;
                    queue.add(new int[] { nx, ny });
                }
            }
        }
        assertEquals(total, reached, "часть иконки оторвана от основной фигуры");
    }
}
