package com.wairesd.batmine.batclient.core.ui;

/**
 * Адаптивная геометрия экрана «Фичи чата».
 *
 * <p>Панель по-прежнему центрирована, но на маленьком экране или при большом
 * масштабе интерфейса сужается под ширину экрана, а число видимых строк списка
 * подстраивается под высоту (от 1 до 10). На большом экране формулы совпадают
 * с прежними: 340×356, 10 строк, {@code x = screenW / 2 - W / 2},
 * {@code y = screenH / 2 - H / 2}. Если строк больше, чем помещается, экран
 * показывает окно строк по смещению прокрутки.</p>
 */
public final class ChatFeaturesLayout {

    public static final int MAX_WIDTH = 340;
    public static final int MAX_ROWS = 10;

    private static final int SCREEN_MARGIN = 8;
    private static final int PAD = 12;
    private static final int HEADER_HEIGHT = 34;
    private static final int FOOTER_HEIGHT = 32;
    private static final int ROW_HEIGHT = 26;
    private static final int BUTTON_HEIGHT = 20;
    private static final int INDENT = 12;
    private static final int CLOSE_WIDTH = 84;
    /** Нижний зазор под последней строкой списка (входил в прежнюю высоту 356). */
    private static final int BOTTOM_EXTRA = 6;
    /** Оформление панели без строк списка: шапка, подвал, отступы и зазор. */
    private static final int CHROME_HEIGHT =
            HEADER_HEIGHT + FOOTER_HEIGHT + PAD * 2 + BOTTOM_EXTRA;

    private final int screenWidth;
    private final int screenHeight;
    private final int x;
    private final int y;
    private final int width;
    private final int height;
    private final int visibleRows;

    private ChatFeaturesLayout(int screenWidth, int screenHeight, int x, int y,
                               int width, int height, int visibleRows) {
        this.screenWidth = screenWidth;
        this.screenHeight = screenHeight;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.visibleRows = visibleRows;
    }

    /**
     * Считает макет панели под размер экрана.
     *
     * @param screenWidth  ширина экрана в масштабированных пикселях
     * @param screenHeight высота экрана в масштабированных пикселях
     * @return макет, панель которого помещается в экран (на очень низком экране
     *         панель не бывает ниже одной строки списка)
     */
    public static ChatFeaturesLayout fit(int screenWidth, int screenHeight) {
        int sw = Math.max(0, screenWidth);
        int sh = Math.max(0, screenHeight);
        int width = Math.min(MAX_WIDTH, Math.max(0, sw - SCREEN_MARGIN * 2));
        int rows = Math.max(1, Math.min(MAX_ROWS,
                (sh - SCREEN_MARGIN * 2 - CHROME_HEIGHT) / ROW_HEIGHT));
        int height = CHROME_HEIGHT + rows * ROW_HEIGHT;
        // На большом экране формулы совпадают с прежними px()/py().
        int x = sw / 2 - width / 2;
        int y = Math.max(0, sh / 2 - height / 2);
        return new ChatFeaturesLayout(sw, sh, x, y, width, height, rows);
    }

    /** Ширина экрана, под которую посчитан макет. */
    public int screenWidth() { return screenWidth; }
    /** Высота экрана, под которую посчитан макет. */
    public int screenHeight() { return screenHeight; }

    /** Левый край панели на экране. */
    public int x() { return x; }
    /** Верхний край панели на экране. */
    public int y() { return y; }
    /** Ширина панели: не больше {@link #MAX_WIDTH} и не шире экрана без полей. */
    public int width() { return width; }
    /** Высота панели: оформление плюс видимые строки списка. */
    public int height() { return height; }

    /** Сколько строк списка видно одновременно: от 1 до {@link #MAX_ROWS}. */
    public int visibleRows() { return visibleRows; }

    /** X заголовка и левого края содержимого. */
    public int contentLeft() { return x + PAD; }
    /** Ширина содержимого панели (между внутренними отступами). */
    public int contentInnerWidth() { return Math.max(0, width - PAD * 2); }
    /** Нижняя граница шапки: на ней разделитель. */
    public int headerBottom() { return y + HEADER_HEIGHT; }
    /** X заголовка в шапке. */
    public int titleX() { return x + PAD; }
    /** Y заголовка в шапке. */
    public int titleY() { return y + 12; }

    /** Верх первой видимой строки списка. */
    public int listTop() { return y + HEADER_HEIGHT + PAD; }
    /** Высота строки списка (шаг между строками). */
    public int rowHeight() { return ROW_HEIGHT; }
    /** Высота кнопки строки и кнопки «Закрыть». */
    public int buttonHeight() { return BUTTON_HEIGHT; }
    /** Вертикальный отступ для вложенной строки (формат, вложенные опции пинга). */
    public int indent() { return INDENT; }

    /** Y строки списка по её номеру среди видимых строк (с нуля). */
    public int rowY(int visibleRow) { return listTop() + visibleRow * ROW_HEIGHT; }
    /** X кнопки строки: вложенная сдвинута вправо на {@link #indent()}. */
    public int rowX(boolean indented) { return contentLeft() + (indented ? INDENT : 0); }
    /** Ширина кнопки строки: вложенная уже на {@link #indent()}. */
    public int rowWidth(boolean indented) {
        return Math.max(0, contentInnerWidth() - (indented ? INDENT : 0));
    }

    /** Верх подвала: под ним только кнопка «Закрыть». */
    public int footerTop() { return y + height - FOOTER_HEIGHT; }
    /** X кнопки «Закрыть» (по центру панели). */
    public int closeX() { return x + width / 2 - CLOSE_WIDTH / 2; }
    /** Y кнопки «Закрыть» (по центру подвала). */
    public int closeY() { return footerTop() + (FOOTER_HEIGHT - BUTTON_HEIGHT) / 2; }
    /** Ширина кнопки «Закрыть». */
    public int closeWidth() { return CLOSE_WIDTH; }

    /** X полосы прокрутки (2px у правого края содержимого). */
    public int scrollbarX() { return contentLeft() + contentInnerWidth() - 2; }
    /** Верх полосы прокрутки: совпадает с верхом списка. */
    public int scrollbarTop() { return listTop(); }
    /** Высота полосы прокрутки: от первой строки до низа последней кнопки. */
    public int scrollbarHeight() { return visibleRows * ROW_HEIGHT - (ROW_HEIGHT - BUTTON_HEIGHT); }

    /** Максимальное смещение прокрутки списка строк; не меньше нуля. */
    public int maxScroll(int totalRows) {
        return Math.max(0, totalRows - visibleRows);
    }

    /** Ограничивает смещение прокрутки началом и концом списка. */
    public int clampScroll(int scroll, int totalRows) {
        return Math.max(0, Math.min(scroll, maxScroll(totalRows)));
    }

    /** Последний индекс видимого окна строк (исключительно). */
    public int windowEnd(int scroll, int totalRows) {
        return Math.min(Math.max(0, scroll) + visibleRows, totalRows);
    }
}
