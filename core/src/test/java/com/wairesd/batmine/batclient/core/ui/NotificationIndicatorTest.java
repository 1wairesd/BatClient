package com.wairesd.batmine.batclient.core.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.BiPredicate;
import java.util.function.IntFunction;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Индикатор обновления: форма масок бейджа, совпадение отрезков с пикселями,
 * фаза пульса и центр бейджа.
 */
class NotificationIndicatorTest {

    @Test
    @DisplayName("маски квадратные и объявленного размера: точка меньше подложки, подложка меньше ореола")
    void masksHaveDeclaredSize() {
        assertMaskSize(NotificationIndicator.HALO_ROWS, NotificationIndicator.HALO_SIZE, "ореол");
        assertMaskSize(NotificationIndicator.BACKDROP_ROWS, NotificationIndicator.BACKDROP_SIZE, "подложка");
        assertMaskSize(NotificationIndicator.DOT_ROWS, NotificationIndicator.DOT_SIZE, "точка");
        assertTrue(NotificationIndicator.DOT_SIZE < NotificationIndicator.BACKDROP_SIZE);
        assertTrue(NotificationIndicator.BACKDROP_SIZE < NotificationIndicator.HALO_SIZE);
    }

    @Test
    @DisplayName("отрезки строки в точности покрывают закрашенные пиксели каждой маски")
    void runsMatchPixels() {
        assertRunsMatch(NotificationIndicator.HALO_SIZE, NotificationIndicator::haloRuns,
                NotificationIndicator::haloFilled, "ореол");
        assertRunsMatch(NotificationIndicator.BACKDROP_SIZE, NotificationIndicator::backdropRuns,
                NotificationIndicator::backdropFilled, "подложка");
        assertRunsMatch(NotificationIndicator.DOT_SIZE, NotificationIndicator::dotRuns,
                NotificationIndicator::dotFilled, "точка");
    }

    @Test
    @DisplayName("вне маски нет ни пикселей, ни отрезков")
    void outsideMaskIsEmpty() {
        assertFalse(NotificationIndicator.haloFilled(-1, 0));
        assertFalse(NotificationIndicator.backdropFilled(0, -1));
        assertFalse(NotificationIndicator.dotFilled(NotificationIndicator.DOT_SIZE, 0));
        assertFalse(NotificationIndicator.dotFilled(0, NotificationIndicator.DOT_SIZE));
        assertEquals(0, NotificationIndicator.haloRuns(-1).length);
        assertEquals(0, NotificationIndicator.haloRuns(NotificationIndicator.HALO_SIZE).length);
        assertEquals(0, NotificationIndicator.backdropRuns(-1).length);
        assertEquals(0, NotificationIndicator.backdropRuns(NotificationIndicator.BACKDROP_SIZE).length);
        assertEquals(0, NotificationIndicator.dotRuns(-1).length);
        assertEquals(0, NotificationIndicator.dotRuns(NotificationIndicator.DOT_SIZE).length);
    }

    @Test
    @DisplayName("каждая маска — одна связная 8-связная фигура")
    void allShapesAreConnected() {
        assertConnected(NotificationIndicator.HALO_SIZE, NotificationIndicator::haloFilled, 100, "ореол");
        assertConnected(NotificationIndicator.BACKDROP_SIZE, NotificationIndicator::backdropFilled, 40, "подложка");
        assertConnected(NotificationIndicator.DOT_SIZE, NotificationIndicator::dotFilled, 25, "точка");
    }

    @Test
    @DisplayName("пульс — симметричная треугольная волна 0 → 1 → 0")
    void pulseIsSymmetricTriangleWave() {
        long period = NotificationIndicator.PULSE_PERIOD_MS;
        assertTrue(period > 0L);
        assertEquals(0f, NotificationIndicator.pulse(0L), 0.0001f);
        assertEquals(0.5f, NotificationIndicator.pulse(period / 4), 0.0001f);
        assertEquals(1f, NotificationIndicator.pulse(period / 2), 0.0001f);
        assertEquals(0.5f, NotificationIndicator.pulse(period * 3 / 4), 0.0001f);
        assertEquals(0f, NotificationIndicator.pulse(period), 0.0001f);
        assertEquals(NotificationIndicator.pulse(123L), NotificationIndicator.pulse(123L + period), 0.0001f);
        assertEquals(NotificationIndicator.pulse(123L), NotificationIndicator.pulse(123L - period), 0.0001f);
        for (long t = 0L; t <= period / 2; t += 50L) {
            assertEquals(NotificationIndicator.pulse(t), NotificationIndicator.pulse(period - t), 0.0001f);
            float value = NotificationIndicator.pulse(t);
            assertTrue(value >= 0f && value <= 1f, "фаза вне 0..1: " + value);
        }
    }

    @Test
    @DisplayName("центр бейджа — в правом верхнем углу кнопки и у правого края вкладки")
    void badgeCentersSitAtAnchors() {
        // Кнопка BatClient на экране 427×240: x=164..262, y=216..236.
        int cx = NotificationIndicator.badgeCenterX(164 + 98);
        int cy = NotificationIndicator.badgeCenterY(216);
        assertEquals(260, cx);
        assertEquals(218, cy);
        assertTrue(cx - NotificationIndicator.HALO_SIZE / 2 >= 0);
        assertTrue(cx + NotificationIndicator.HALO_SIZE / 2 <= 427);
        assertTrue(cy - NotificationIndicator.HALO_SIZE / 2 >= 0);

        // Пункт навигации 118×28: бейдж справа по центру высоты.
        int nx = NotificationIndicator.navBadgeCenterX(0, 118);
        assertEquals(106, nx);
        assertEquals(14, NotificationIndicator.navBadgeCenterY(0, 28));
        assertTrue(nx + NotificationIndicator.HALO_SIZE / 2 <= 118);
    }

    private static void assertMaskSize(String[] rows, int size, String name) {
        assertEquals(size, rows.length, name + ": число строк");
        for (int y = 0; y < rows.length; y++) {
            assertEquals(size, rows[y].length(), name + ": строка " + y);
        }
    }

    private static void assertRunsMatch(int size, IntFunction<int[]> runs,
                                        BiPredicate<Integer, Integer> filled, String name) {
        for (int y = 0; y < size; y++) {
            int[] rowRuns = runs.apply(y);
            assertEquals(0, rowRuns.length % 2, name + ": пары {x1, x2} в строке " + y);
            boolean[] covered = new boolean[size];
            for (int r = 0; r < rowRuns.length; r += 2) {
                int x1 = rowRuns[r];
                int x2 = rowRuns[r + 1];
                assertTrue(x1 >= 0 && x1 < x2 && x2 <= size, name + ": отрезок вне маски в строке " + y);
                for (int x = x1; x < x2; x++) covered[x] = true;
            }
            for (int x = 0; x < size; x++) {
                assertEquals(covered[x], filled.test(x, y), name + ": пиксель " + x + "," + y);
            }
            for (int r = 2; r < rowRuns.length; r += 2) {
                assertTrue(rowRuns[r] > rowRuns[r - 1], name + ": слипшиеся отрезки в строке " + y);
            }
        }
    }

    private static void assertConnected(int size, BiPredicate<Integer, Integer> filled,
                                        int minPixels, String name) {
        boolean[][] seen = new boolean[size][size];
        int total = 0;
        int startX = -1;
        int startY = -1;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                if (filled.test(x, y)) {
                    total++;
                    if (startX < 0) {
                        startX = x;
                        startY = y;
                    }
                }
            }
        }
        assertTrue(total >= minPixels, name + ": слишком мало пикселей: " + total);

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
                    if (nx < 0 || ny < 0 || nx >= size || ny >= size) continue;
                    if (seen[ny][nx] || !filled.test(nx, ny)) continue;
                    seen[ny][nx] = true;
                    queue.add(new int[] { nx, ny });
                }
            }
        }
        assertEquals(total, reached, name + ": часть фигуры оторвана от основной");
    }
}
