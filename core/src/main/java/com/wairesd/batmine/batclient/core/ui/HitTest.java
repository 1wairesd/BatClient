package com.wairesd.batmine.batclient.core.ui;

/**
 * Попадание курсора в элемент (§11, «обработка ввода»). Полоса строк в
 * {@code ChatSettingsScreen} и {@code BatClientScreen} сравнивалась с мышью
 * восьмью инлайновыми условиями на каждую копию экрана; здесь они сведены
 * к двум предикатам с сохранением границ.
 *
 * <p>Границы важны: список окон исторически исключает правый край
 * ({@code mouseX < x + w}), а полоса превью биндов — включает
 * ({@code mouseX <= cx + contentW() - PAD}). {@link #betweenInclusive} оставлен
 * именно для превью, чтобы не сдвинуть область наведения на пиксель.</p>
 */
public final class HitTest {

    private HitTest() {}

    /** {@code from <= v < to}. */
    public static boolean between(double v, int from, int to) {
        return v >= from && v < to;
    }

    /** {@code from <= v <= to} — прежняя полоса превью биндов. */
    public static boolean betweenInclusive(double v, int from, int to) {
        return v >= from && v <= to;
    }

    /** Прямоугольник {@code [x, x + w) × [y, y + h)}. */
    public static boolean inRect(double mx, double my, int x, int y, int w, int h) {
        return between(mx, x, x + w) && between(my, y, y + h);
    }
}
