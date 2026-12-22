package com.wairesd.batmine.batclient.core.quickchat;

/**
 * Адаптивная геометрия окна «Бинды» (редактор quick-chat биндов).
 *
 * <p>Раньше панель имела жёсткий размер 500×425: на окне с большим масштабом
 * интерфейса она не помещалась по высоте, а на узком экране вылезала по ширине.
 * {@link #fit} ужимает ширину под экран и сам выбирает число видимых строк
 * списка (от одной до {@link #MAX_ROWS}), так что панель целиком остаётся на
 * экране и восстанавливает прежний вид, когда места снова хватает. Вся
 * арифметика — здесь, экраны обеих версий только рисуют виджеты в готовых
 * координатах (§2).</p>
 */
public final class QuickChatLayout {

    /** Ширина панели, когда экран её вмещает (прежняя константа W). */
    public static final int MAX_WIDTH = 500;
    /** Зазор от панели до краёв экрана. */
    public static final int SCREEN_MARGIN = 8;
    /** Сколько строк списка показывается на большом экране (прежняя VISIBLE_ROWS). */
    public static final int MAX_ROWS = 8;

    private static final int PAD = 12;
    private static final int HEADER_HEIGHT = 44;
    private static final int SEARCH_HEIGHT = 28;
    private static final int FOOTER_HEIGHT = 72;
    private static final int ROW_HEIGHT = 32;

    private static final int SEARCH_FIELD_HEIGHT = 18;
    private static final int SEARCH_ICON_INSET = 16;
    private static final int BUTTON_HEIGHT = 20;
    private static final int ROW_TEXT_INSET = 6;
    private static final int KEY_WIDTH = 64;
    private static final int REP_WIDTH = 22;
    private static final int DEL_WIDTH = 22;
    private static final int GAP = 4;
    private static final int ADD_WIDTH = 130;
    private static final int SMALL_BUTTON = 20;
    private static final int SAVE_WIDTH = 108;
    private static final int SCROLL_UP_INSET = 44;
    private static final int SCROLL_DOWN_INSET = 22;
    private static final int INTERVAL_TOP_INSET = 22;
    private static final int SAVE_TOP_INSET = 46;
    private static final int INTERVAL_MINUS_DX = 150;
    private static final int INTERVAL_PLUS_DX = 212;
    private static final int INTERVAL_VALUE_DX = 192;
    private static final int INTERVAL_RATE_DX = 236;
    /** Запас под подпись «≈ 20.0/сек» в стандартном шрифте. */
    private static final int RATE_RESERVE = 64;
    /** Дальше блок интервала сдвигать нельзя — упрётся в подпись слева. */
    private static final int INTERVAL_MAX_SHIFT = 44;
    private static final int HEADER_TEXT_INSET = 16;
    /** Высота панели без строк списка: шапка, поиск, отступы и подвал. */
    private static final int CHROME_HEIGHT =
            HEADER_HEIGHT + 1 + SEARCH_HEIGHT + PAD + PAD + FOOTER_HEIGHT;

    private final int screenWidth;
    private final int screenHeight;
    private final int x;
    private final int y;
    private final int width;
    private final int height;
    private final int visibleRows;
    private final int intervalShift;

    private QuickChatLayout(int screenWidth, int screenHeight, int x, int y,
                            int width, int height, int visibleRows, int intervalShift) {
        this.screenWidth = screenWidth;
        this.screenHeight = screenHeight;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.visibleRows = visibleRows;
        this.intervalShift = intervalShift;
    }

    /**
     * Считает макет панели под размер экрана.
     *
     * @param screenWidth  ширина экрана в масштабированных пикселях
     * @param screenHeight высота экрана в масштабированных пикселях
     * @return макет, панель которого помещается в экран (на очень низком экране
     *         панель не бывает ниже одной строки списка)
     */
    public static QuickChatLayout fit(int screenWidth, int screenHeight) {
        int sw = Math.max(0, screenWidth);
        int sh = Math.max(0, screenHeight);
        int width = Math.min(MAX_WIDTH, Math.max(0, sw - SCREEN_MARGIN * 2));
        int rows = Math.max(1, Math.min(MAX_ROWS,
                (sh - SCREEN_MARGIN * 2 - CHROME_HEIGHT) / ROW_HEIGHT));
        int height = CHROME_HEIGHT + rows * ROW_HEIGHT;
        // На большом экране формула совпадает с прежними px()/py().
        int x = sw / 2 - width / 2;
        int y = Math.max(0, sh / 2 - height / 2);
        // Блок «Интервал спама» сдвигается влево, если подпись «≈ N/сек» не
        // помещается на узкой панели.
        int rateEnd = PAD + INTERVAL_RATE_DX + RATE_RESERVE;
        int shift = Math.max(0, Math.min(INTERVAL_MAX_SHIFT, rateEnd - (width - PAD)));
        return new QuickChatLayout(sw, sh, x, y, width, height, rows, shift);
    }

    /** Размер экрана, под который посчитан макет: по нему экран понимает, что пора пересчитать. */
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

    /** Сколько строк списка видно одновременно; не меньше одной и не больше {@link #MAX_ROWS}. */
    public int visibleRows() { return visibleRows; }

    /** X левого края содержимого (панель плюс внутренний отступ). */
    public int contentLeft() { return x + PAD; }
    /** X правого края содержимого. */
    public int contentRight() { return x + width - PAD; }
    /** Центр панели по горизонтали. */
    public int centerX() { return x + width / 2; }

    /** Нижняя граница шапки: на ней разделитель, сразу под ней строка поиска. */
    public int headerBottom() { return y + HEADER_HEIGHT; }
    /** Ширина, доступная тексту шапки (заголовок и подсказка). */
    public int headerTextWidth() { return Math.max(0, width - HEADER_TEXT_INSET * 2); }
    /** X заголовка и подсказки в шапке. */
    public int titleX() { return x + HEADER_TEXT_INSET; }
    /** Y заголовка в шапке. */
    public int titleY() { return y + 12; }
    /** Y подсказки под заголовком. */
    public int subtitleY() { return y + 26; }

    /** X поля поиска (правее иконки). */
    public int searchX() { return x + PAD + SEARCH_ICON_INSET; }
    /** Y поля поиска внутри строки поиска. */
    public int searchY() { return headerBottom() + 1 + (SEARCH_HEIGHT - SEARCH_FIELD_HEIGHT) / 2; }
    /** Ширина поля поиска. */
    public int searchWidth() { return Math.max(0, width - PAD * 2 - SEARCH_ICON_INSET); }
    /** Высота поля поиска. */
    public int searchFieldHeight() { return SEARCH_FIELD_HEIGHT; }
    /** Верх фона строки поиска. */
    public int searchBoxTop() { return headerBottom() + 1 + 3; }
    /** Низ фона строки поиска. */
    public int searchBoxBottom() { return headerBottom() + 1 + SEARCH_HEIGHT - 3; }
    /** X иконки поиска. */
    public int searchIconX() { return contentLeft() + 3; }
    /** Y иконки поиска. */
    public int searchIconY() { return headerBottom() + 1 + (SEARCH_HEIGHT - 8) / 2; }

    /** Верх области списка (под строкой поиска). */
    public int listTop() { return headerBottom() + 1 + SEARCH_HEIGHT + PAD; }
    /** Высота видимой области списка под текущее число строк. */
    public int listAreaHeight() { return visibleRows * ROW_HEIGHT; }
    /** Верх подвала: список закончен. */
    public int footerTop() { return listTop() + listAreaHeight() + PAD; }

    /** Верх фона строки списка (нумерация с нуля — видимые строки). */
    public int rowY(int row) { return listTop() + row * ROW_HEIGHT; }
    /** Низ фона строки списка (между строками зазор 2px). */
    public int rowBackgroundBottom(int row) { return rowY(row) + ROW_HEIGHT - 2; }
    /** Верх виджетов строки (кнопка бинда, поле команды, повтор, удаление). */
    public int rowWidgetY(int row) { return rowY(row) + ROW_TEXT_INSET; }

    /** X кнопки бинда. */
    public int keyX() { return contentLeft(); }
    /** Ширина кнопки бинда. */
    public int keyWidth() { return KEY_WIDTH; }
    /** X поля команды. */
    public int fieldX() { return keyX() + KEY_WIDTH + GAP; }
    /** Ширина поля команды: всё оставшееся место строки под фиксированные кнопки. */
    public int fieldWidth() {
        return Math.max(0, width - PAD * 2 - KEY_WIDTH - GAP - REP_WIDTH - GAP - DEL_WIDTH - GAP);
    }
    /** X кнопки повтора. */
    public int repX() { return fieldX() + fieldWidth() + GAP; }
    /** Ширина кнопки повтора. */
    public int repWidth() { return REP_WIDTH; }
    /** X кнопки удаления. */
    public int delX() { return repX() + REP_WIDTH + GAP; }
    /** Ширина кнопки удаления. */
    public int delWidth() { return DEL_WIDTH; }
    /** Высота кнопок и полей в строках и подвале. */
    public int buttonHeight() { return BUTTON_HEIGHT; }

    /** Ширина кнопки «+ Добавить бинд». */
    public int addButtonWidth() { return ADD_WIDTH; }
    /** Ширина кнопок прокрутки «▲»/«▼» и «−»/«+». */
    public int scrollButtonWidth() { return SMALL_BUTTON; }
    /** Ширина кнопки «Сохранить». */
    public int saveButtonWidth() { return SAVE_WIDTH; }
    /** X кнопки «▲» (у правого края подвала). */
    public int scrollUpX() { return x + width - PAD - SCROLL_UP_INSET; }
    /** X кнопки «▼» (правее «▲»; отступ совпадает с прежним макетом). */
    public int scrollDownX() { return x + width - PAD - SCROLL_DOWN_INSET; }

    /** Верх строки «Интервал спама» (кнопки «−»/«+» и подписи). */
    public int intervalRowY() { return footerTop() + INTERVAL_TOP_INSET; }
    /** X кнопки «−» (блок сдвинут влево, если подписи не помещаются). */
    public int intervalMinusX() { return contentLeft() + INTERVAL_MINUS_DX - intervalShift; }
    /** X кнопки «+». */
    public int intervalPlusX() { return contentLeft() + INTERVAL_PLUS_DX - intervalShift; }
    /** Центр подписи значения между «−» и «+». */
    public int intervalValueX() { return contentLeft() + INTERVAL_VALUE_DX - intervalShift; }
    /** X подписи «≈ N/сек» справа от «+». */
    public int intervalRateX() { return contentLeft() + INTERVAL_RATE_DX - intervalShift; }

    /** X кнопки «Сохранить» (по центру панели). */
    public int saveX() { return centerX() - SAVE_WIDTH / 2; }
    /** Y кнопки «Сохранить» (нижняя строка подвала). */
    public int saveY() { return footerTop() + SAVE_TOP_INSET; }
}
