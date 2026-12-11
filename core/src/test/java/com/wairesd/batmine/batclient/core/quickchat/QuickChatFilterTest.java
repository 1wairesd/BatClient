package com.wairesd.batmine.batclient.core.quickchat;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Поиск по списку биндов и арифметика окна прокрутки — против прежнего
 * {@code QuickChatScreen.recomputeFilter}.
 */
class QuickChatFilterTest {

    /** Таблица имен как в прежнем экране: по индексу слота, а не по коду. */
    private static IntFunction<String> nameByIndex(final int[] codes) {
        return index -> switch (codes[index]) {
            case -1 -> "—";
            case 16 -> "Q";
            case 17 -> "W";
            case 18 -> "E";
            case 2000 -> "ЛКМ";
            case 2001 -> "ПКМ";
            case 3001 -> "КОЛЕСО ↑";
            case 3002 -> "КОЛЕСО ↓";
            default -> "#" + codes[index];
        };
    }

    private static List<QuickChatBind> binds(List<String> commands, int[] codes) {
        List<QuickChatBind> out = new ArrayList<>();
        for (int i = 0; i < commands.size(); i++) {
            out.add(new QuickChatBind(commands.get(i), codes[i], false));
        }
        return out;
    }

    private static List<Integer> legacy(List<String> commands, int[] codes, String query) {
        List<Integer> keys = new ArrayList<>();
        for (int code : codes) keys.add(code);
        return LegacyQuickChatBaseline.legacyRecomputeFilter(commands, keys, query, nameByIndex(codes));
    }

    @Test
    void filterMatchesLegacyOnEveryQuery() {
        List<String> commands = List.of("/home", "  ", "Привет МИР", "/TP 1 2 3", "/tp");
        int[] codes = { 16, -1, 2001, 3001, 18 };
        String[] queries = { "", " ", "  ", "/ho", "ПРИВ", "прив", "Мир", "q", "Q", "E", "ЛКМ", "ПКМ",
                             "колесо", "КОЛЕСО ↑", "#", "—", "-1", "3001", "нет", "/", "tp", " TP " };

        List<Integer> expectedAll = legacy(commands, codes, "");
        assertEquals(List.of(0, 1, 2, 3, 4), expectedAll, "пустой запрос оставляет все строки");

        for (String query : queries) {
            List<Integer> expected = legacy(commands, codes, query);
            List<Integer> actual = QuickChatFilter.filter(binds(commands, codes), query,
                    index -> nameByIndex(codes).apply(index));
            assertEquals(expected, actual, "запрос «" + query + "»");
        }
    }

    @Test
    void unsetBindIsNotSearchableByName() {
        List<String> commands = List.of("привет");
        int[] codes = { BindCode.UNSET };
        // «—» — имя неназначенного бинда; прежний код искал его только в команде
        assertFalse(QuickChatFilter.matches("—", "привет", BindCode.UNSET, "—"));
        assertTrue(QuickChatFilter.matches("—", "— черта", BindCode.UNSET, "—"));
        assertEquals(List.of(), QuickChatFilter.filter(binds(commands, codes), "—", index -> "—"));
        assertEquals(List.of(0), QuickChatFilter.filter(binds(commands, codes), "", index -> "—"));
    }

    @Test
    void matchingIsSubstringCaseInsensitiveAndTrimmed() {
        assertTrue(QuickChatFilter.matches("  HOME ", "/HomePage", 16, "Q"));
        assertTrue(QuickChatFilter.matches("прив", "Привет", 16, "Q"));
        assertTrue(QuickChatFilter.matches("w", "что-то", 17, "W"));
        assertFalse(QuickChatFilter.matches("x", "что-то", 17, "W"));
        assertTrue(QuickChatFilter.matches(null, "что-то", 17, "W"), "null-запрос = без фильтра");
        assertTrue(QuickChatFilter.matches("w", null, 17, "W"), "пустая команда ищется по имени");
        assertFalse(QuickChatFilter.matches("x", null, 17, null), "пустые поля не должны падать");
        assertFalse(QuickChatFilter.matches("x", null, 17, "W"));
    }

    @Test
    void windowArithmeticMatchesLegacy() {
        int rows = LegacyQuickChatBaseline.LEGACY_VISIBLE_ROWS;
        assertEquals(8, rows);
        for (int total = 0; total <= 24; total++) {
            assertEquals(LegacyQuickChatBaseline.legacyMaxScroll(total),
                    QuickChatFilter.maxScroll(total, rows), "строк " + total);
            for (int offset = 0; offset <= 12; offset++) {
                assertEquals(LegacyQuickChatBaseline.legacyClampScroll(offset, total),
                        QuickChatFilter.clampScroll(offset, total, rows), "сдвиг " + offset + " строк " + total);
                int start = LegacyQuickChatBaseline.legacyClampScroll(offset, total);
                assertEquals(LegacyQuickChatBaseline.legacyWindowEnd(start, total),
                        QuickChatFilter.windowEnd(start, total, rows), "окно " + start + "/" + total);
            }
        }
    }

    @Test
    void scrollToBottomMatchesLegacy() {
        // прежний scrollToBottom: scrollOffset = Math.max(0, filtered.size() - VISIBLE_ROWS)
        for (int total = 0; total <= 20; total++) {
            assertEquals(Math.max(0, total - 8), QuickChatFilter.maxScroll(total, 8));
        }
    }
}
