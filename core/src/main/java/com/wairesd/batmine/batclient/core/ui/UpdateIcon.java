package com.wairesd.batmine.batclient.core.ui;

/**
 * Пиктограмма обновления (стрелка вверх) — пиксельная маска карточки
 * уведомления об обновлении.
 *
 * <p>Строки идут сверху вниз, {@code '#'} — закрашенный пиксель; адаптеры
 * обеих версий берут готовые горизонтальные отрезки {@link #runs(int)} (без
 * аллокаций в кадре) и красят их цветом {@link UiTheme#ACCENT}. Геометрия
 * карточки ({@link NotificationLayout}) оставляет под маску 9×9 пикселей слева
 * от заголовка.</p>
 */
public final class UpdateIcon {

    /** Ширина маски в пикселях. */
    public static final int WIDTH = 9;
    /** Высота маски в пикселях. */
    public static final int HEIGHT = 9;

    /** Строки маски сверху вниз, каждая по {@link #WIDTH} символов. */
    static final String[] ROWS = {
        "....#....",
        "...###...",
        "..#####..",
        ".#######.",
        "#########",
        "....#....",
        "....#....",
        "....#....",
        "....#....",
    };

    private static final int[] NO_RUNS = new int[0];
    private static final int[][] RUNS = buildRuns();

    private UpdateIcon() {}

    /** Закрашен ли пиксель ({@code x}, {@code y}); вне маски — {@code false}. */
    static boolean filled(int x, int y) {
        return y >= 0 && y < HEIGHT && x >= 0 && x < WIDTH && ROWS[y].charAt(x) == '#';
    }

    /**
     * Сплошные горизонтальные отрезки строки {@code y}: пары {@code {x1, x2}}
     * (левый край включён, правый нет), слева направо. Вне маски — пустой массив.
     * Массив общий и не копируется: вызывающий не должен его менять.
     */
    public static int[] runs(int y) {
        return y >= 0 && y < HEIGHT ? RUNS[y] : NO_RUNS;
    }

    private static int[][] buildRuns() {
        int[][] out = new int[HEIGHT][];
        for (int y = 0; y < HEIGHT; y++) {
            int[] buf = new int[WIDTH * 2]; // не больше пары на каждый пиксель строки
            int n = 0;
            int x = 0;
            while (x < WIDTH) {
                if (ROWS[y].charAt(x) != '#') {
                    x++;
                    continue;
                }
                int start = x;
                while (x < WIDTH && ROWS[y].charAt(x) == '#') x++;
                buf[n++] = start;
                buf[n++] = x;
            }
            int[] row = new int[n];
            System.arraycopy(buf, 0, row, 0, n);
            out[y] = row;
        }
        return out;
    }
}
