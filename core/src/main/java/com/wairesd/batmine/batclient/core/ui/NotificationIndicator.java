package com.wairesd.batmine.batclient.core.ui;

/**
 * Постоянный индикатор доступного обновления: фаза пульса и пиксельные маски
 * точки-бейджа (ореол, тёмная подложка, красная точка).
 *
 * <p>Бейдж рисуется в правом верхнем углу кнопки «⚡ BatClient» в главном меню
 * и в меню паузы (Esc), а также справа в пункте «Обновление» меню BatClient. Маски устроены как у
 * {@link RepeatIcon}: строки сверху вниз, {@code '#'} — закрашенный пиксель,
 * адаптеры берут готовые горизонтальные отрезки (без аллокаций в кадре).
 * Форма масок, частота пульса и центр бейджа — решения ядра, тестируются без
 * Minecraft.</p>
 */
public final class NotificationIndicator {

    /** Полный период пульса (0 → 1 → 0), миллисекунды. */
    public static final long PULSE_PERIOD_MS = 1600L;
    /** Сторона ореола (самый крупный слой) в пикселях. */
    public static final int HALO_SIZE = 13;
    /** Сторона тёмной подложки под точкой в пикселях. */
    public static final int BACKDROP_SIZE = 9;
    /** Сторона красной точки в пикселях. */
    public static final int DOT_SIZE = 7;
    /** Отступ центра бейджа от правого и верхнего края кнопки-якоря. */
    public static final int BADGE_INSET = 2;
    /** Отступ центра бейджа от правого края пункта навигации. */
    public static final int NAV_RIGHT_INSET = 12;

    /** Ореол: мягкий круг 13×13, который пульсирует альфой. */
    static final String[] HALO_ROWS = {
        "....#####....",
        "..#########..",
        ".###########.",
        "#############",
        "#############",
        "#############",
        "#############",
        "#############",
        "#############",
        "#############",
        ".###########.",
        "..#########..",
        "....#####....",
    };

    /** Тёмная подложка: отделяет точку от света кнопки и рамок. */
    static final String[] BACKDROP_ROWS = {
        "...###...",
        "..#####..",
        ".#######.",
        "#########",
        "#########",
        "#########",
        ".#######.",
        "..#####..",
        "...###...",
    };

    /** Красная точка. */
    static final String[] DOT_ROWS = {
        "..###..",
        ".#####.",
        "#######",
        "#######",
        "#######",
        ".#####.",
        "..###..",
    };

    private static final int[] NO_RUNS = new int[0];
    private static final int[][] HALO_RUNS = buildRuns(HALO_ROWS, HALO_SIZE);
    private static final int[][] BACKDROP_RUNS = buildRuns(BACKDROP_ROWS, BACKDROP_SIZE);
    private static final int[][] DOT_RUNS = buildRuns(DOT_ROWS, DOT_SIZE);

    private NotificationIndicator() {}

    /**
     * Фаза пульса 0..1: линейно растёт от 0 до 1 за половину периода и
     * возвращается к 0. Отрицательное время фазу не ломает.
     */
    public static float pulse(long nowMs) {
        long half = PULSE_PERIOD_MS / 2;
        long phase = Math.floorMod(nowMs, PULSE_PERIOD_MS);
        return (phase < half ? phase : PULSE_PERIOD_MS - phase) / (float) half;
    }

    /** Центр бейджа по X в правом верхнем углу кнопки-якоря. */
    public static int badgeCenterX(int anchorRight) {
        return anchorRight - BADGE_INSET;
    }

    /** Центр бейджа по Y в правом верхнем углу кнопки-якоря. */
    public static int badgeCenterY(int anchorTop) {
        return anchorTop + BADGE_INSET;
    }

    /** Центр бейджа по X у правого края пункта навигации. */
    public static int navBadgeCenterX(int navX, int navWidth) {
        return navX + navWidth - NAV_RIGHT_INSET;
    }

    /** Центр бейджа по Y посередине высоты пункта навигации. */
    public static int navBadgeCenterY(int navY, int navHeight) {
        return navY + navHeight / 2;
    }

    /** Закрашен ли пиксель ({@code x}, {@code y}) ореола; вне маски — {@code false}. */
    static boolean haloFilled(int x, int y) {
        return y >= 0 && y < HALO_SIZE && x >= 0 && x < HALO_SIZE && HALO_ROWS[y].charAt(x) == '#';
    }

    /** Закрашен ли пиксель подложки; вне маски — {@code false}. */
    static boolean backdropFilled(int x, int y) {
        return y >= 0 && y < BACKDROP_SIZE && x >= 0 && x < BACKDROP_SIZE
                && BACKDROP_ROWS[y].charAt(x) == '#';
    }

    /** Закрашен ли пиксель точки; вне маски — {@code false}. */
    static boolean dotFilled(int x, int y) {
        return y >= 0 && y < DOT_SIZE && x >= 0 && x < DOT_SIZE && DOT_ROWS[y].charAt(x) == '#';
    }

    /**
     * Сплошные горизонтальные отрезки ореола: пары {@code {x1, x2}} (левый край
     * включён, правый нет). Вне маски — пустой массив. Массив общий и не копируется.
     */
    public static int[] haloRuns(int y) {
        return y >= 0 && y < HALO_SIZE ? HALO_RUNS[y] : NO_RUNS;
    }

    /** Отрезки строки подложки; вне маски — пустой массив. */
    public static int[] backdropRuns(int y) {
        return y >= 0 && y < BACKDROP_SIZE ? BACKDROP_RUNS[y] : NO_RUNS;
    }

    /** Отрезки строки точки; вне маски — пустой массив. */
    public static int[] dotRuns(int y) {
        return y >= 0 && y < DOT_SIZE ? DOT_RUNS[y] : NO_RUNS;
    }

    private static int[][] buildRuns(String[] rows, int width) {
        int height = rows.length;
        int[][] out = new int[height][];
        for (int y = 0; y < height; y++) {
            int[] buf = new int[width * 2]; // не больше пары на каждый пиксель строки
            int n = 0;
            int x = 0;
            while (x < width) {
                if (rows[y].charAt(x) != '#') {
                    x++;
                    continue;
                }
                int start = x;
                while (x < width && rows[y].charAt(x) == '#') x++;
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
