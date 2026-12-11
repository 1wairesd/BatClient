package com.wairesd.batmine.batclient.core.render;

/**
 * Режимы скрытия голограмм (§11 убирает дублирование не только внутри GUI):
 * строковые значения {@code hologramOcclusionMode}, их подписи для экрана и цикл
 * переключения. Прежний код держал набор магических строк в восьми местах —
 * по переключателю и паре сравнений в каждую версию.
 *
 * <p>Значения хранятся строкой, как и в {@code batclient.json}: переход на enum
 * сломал бы совместимость конфига (§13). Неизвестное значение не подменяется:
 * {@link #label} для него даёт «Попиксельно», {@link #next} — «LINE», ровно как
 * прежние {@code switch} с {@code default}.</p>
 */
public final class HologramOcclusionMode {

    private HologramOcclusionMode() {}

    /** Проверка по одной строке (ряду) рендера. */
    public static final String LINE  = "LINE";
    /** Целиком по сущности. */
    public static final String WHOLE = "WHOLE";
    /** Попиксельно — решение принимает глубина пикселей. */
    public static final String PIXEL = "PIXEL";

    /** Значение по умолчанию и он же — цель цикла для неизвестного значения. */
    public static final String DEFAULT = LINE;

    public static boolean isLine(String mode) {
        return LINE.equals(mode);
    }

    public static boolean isWhole(String mode) {
        return WHOLE.equals(mode);
    }

    public static boolean isPixel(String mode) {
        return PIXEL.equals(mode);
    }

    /** Подпись для кнопки «Режим: …». */
    public static String label(String mode) {
        if (isLine(mode))  return "Построчно";
        if (isWhole(mode)) return "Целиком";
        return "Попиксельно";
    }

    /** Следующий режим цикла LINE → WHOLE → PIXEL → LINE. */
    public static String next(String mode) {
        if (isLine(mode))  return WHOLE;
        if (isWhole(mode)) return PIXEL;
        return LINE;
    }
}
