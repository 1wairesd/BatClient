package com.wairesd.batmine.batclient.core.ui;

/**
 * Геометрия строки-переключателя (§11, «виджеты»): размеры тумблера, высота строки,
 * положение бегунка и шаг анимации. Числа перенесены дословно из двух копий
 * {@code BatClientScreen.ModernToggle}.
 *
 * <p>Сам виджет остаётся версионным — он наследует {@code AbstractWidget}/
 * {@code ClickableWidget} и вызывает {@code fill}, чего в ядре быть не может
 * ({@code CoreDependencyTest}). Ядро владеет правилами, версия — отрисовкой.</p>
 *
 * <p>Высота строки считается по уже измеренной версии высоте описания: в 26.x это
 * {@code Font.wordWrapHeight}, в 1.21.11 — {@code wrapLines(...).size() * fontHeight}.
 * Размер шрифта ядру не передаётся, чтобы не зависеть от класса текста.</p>
 */
public final class SwitchStyle {

    private SwitchStyle() {}

    public static final int SWITCH_W   = 30;
    public static final int SWITCH_H   = 14;
    /** Промежуток между текстом и тумблером. */
    public static final int SWITCH_GAP = 8;
    /** Внутренний отступ строки слева и справа. */
    public static final int INNER_PAD  = 8;

    public static final int TITLE_TOP_PAD = 8;
    public static final int DESC_GAP      = 2;
    public static final int BOTTOM_PAD    = 7;

    /** Смещение бегунка в выключенном положении и зазор до правого края дорожки. */
    public static final int KNOB_INSET   = 4;
    public static final int KNOB_LEFT    = 3;
    public static final int KNOB_END_GAP = 5;

    /** Скорость подтягивания анимации к цели за кадр. */
    public static final float EASE_RATE = 0.4f;

    /** Ширина текстового блока строки: всё, кроме тумблера, промежутка и отступов. */
    public static int textWidth(int rowW) {
        return rowW - SWITCH_W - SWITCH_GAP - INNER_PAD * 2;
    }

    public static boolean hasDescription(String desc) {
        return desc != null && !desc.isBlank();
    }

    /**
     * Высота строки.
     *
     * @param lineHeight строка текста в пикселях ({@code font.lineHeight})
     * @param descHeight измеренная версиями высота перенесённого описания; 0 — описания нет
     */
    public static int height(int lineHeight, int descHeight) {
        int titleH = TITLE_TOP_PAD + lineHeight;
        return descHeight <= 0 ? titleH + BOTTOM_PAD
                               : titleH + DESC_GAP + descHeight + BOTTOM_PAD;
    }

    /** Верхний y первой строки описания. */
    public static int descY(int rowY, int lineHeight) {
        return rowY + TITLE_TOP_PAD + lineHeight + DESC_GAP;
    }

    public static int trackX(int rowX, int rowW) {
        return rowX + rowW - SWITCH_W - INNER_PAD;
    }

    public static int trackY(int rowY, int rowH) {
        return rowY + (rowH - SWITCH_H) / 2;
    }

    public static int knobSize() {
        return SWITCH_H - KNOB_INSET;
    }

    public static int knobTravel() {
        return SWITCH_W - knobSize() - KNOB_END_GAP;
    }

    public static int knobX(int trackX, float anim) {
        return trackX + KNOB_LEFT + (int) (knobTravel() * anim);
    }

    public static int knobY(int trackY) {
        return trackY + (SWITCH_H - knobSize()) / 2;
    }

    /** Шаг анимации: бегунок подтягивается к цели, перебор за кадр ограничен 1. */
    public static float ease(float anim, boolean on, float delta) {
        float target = on ? 1f : 0f;
        return anim + (target - anim) * Math.min(1f, delta * EASE_RATE);
    }
}
