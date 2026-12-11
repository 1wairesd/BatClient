package com.wairesd.batmine.batclient.core.chat;

/**
 * Чистая геометрия чат-окон: пересчёт координат и hit-тесты.
 *
 * <p>Один источник арифметики для рендера ({@code BatChatRenderer}) и ввода
 * ({@code ChatScreenMixin}) — раньше оба слоя независимо считали верх окна и
 * шапку, из-за чего малейшая правка требовала синхронных изменений в двух местах.</p>
 *
 * <p>Соглашение: {@code win.y} — расстояние от НИЗА экрана до нижнего края окна,
 * поэтому абсолютные координаты всегда требуют {@code screenHeight}.</p>
 */
public final class ChatGeometry {

    private ChatGeometry() {}

    /** Поля текста: 1 пиксель слева и 4 под скроллбар/паддинг справа. */
    public static final int SIDE_PAD = 5;
    /** Уже этой ширины окно не делает перенос — дальше текст всё равно идёт в 20px. */
    public static final int MIN_TEXT_WIDTH = 20;

    /**
     * Ширина текстовой области окна в scaled-пикселях — та же арифметика, что
     * раньше жила внутри {@code buildLines} обеих версий.
     */
    public static int textWidth(ChatWindow win) {
        return Math.max(MIN_TEXT_WIDTH, (int) (win.width / win.scale) - SIDE_PAD);
    }

    /** Ширина одного сообщения: из текстовой области вычтен префикс времени. */
    public static int messageWidth(int textWidth, int timestampWidth) {
        return Math.max(MIN_TEXT_WIDTH, textWidth - timestampWidth);
    }

    /** Абсолютный Y нижнего края окна. */
    public static int bottom(int screenHeight, ChatWindow win) {
        return screenHeight - win.y;
    }

    /** Абсолютный Y верхнего края области сообщений. */
    public static int top(int screenHeight, ChatWindow win) {
        return bottom(screenHeight, win) - (int) (win.height * win.scale);
    }

    /** Абсолютный Y шапки окна — единой строки над областью сообщений. */
    public static int headerTop(int screenHeight, ChatWindow win, int headerHeight) {
        return top(screenHeight, win) - headerHeight - 1;
    }

    /** Прямоугольник шапки {@code [x1,y1,x2,y2]} — зона перетаскивания окна. */
    public static int[] titleBar(int screenHeight, ChatWindow win, int headerHeight) {
        int headerY = headerTop(screenHeight, win, headerHeight);
        return new int[] { win.x, headerY, win.x + win.width, headerY + headerHeight };
    }

    /** Прямоугольник области сообщений {@code [x1,y1,x2,y2]}. */
    public static int[] content(int screenHeight, ChatWindow win) {
        return new int[] { win.x, top(screenHeight, win), win.x + win.width, bottom(screenHeight, win) };
    }

    /** Попадание точки в прямоугольник {@code [x1,y1,x2,y2]} включительно. */
    public static boolean contains(int[] rect, double mx, double my) {
        return mx >= rect[0] && mx <= rect[2] && my >= rect[1] && my <= rect[3];
    }

    /** Попадание точки в прямоугольник, расширенный на {@code pad} пикселей во все стороны. */
    public static boolean contains(int[] rect, double mx, double my, int pad) {
        return mx >= rect[0] - pad && mx <= rect[2] + pad
            && my >= rect[1] - pad && my <= rect[3] + pad;
    }

    /**
     * За какие края области сообщений попала мышь: право меняет ширину,
     * верх — высоту (растёт вверх). Оба флага могут быть true в углу.
     */
    public static Edges resizeEdges(int[] content, double mx, double my, int edge) {
        return new Edges(mx >= content[2] - edge, my <= content[1] + edge);
    }

    /** Попадание в блок, заданный левым верхним углом и размером (правая/нижняя границы исключены). */
    public static boolean hit(int x, int y, int width, int height, double mx, double my) {
        return mx >= x && mx < x + width && my >= y && my < y + height;
    }

    /** Флаги ресайза: тянем за правый край и/или за верхний. */
    public record Edges(boolean right, boolean top) {
        public boolean any() {
            return right || top;
        }
    }
}
