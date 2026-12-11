package com.wairesd.batmine.batclient.core.ui;

/**
 * Геометрия панели настроек (§11, «layout»). Один расчёт положений для всех
 * экранов мода: панель центрирована, сверху шапка, снизу подвал, слева —
 * необязательная колонка (навигация или список окон).
 *
 * <p>Формулы перенесены дословно: {@link #contentX()}/{@link #contentW()} — это
 * прежние {@code contentX()/contentW()} из двух копий {@code BatClientScreen} и
 * {@code detX()/detW()} из двух копий {@code ChatSettingsScreen};
 * {@link #contentLeft()}/{@link #contentInnerW()} — прежние {@code px() + PAD} и
 * {@code W - PAD * 2} из {@code ChatFeaturesScreen}. Числа экрана (ширины, высоты,
 * отступы) остаются у экранов: они описывают конкретный макет, а не правило.</p>
 */
public final class PanelLayout {

    private final int screenW;
    private final int screenH;
    private final int x;
    private final int y;
    private final int width;
    private final int height;
    private final int headerH;
    private final int footerH;
    private final int pad;
    private final int sideW;

    /**
     * @param screenW ширина экрана ({@code this.width})
     * @param screenH высота экрана ({@code this.height})
     * @param width   ширина панели
     * @param height  высота панели
     * @param headerH высота шапки
     * @param footerH высота подвала
     * @param pad     внутренний отступ
     * @param sideW   ширина левой колонки (0 — колонки нет)
     */
    public PanelLayout(int screenW, int screenH, int width, int height,
                       int headerH, int footerH, int pad, int sideW) {
        this.screenW = screenW;
        this.screenH = screenH;
        this.x = screenW / 2 - width / 2;
        this.y = screenH / 2 - height / 2;
        this.width = width;
        this.height = height;
        this.headerH = headerH;
        this.footerH = footerH;
        this.pad = pad;
        this.sideW = sideW;
    }

    public int x()      { return x; }
    public int y()      { return y; }
    /** Размер экрана, на котором посчитан макет: по нему проверяют, не пора ли пересчитать. */
    public int screenW() { return screenW; }
    public int screenH() { return screenH; }
    public int width()  { return width; }
    public int height() { return height; }
    public int pad()    { return pad; }
    public int right()  { return x + width; }
    public int bottom() { return y + height; }

    /** Левый край с внутренним отступом — куда ставят заголовки и текст. */
    public int left() { return x + pad; }

    // ── Область контента (правее колонки, между шапкой и подвалом) ────────────
    public int contentX() { return x + sideW; }
    public int contentW() { return width - sideW; }
    public int contentY() { return y + headerH; }
    public int contentH() { return height - headerH - footerH; }
    public int contentLeft()   { return contentX() + pad; }
    public int contentTop()    { return contentY() + pad; }
    public int contentInnerW() { return contentW() - pad * 2; }
    /** Высота видимой области контента без отступов. */
    public int contentVisibleH() { return contentH() - pad * 2; }

    /** Граница шапки: разделитель рисуется на {@code headerBottom()}. */
    public int headerBottom() { return y + headerH; }
    /** Верхняя граница подвала. */
    public int footerTop() { return y + height - footerH; }

    /** Кнопка по центру панели. */
    public int centeredX(int widgetW) { return x + width / 2 - widgetW / 2; }

    /** Кнопка, прижатая к правому краю с отступом {@code pad}. */
    public int rightInsetX(int widgetW) { return x + width - pad - widgetW; }

    /** Строка заданной высоты, вертикально центрированная в подвале. */
    public int footerButtonY(int widgetH) { return footerTop() + (footerH - widgetH) / 2; }
}
