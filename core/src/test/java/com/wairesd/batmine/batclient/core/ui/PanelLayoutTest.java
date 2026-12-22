package com.wairesd.batmine.batclient.core.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Характеризация layout: {@link PanelLayout} обязан давать ровно те координаты,
 * которые считали приватные {@code px()/py()/contentX()/detX()} трёх экранов в
 * обеих версиях. Константы экранов продублированы здесь как «было», а не как
 * «стало» — они остались у экранов. Главное окно BatClient позже перешло на
 * адаптивный {@link BatClientLayout}, экран «Фичи чата» — на адаптивный
 * {@link ChatFeaturesLayout}; их прежние числа проверяются здесь как историческая
 * формула панели.
 */
class PanelLayoutTest {

    // ── BatClientScreen ───────────────────────────────────────────────────────
    private static final int MAIN_W = 520, MAIN_H = 360, MAIN_HEADER = 48, MAIN_FOOTER = 34,
            MAIN_PAD = 14, MAIN_SIDEBAR = 130;

    // ── ChatFeaturesScreen ────────────────────────────────────────────────────
    private static final int FEAT_W = 340, FEAT_H = 356, FEAT_HEADER = 34, FEAT_FOOTER = 32, FEAT_PAD = 12;

    // ── ChatSettingsScreen ────────────────────────────────────────────────────
    private static final int SET_W = 470, SET_H = 300, SET_HEADER = 34, SET_FOOTER = 32,
            SET_PAD = 10, SET_LIST = 130;

    private static int[] sizes() {
        return new int[] { 0, 1, 427, 640, 854, 1027, 1440, 1920, 2560, 3840 };
    }

    @Test
    @DisplayName("панель BatClientScreen: центр, контент и подвал — как в прежних методах")
    void mainPanelMatchesLegacyFormulas() {
        for (int screenW : sizes()) {
            for (int screenH : sizes()) {
                PanelLayout p = new PanelLayout(screenW, screenH, MAIN_W, MAIN_H,
                        MAIN_HEADER, MAIN_FOOTER, MAIN_PAD, MAIN_SIDEBAR);
                int x = screenW / 2 - MAIN_W / 2;   // прежний px()
                int y = screenH / 2 - MAIN_H / 2;   // прежний py()

                assertEquals(x, p.x(), "px");
                assertEquals(y, p.y(), "py");
                assertEquals(x + MAIN_SIDEBAR, p.contentX(), "contentX");
                assertEquals(MAIN_W - MAIN_SIDEBAR, p.contentW(), "contentW");
                assertEquals(y + MAIN_HEADER, p.contentY(), "contentY");
                assertEquals(MAIN_H - MAIN_HEADER - MAIN_FOOTER, p.contentH(), "contentH");
                assertEquals(x + MAIN_W, p.right());
                assertEquals(y + MAIN_H, p.bottom());
                assertEquals(x + MAIN_SIDEBAR + MAIN_PAD, p.contentLeft(), "cx = contentX + PAD");
                assertEquals(y + MAIN_HEADER + MAIN_PAD, p.contentTop(), "cy = contentY + PAD");
                assertEquals(MAIN_W - MAIN_SIDEBAR - MAIN_PAD * 2, p.contentInnerW(), "tw");
                assertEquals(MAIN_H - MAIN_HEADER - MAIN_FOOTER - MAIN_PAD * 2, p.contentVisibleH(), "visibleH");

                // Кнопка «Закрыть»: x + W / 2 - 44, y + H - FOOTER_H + (FOOTER_H - 20) / 2
                assertEquals(x + MAIN_W / 2 - 44, p.centeredX(88), "центр на 88px");
                assertEquals(y + MAIN_H - MAIN_FOOTER + (MAIN_FOOTER - 20) / 2, p.footerButtonY(20), "кнопка подвала");
            }
        }
    }

    @Test
    @DisplayName("панель без боковой колонки (прежний макет «Фич чата») использует ту же формулу")
    void featuresPanelMatchesLegacyFormulas() {
        for (int screenW : sizes()) {
            for (int screenH : sizes()) {
                PanelLayout p = new PanelLayout(screenW, screenH, FEAT_W, FEAT_H,
                        FEAT_HEADER, FEAT_FOOTER, FEAT_PAD, 0);
                int x = screenW / 2 - FEAT_W / 2;
                int y = screenH / 2 - FEAT_H / 2;

                assertEquals(x + FEAT_PAD, p.left(), "px() + PAD");
                assertEquals(y + FEAT_HEADER + FEAT_PAD, p.contentTop(), "py() + HEADER_H + PAD");
                assertEquals(FEAT_W - FEAT_PAD * 2, p.contentInnerW(), "W - PAD * 2");
                assertEquals(x, p.contentX(), "без колонки контент начинается с панели");
                assertEquals(FEAT_W, p.contentW());
                // «Закрыть»: px() + W / 2 - 42, py() + H - FOOTER_H + 6
                assertEquals(x + FEAT_W / 2 - 42, p.centeredX(84));
                assertEquals(y + FEAT_H - FEAT_FOOTER + 6, p.footerButtonY(20));
            }
        }
    }

    @Test
    @DisplayName("ChatSettingsScreen: detX/detW/cY/cH — это contentX/contentW с колонкой LIST_W")
    void settingsPanelMatchesLegacyFormulas() {
        for (int screenW : sizes()) {
            for (int screenH : sizes()) {
                PanelLayout p = new PanelLayout(screenW, screenH, SET_W, SET_H,
                        SET_HEADER, SET_FOOTER, SET_PAD, SET_LIST);
                int x = screenW / 2 - SET_W / 2;   // px()
                int y = screenH / 2 - SET_H / 2;   // py()

                assertEquals(x + SET_LIST, p.contentX(), "detX");
                assertEquals(SET_W - SET_LIST, p.contentW(), "detW");
                assertEquals(y + SET_HEADER, p.contentY(), "cY");
                assertEquals(SET_H - SET_HEADER - SET_FOOTER, p.contentH(), "cH");
                // dx = detX() + PAD, dy = cY() + PAD, dw = detW() - PAD * 2
                assertEquals(x + SET_LIST + SET_PAD, p.contentLeft());
                assertEquals(y + SET_HEADER + SET_PAD, p.contentTop());
                assertEquals(SET_W - SET_LIST - SET_PAD * 2, p.contentInnerW());
                // «Закрыть»: x + W - 94 при ширине 84 и PAD 10
                assertEquals(x + SET_W - 94, p.rightInsetX(84));
                assertEquals(y + SET_H - SET_FOOTER + (SET_FOOTER - 20) / 2, p.footerButtonY(20));
            }
        }
    }

    @Test
    @DisplayName("нечётные размеры экрана делятся как раньше — целочисленное деление")
    void oddScreenSizesKeepIntegerDivision() {
        PanelLayout p = new PanelLayout(1027, 903, MAIN_W, MAIN_H, MAIN_HEADER, MAIN_FOOTER,
                MAIN_PAD, MAIN_SIDEBAR);
        assertEquals(1027 / 2 - MAIN_W / 2, p.x());
        assertEquals(903 / 2 - MAIN_H / 2, p.y());
    }
}
