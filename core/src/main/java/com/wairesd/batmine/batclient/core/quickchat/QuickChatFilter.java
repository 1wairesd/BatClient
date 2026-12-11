package com.wairesd.batmine.batclient.core.quickchat;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;

/**
 * Фильтр и окно прокрутки списка биндов в редакторе.
 *
 * <p>Решение «попадает ли строка под поиск» и арифметика видимого окна были
 * скопированы в оба экрана; здесь они один раз. Виджеты, шрифты и цвета —
 * по-прежнему версионные (§2: UI не уезжает в ядро).</p>
 */
public final class QuickChatFilter {

    private QuickChatFilter() {}

    /**
     * Строка попадает под запрос: совпадение подстроки в команде или в имени бинда.
     * Пустой запрос оставляет все строки; неназначенный бинд по имени не ищется
     * (прежнее условие {@code key < 0 ? "" : ...}).
     */
    public static boolean matches(String query, String command, int code, String bindName) {
        String q = trimLower(query);
        if (q.isEmpty()) return true;
        String cmd = command == null ? "" : command.toLowerCase();
        String key = BindCode.isUnset(code) || bindName == null ? "" : bindName.toLowerCase();
        return cmd.contains(q) || key.contains(q);
    }

    /** Индексы биндов, попавших под запрос (порядок — как в списке). */
    public static List<Integer> filter(List<QuickChatBind> binds, String query, IntFunction<String> bindName) {
        List<Integer> out = new ArrayList<>();
        String q = trimLower(query);
        for (int i = 0; i < binds.size(); i++) {
            QuickChatBind bind = binds.get(i);
            if (q.isEmpty()) {
                out.add(i);
                continue;
            }
            if (matches(query, bind.command(), bind.code(),
                    BindCode.isUnset(bind.code()) ? null : bindName.apply(i))) {
                out.add(i);
            }
        }
        return out;
    }

    /** Последний допустимый сдвиг окна. */
    public static int maxScroll(int rows, int visibleRows) {
        return Math.max(0, rows - visibleRows);
    }

    /** Ограничивает прокрутку концом списка (прежний clamp в recomputeFilter). */
    public static int clampScroll(int offset, int rows, int visibleRows) {
        int max = maxScroll(rows, visibleRows);
        return offset > max ? max : offset;
    }

    /** Последний индекс видимого окна (исключительно). */
    public static int windowEnd(int offset, int rows, int visibleRows) {
        return Math.min(offset + visibleRows, rows);
    }

    private static String trimLower(String s) {
        return s == null ? "" : s.trim().toLowerCase();
    }
}
