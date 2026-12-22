package com.wairesd.batmine.batclient.core.chat;

/**
 * Чистая геометрия чат-окон: пересчёт координат, подгонка под экран и hit-тесты.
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
    /** Минимальная ширина окна при ресайзе и при подгонке под узкий экран. */
    public static final int MIN_WIDTH = 100;
    /** Минимальная высота окна (в единицах win.height, как их хранит конфиг). */
    public static final int MIN_HEIGHT = 30;
    /** Высота объединённой шапки окна (имя + вкладки). */
    public static final int HEADER_HEIGHT = 12;
    /** Зазор между вкладками в шапке. */
    public static final int TAB_GAP = 2;
    /** Место под многоточие «за краем полосы есть ещё вкладки». */
    public static final int TAB_ELLIPSIS = 8;
    /**
     * Зазор до правого/верхнего края экрана, в пределах которого окно считается
     * прижатым к краю: при миграции старых конфигов и при перетаскивании/ресайзе
     * оно прилипает к краю и дальше следует за ним.
     */
    public static final int EDGE_SNAP = 4;

    /** Масштаб окна; невалидное значение (0 и меньше) трактуется как 1.0. */
    public static double scaleOf(ChatWindow win) {
        return win.scale <= 0 ? 1.0 : win.scale;
    }

    /**
     * Ширина текстовой области окна в scaled-пикселях — та же арифметика, что
     * раньше жила внутри {@code buildLines} обеих версий.
     */
    public static int textWidth(ChatWindow win) {
        return textWidth(win.width, scaleOf(win));
    }

    /** Ширина текстовой области для произвольной ширины окна (например, после подгонки под экран). */
    public static int textWidth(int width, double scale) {
        double s = scale <= 0 ? 1.0 : scale;
        return Math.max(MIN_TEXT_WIDTH, (int) (width / s) - SIDE_PAD);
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

    // ══════════════════════════════════════════════════════════════════════════
    //  Подгонка под экран
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Прижимает окно к границам экрана, не меняя сохранённые в конфиге значения.
     *
     * <p>Желаемые {@code win.x/y/width/height} остаются в {@link ChatWindow} как есть:
     * подгонка считается на лету при каждом рендере и жесте, поэтому после
     * увеличения окна игры или уменьшения GUI-масштаба чат возвращается на прежнее
     * место, а не остаётся ужатым навсегда. По горизонтали окно сдвигается влево
     * (или ужимается на совсем узком экране), по вертикали — учитываются шапка и
     * минимальная видимая область сообщений, чтобы окно нельзя было утащить за
     * верхний или нижний край.</p>
     *
     * <p>Окно с {@link ChatWindow#anchorRight} держится за правый край экрана
     * ({@code x = screenWidth - width}), с {@link ChatWindow#anchorTop} — за верхний
     * (шапка на строке 0). Так окна у правого и верхнего краёв ведут себя так же,
     * как окно у левого края и окно у нижнего (у последнего {@code y} и так
     * измеряется от низа экрана): при растягивании окна игры они остаются у края.</p>
     *
     * @param screenWidth  ширина экрана в масштабированных пикселях
     * @param screenHeight высота экрана в масштабированных пикселях
     * @return геометрия окна, прижатая к экрану (сохранённые поля окна не меняются)
     */
    public static Placement place(ChatWindow win, int screenWidth, int screenHeight) {
        double scale = scaleOf(win);
        int screenW = Math.max(0, screenWidth);
        int screenH = Math.max(0, screenHeight);

        // Ширина: не меньше минимума (если экран позволяет) и не больше экрана.
        int minW = Math.min(MIN_WIDTH, screenW);
        int width = clamp(win.width, minW, screenW);
        int maxX = Math.max(0, screenW - width);
        int x = win.anchorRight ? maxX : clamp(win.x, 0, maxX);

        int headerPx = HEADER_HEIGHT + 1;
        if (win.anchorTop) {
            // Верх прибит к строке 0: высота вписывается в экран за вычетом шапки,
            // а y пересчитывается от высоты экрана.
            int maxH = Math.max(1, (int) (Math.max(1, screenH - headerPx) / scale));
            int minH = Math.min(MIN_HEIGHT, maxH);
            int height = clamp(win.height, minH, maxH);
            int y = Math.max(0, screenH - headerPx - (int) (height * scale));
            return new Placement(x, y, width, height, scale);
        }

        // Высота: оставляем место под шапку и хотя бы минимальную область
        // сообщений, затем вписываем желаемую высоту в оставшееся место.
        int minContentPx = Math.min(
                Math.max(1, (int) Math.ceil(MIN_HEIGHT * scale)),
                Math.max(1, screenH - headerPx));
        int maxY = Math.max(0, screenH - headerPx - minContentPx);
        int y = clamp(win.y, 0, maxY);
        int availablePx = Math.max(1, screenH - y - headerPx);
        int maxH = Math.max(1, (int) (availablePx / scale));
        int minH = Math.min(MIN_HEIGHT, maxH);
        int height = clamp(win.height, minH, maxH);

        return new Placement(x, y, width, height, scale);
    }

    /**
     * Замечает окна, стоящие на текущем экране вплотную к правому или верхнему краю,
     * и запоминает их привязанными к этому краю.
     *
     * <p>Нужно для конфигов, созданных до появления привязки: пользователь когда-то
     * поставил окно к правому краю (в конфиге это просто {@code x}), и без привязки
     * после растягивания окна игры оно уезжает к середине. Окна у левого края к
     * правому не привязываются, окна у нижнего — к верхнему; уже выставленные
     * привязки не трогаются. Функция идемпотентна, поэтому её можно звать каждый
     * кадр: привязка появится в тот момент, когда окно окажется у края.</p>
     *
     * @param win          окно, чью привязку проверяем
     * @param screenWidth  ширина экрана в масштабированных пикселях
     * @param screenHeight высота экрана в масштабированных пикселях
     * @return true, если появилась хотя бы одна новая привязка
     */
    public static boolean adoptEdges(ChatWindow win, int screenWidth, int screenHeight) {
        if (win == null || screenWidth <= 0 || screenHeight <= 0) return false;
        boolean changed = false;

        // Право: окно не у левого края и зазор до правой границы не больше EDGE_SNAP.
        if (!win.anchorRight && win.x > EDGE_SNAP) {
            int width = clamp(win.width, Math.min(MIN_WIDTH, screenWidth), screenWidth);
            int placedX = clamp(win.x, 0, Math.max(0, screenWidth - width));
            int rightGap = screenWidth - (placedX + width);
            if (rightGap >= -EDGE_SNAP && rightGap <= EDGE_SNAP) {
                win.anchorRight = true;
                changed = true;
            }
        }

        // Верх: окно не у нижнего края и шапка у самой верхней границы экрана.
        if (!win.anchorTop && win.y > EDGE_SNAP) {
            int headerTop = screenHeight - win.y
                    - (int) (win.height * scaleOf(win)) - (HEADER_HEIGHT + 1);
            if (headerTop >= -EDGE_SNAP && headerTop <= EDGE_SNAP) {
                win.anchorTop = true;
                changed = true;
            }
        }
        return changed;
    }

    /**
     * Какие вкладки показывать в шапке и с какого X.
     *
     * <p>Если все вкладки помещаются — возвращается полоса с первой по последнюю.
     * Иначе показывается окно подряд идущих вкладок, начиная с {@code scroll}
     * (при необходимости сдвинутое, чтобы активная вкладка была видна), а
     * {@link TabStrip#hiddenLeft()} / {@link TabStrip#hiddenRight()} говорят, что
     * за краем полосы остались ещё вкладки. Активная вкладка не пропадает даже в
     * совсем узком окне: она всё равно попадает в полосу и обрезается рендером по
     * границе окна.</p>
     *
     * @param widths        ширина каждой вкладки в пикселях (без зазора)
     * @param startX        X начала полосы (после имени окна)
     * @param rightEdge     правая граница окна
     * @param selectedIndex индекс активной вкладки
     * @param scroll        желаемый индекс первой видимой вкладки (0 — с начала)
     * @return видимая часть полосы (индексы, X начала и флаги скрытых вкладок)
     */
    public static TabStrip tabStrip(int[] widths, int startX, int rightEdge,
                                    int selectedIndex, int scroll) {
        int n = widths == null ? 0 : widths.length;
        if (n == 0) return new TabStrip(0, 0, startX, false, false);

        int avail = rightEdge - startX;
        if (avail <= 0) return new TabStrip(0, 0, startX, false, true);

        long total = 0;
        for (int w : widths) total += Math.max(0, w);
        total += (long) TAB_GAP * (n - 1);
        if (total <= avail) return new TabStrip(0, n, startX, false, false);

        int selected = clamp(selectedIndex, 0, n - 1);
        int first = clamp(scroll, 0, n - 1);
        if (selected < first) first = selected;

        TabStrip strip = layoutFrom(widths, startX, rightEdge, first);
        if (selected >= strip.end()) {
            // Активная вкладка не попала в видимую часть — начинаем с неё.
            strip = layoutFrom(widths, startX, rightEdge, selected);
        }
        return strip;
    }

    private static TabStrip layoutFrom(int[] widths, int startX, int rightEdge, int first) {
        int n = widths.length;
        boolean hiddenLeft = first > 0;
        int x = startX + (hiddenLeft ? TAB_ELLIPSIS : 0);
        int end = first;
        for (int i = first; i < n; i++) {
            // Если после вкладки есть ещё — резервируем место под «…» справа.
            int reservedRight = i < n - 1 ? TAB_ELLIPSIS : 0;
            int w = Math.max(0, widths[i]);
            if (x + w > rightEdge - reservedRight) break;
            x += w + TAB_GAP;
            end = i + 1;
        }
        if (end == first) {
            // Ничего не поместилось: активную вкладку всё равно отдаём рендеру,
            // он обрежет её по правой границе окна.
            end = Math.min(n, first + 1);
        }
        return new TabStrip(first, end, startX + (hiddenLeft ? TAB_ELLIPSIS : 0),
                hiddenLeft, end < n);
    }

    /** Ограничивает {@code value} отрезком {@code [min, max]} (пакетный помощник для жестов). */
    static int clamp(int value, int min, int max) {
        return value < min ? min : Math.min(value, max);
    }

    /**
     * Геометрия окна, уже прижатая к экрану ({@link ChatGeometry#place}).
     *
     * <p>{@code y} — по-прежнему расстояние от низа экрана до нижнего края окна,
     * {@code height} — высота в единицах {@code win.height} (умножается на scale
     * при переводе в пиксели).</p>
     */
    public record Placement(int x, int y, int width, int height, double scale) {

        /** Абсолютный Y нижнего края окна. */
        public int bottom(int screenHeight) {
            return screenHeight - y;
        }

        /** Абсолютный Y верхнего края области сообщений. */
        public int top(int screenHeight) {
            return bottom(screenHeight) - (int) (height * scale);
        }

        /** Абсолютный Y шапки окна — на 1px выше области сообщений. */
        public int headerTop(int screenHeight, int headerHeight) {
            return top(screenHeight) - headerHeight - 1;
        }

        /** Прямоугольник шапки {@code [x1,y1,x2,y2]} — зона перетаскивания окна. */
        public int[] titleBar(int screenHeight, int headerHeight) {
            int headerY = headerTop(screenHeight, headerHeight);
            return new int[] { x, headerY, x + width, headerY + headerHeight };
        }

        /** Прямоугольник области сообщений {@code [x1,y1,x2,y2]}. */
        public int[] content(int screenHeight) {
            return new int[] { x, top(screenHeight), x + width, bottom(screenHeight) };
        }

        /** Ширина текстовой области в scaled-пикселях. */
        public int textWidth() {
            return ChatGeometry.textWidth(width, scale);
        }
    }

    /**
     * Видимая часть полосы вкладок: индексы {@code [first, end)} рисуются подряд
     * от {@code startX} с зазором {@link ChatGeometry#TAB_GAP}.
     */
    public record TabStrip(int first, int end, int startX, boolean hiddenLeft, boolean hiddenRight) {
        /** В полосе нет ни одной видимой вкладки. */
        public boolean isEmpty() {
            return end <= first;
        }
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
        /** Тянется хотя бы один край — правый или верхний. */
        public boolean any() {
            return right || top;
        }
    }
}
