package com.wairesd.batmine.batclient.core.ui;

/**
 * Адаптивная геометрия главного окна BatClient.
 *
 * <p>На большом экране макет дословно совпадает с прежним: панель 520×360,
 * боковая колонка 130 px, шапка 48 px, подвал 34 px, внутренний отступ 14 px,
 * кнопки разделов идут с шагом 36 px и высотой 28 px, начиная с 22 px ниже
 * шапки, а панель центрируется как {@code screenW / 2 - width / 2} и
 * {@code screenH / 2 - height / 2}.</p>
 *
 * <p>На маленьком экране или при большом масштабе интерфейса панель сужается
 * и укорачивается, чтобы целиком помещаться в экран с полями
 * {@code SCREEN_MARGIN}; боковая колонка не бывает шире половины панели, а
 * кнопки разделов сжимаются по высоте и шагу так, чтобы все пять вкладок
 * оставались выше подвала и строки статуса Discord. Содержимое вкладок при
 * этом прокручивается: видимая область и её высота считаются от фактической
 * высоты панели.</p>
 */
public final class BatClientLayout {

    public static final int MAX_WIDTH = 520;
    public static final int MAX_HEIGHT = 360;

    private static final int SCREEN_MARGIN = 8;
    private static final int SIDEBAR_WIDTH = 130;
    private static final int HEADER_HEIGHT = 48;
    private static final int FOOTER_HEIGHT = 34;
    private static final int PAD = 14;
    private static final int ROW_HEIGHT = 16;

    private static final int NAV_TOP = 22;
    private static final int NAV_PITCH = 36;
    private static final int NAV_HEIGHT = 28;
    private static final int NAV_GAP = 8;
    private static final int NAV_COUNT = 5;
    private static final int NAV_BOTTOM_RESERVE = 22;
    private static final int NAV_SIDE_PAD = 6;

    private final int screenWidth;
    private final int screenHeight;
    private final int x;
    private final int y;
    private final int width;
    private final int height;
    private final int sidebarWidth;
    private final int navTop;
    private final int navPitch;
    private final int navHeight;

    private BatClientLayout(int screenWidth, int screenHeight, int x, int y,
                            int width, int height, int sidebarWidth,
                            int navTop, int navPitch, int navHeight) {
        this.screenWidth = screenWidth;
        this.screenHeight = screenHeight;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.sidebarWidth = sidebarWidth;
        this.navTop = navTop;
        this.navPitch = navPitch;
        this.navHeight = navHeight;
    }

    /**
     * Считает макет главного окна под размер экрана.
     *
     * @param screenWidth  ширина экрана в масштабированных пикселях
     * @param screenHeight высота экрана в масштабированных пикселях
     * @return макет, панель которого помещается в экран (на очень маленьком
     *         экране размеры не уходят в минус)
     */
    public static BatClientLayout fit(int screenWidth, int screenHeight) {
        int sw = Math.max(0, screenWidth);
        int sh = Math.max(0, screenHeight);
        int width = Math.min(MAX_WIDTH, Math.max(0, sw - SCREEN_MARGIN * 2));
        int height = Math.min(MAX_HEIGHT, Math.max(0, sh - SCREEN_MARGIN * 2));
        int sidebarWidth = Math.min(SIDEBAR_WIDTH, width / 2);
        // На большом экране формулы совпадают с прежними px()/py().
        int x = sw / 2 - width / 2;
        int y = Math.max(0, sh / 2 - height / 2);

        int contentH = Math.max(0, height - HEADER_HEIGHT - FOOTER_HEIGHT);
        int navTop = Math.min(NAV_TOP, Math.max(14, contentH / 10));
        int reserve = Math.min(NAV_BOTTOM_RESERVE, Math.max(18, contentH / 8));
        int avail = Math.max(0, contentH - navTop - reserve);
        int navPitch = Math.min(NAV_PITCH, Math.max(9, (avail + NAV_GAP) / NAV_COUNT));
        int navHeight = Math.max(8, Math.min(NAV_HEIGHT, navPitch - NAV_GAP));
        if ((NAV_COUNT - 1) * navPitch + navHeight > avail) {
            navPitch = Math.max(9, (avail - navHeight) / (NAV_COUNT - 1));
        }

        return new BatClientLayout(sw, sh, x, y, width, height, sidebarWidth,
                navTop, navPitch, navHeight);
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
    /** Высота панели: не больше {@link #MAX_HEIGHT} и не выше экрана без полей. */
    public int height() { return height; }
    /** Правый край панели на экране. */
    public int right() { return x + width; }
    /** Нижний край панели на экране. */
    public int bottom() { return y + height; }

    /** Ширина боковой колонки: не больше 130 px и не шире половины панели. */
    public int sidebarWidth() { return sidebarWidth; }

    /** Левый край внутреннего содержимого (панель плюс отступ). */
    public int left() { return x + PAD; }
    /** Нижняя граница шапки: на ней разделитель. */
    public int headerBottom() { return y + HEADER_HEIGHT; }
    /** Верхняя граница подвала. */
    public int footerTop() { return y + height - FOOTER_HEIGHT; }

    // ── Область контента (правее колонки, между шапкой и подвалом) ────────────
    /** Левый край области контента — сразу за боковой колонкой. */
    public int contentX() { return x + sidebarWidth; }
    /** Ширина области контента — всё, что правее боковой колонки. */
    public int contentW() { return width - sidebarWidth; }
    /** Верх области контента — сразу под шапкой. */
    public int contentY() { return y + HEADER_HEIGHT; }
    /** Высота области контента между шапкой и подвалом; не меньше нуля. */
    public int contentH() { return Math.max(0, height - HEADER_HEIGHT - FOOTER_HEIGHT); }
    /** Левый край содержимого с внутренним отступом. */
    public int contentLeft() { return contentX() + PAD; }
    /** Верх содержимого с внутренним отступом. */
    public int contentTop() { return contentY() + PAD; }
    /** Ширина содержимого между внутренними отступами; не меньше нуля. */
    public int contentInnerW() { return Math.max(0, contentW() - PAD * 2); }
    /** Видимая высота содержимого без внутренних отступов; не меньше нуля. */
    public int contentVisibleH() { return Math.max(0, contentH() - PAD * 2); }

    /** Кнопка по центру панели. */
    public int centeredX(int widgetW) { return x + width / 2 - widgetW / 2; }
    /** Кнопка, прижатая к правому краю с внутренним отступом. */
    public int rightInsetX(int widgetW) { return x + width - PAD - widgetW; }
    /** Строка заданной высоты, вертикально центрированная в подвале. */
    public int footerButtonY(int widgetH) { return footerTop() + (FOOTER_HEIGHT - widgetH) / 2; }

    // ── Кнопки разделов в боковой колонке ─────────────────────────────────────
    /** Левый край кнопок разделов (6 px от края панели). */
    public int navX() { return x + NAV_SIDE_PAD; }
    /** Ширина кнопок разделов: колонка без боковых отступов; не меньше нуля. */
    public int navWidth() { return Math.max(0, sidebarWidth - NAV_SIDE_PAD * 2); }
    /** Отступ первой кнопки раздела вниз от шапки. */
    public int navTop() { return navTop; }
    /** Шаг между кнопками разделов. */
    public int navPitch() { return navPitch; }
    /** Высота кнопки раздела. */
    public int navHeight() { return navHeight; }
    /** Верх кнопки раздела по её номеру (с нуля). */
    public int navY(int index) { return y + HEADER_HEIGHT + navTop + index * navPitch; }

    // ── Строка статуса Discord внизу колонки ──────────────────────────────────
    /** Левый край точки статуса Discord. */
    public int discordDotX() { return x + 12; }
    /** Верх точки статуса Discord: чуть выше подвала. */
    public int discordDotY() { return y + height - FOOTER_HEIGHT - 18; }
    /** Максимальная ширина подписи статуса: до правого края колонки. */
    public int discordLabelMaxW() { return Math.max(0, sidebarWidth - 24); }

    // ── Превью биндов на вкладке «Бинды» ──────────────────────────────────────
    /** Верх списка биндов под кнопкой настройки. */
    public int previewListTop() { return contentTop() + 30; }
    /** Высота строки списка биндов. */
    public int rowHeight() { return ROW_HEIGHT; }
    /** Сколько строк биндов помещается в видимую высоту; не меньше нуля. */
    public int previewRows() { return Math.max(0, (contentVisibleH() - 30) / ROW_HEIGHT); }
}
