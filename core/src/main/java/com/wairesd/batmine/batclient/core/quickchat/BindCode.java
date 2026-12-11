package com.wairesd.batmine.batclient.core.quickchat;

/**
 * Единая схема кодирования бинда в один int, чтобы клавиши, кнопки мыши и
 * колёсико не конфликтовали по кодам.
 *
 * <p>Диапазоны одинаковы в обеих версиях:</p>
 *
 * <pre>
 *   -1            = не назначено
 *   0    .. 1999  = клавиатура (код своей платформы как есть — GLFW в 1.21, SDL в 26.x)
 *   2000 .. 2999  = кнопки мыши (MOUSE_BASE + код кнопки своей платформы)
 *   3001          = колёсико вверх
 *   3002          = колёсико вниз
 * </pre>
 *
 * <p>Нумерация <b>внутри</b> клавиатурного и мышиного диапазонов между версиями
 * различается, поэтому таблицы имён клавиш/кнопок и перевод старых GLFW-кодов
 * остаются в версионных {@code BindCodec}; здесь — только сами диапазоны и
 * арифметика кода.</p>
 */
public final class BindCode {

    public static final int UNSET       = -1;
    public static final int MOUSE_BASE  = 2000;
    /** Верхняя граница мышиного диапазона (не включительно). */
    public static final int MOUSE_TOP   = 3000;
    public static final int SCROLL_UP   = 3001;
    public static final int SCROLL_DOWN = 3002;

    /** Сколько кнопок мыши отслеживается: индексы 0..MOUSE_SLOTS-1 (трекер 26.x). */
    public static final int MOUSE_SLOTS = 9;

    /** Имена, не зависящие от платформы (в отличие от таблиц клавиш и кнопок). */
    public static final String UNSET_NAME       = "—";
    public static final String SCROLL_UP_NAME   = "КОЛЕСО ↑";
    public static final String SCROLL_DOWN_NAME = "КОЛЕСО ↓";

    private BindCode() {}

    public static boolean isUnset(int code)  { return code < 0; }
    public static boolean isKey(int code)    { return code >= 0 && code < MOUSE_BASE; }
    public static boolean isMouse(int code)  { return code >= MOUSE_BASE && code < MOUSE_TOP; }
    public static boolean isScroll(int code) { return code == SCROLL_UP || code == SCROLL_DOWN; }

    /** Номер кнопки мыши внутри диапазона — код кнопки платформы. */
    public static int mouseButton(int code)   { return code - MOUSE_BASE; }
    /** Обратная операция: код бинда для кнопки платформы. */
    public static int encodeMouse(int button) { return MOUSE_BASE + button; }

    /**
     * Код бинда по направлению прокрутки колеса: {@code 0} — бинда нет
     * ({@link #UNSET}), иначе вверх или вниз. Всё, что не сравнится с нулём
     * (например, NaN), считается вниз — как в прежнем {@code QuickChatHandler}.
     */
    public static int scrollCode(double vertical) {
        if (vertical == 0) return UNSET;
        return vertical > 0 ? SCROLL_UP : SCROLL_DOWN;
    }

    /**
     * Имя бинда, общее для обеих версий (не назначено / колесо), либо {@code null},
     * если код из клавиатурного или мышиного диапазона — его имя знает только своя версия.
     */
    public static String platformIndependentName(int code) {
        if (isUnset(code)) return UNSET_NAME;
        if (code == SCROLL_UP) return SCROLL_UP_NAME;
        if (code == SCROLL_DOWN) return SCROLL_DOWN_NAME;
        return null;
    }
}
