package com.wairesd.batmine.batclient.core.physgun;

import java.util.Locale;

/**
 * Правила слайдера редактора положения рук: как значение превращается в позицию
 * ползунка и обратно, с каким шагом оно оседает в настройке и как подписывается.
 *
 * <p>Шаг выбран по диапазону: у слайдера fov максимум 120 — значит градусы целые,
 * у смещений максимум 1 — значит сотые блока. Правило было одинаковое в обеих
 * версиях и здесь оно тоже одно.</p>
 */
public final class SliderValue {

    /** Выше этого максимума слайдер считает градусы, а не доли блока. */
    public static final double DEGREE_SLIDER_MAX = 2;

    private SliderValue() {
    }

    /** Позиция ползунка от 0 до 1; значение зажимается в диапазон. */
    public static double toSlider(double v, double min, double max) {
        return (clamp(v, min, max) - min) / (max - min);
    }

    /** Реальное значение по позиции ползунка: fov целыми градусами, смещения — сотыми блока. */
    public static double fromSlider(double value, double min, double max) {
        double v = min + value * (max - min);
        return isDegree(max) ? Math.round(v) : Math.round(v * 100) / 100.0;
    }

    /** Подпись значения: до {@link BeamMath#FOV_MIN} градусов — «как в игре». */
    public static String format(double v, double max) {
        if (!isDegree(max)) {
            return String.format(Locale.ROOT, "%.2f", v);
        }
        return v < BeamMath.FOV_MIN ? "как в игре" : String.format(Locale.ROOT, "%.0f", v);
    }

    /** Градусный ли слайдер (fov), а не слайдер смещения в блоках. */
    public static boolean isDegree(double max) {
        return max > DEGREE_SLIDER_MAX;
    }

    public static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
