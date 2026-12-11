package com.wairesd.batmine.batclient.core.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import org.junit.jupiter.api.Test;

/**
 * Характеризация {@link ChatMessage#timestamp(String)} до и после переноса в мемо-кеш
 * форматтера (§13, «создание временных объектов»). Единственный источник истины —
 * прежний код: он каждый раз делал {@code DateTimeFormatter.ofPattern(...)} и при
 * невалидном паттерне падал в {@code HH:mm} ({@link LegacyChatBaseline.Message}).
 * Кеширование не имело права изменить ни одной подписи.
 */
class ChatTimestampTest {

    /**
     * Спорные паттерны из пользовательского ввода: часть конструируется и печатает себя
     * литералом (кириллица — не буква латиницы), часть бросает исключение. Разобраться,
     * какие именно падают, тесту не нужно — вывод сверяется с прежним кодом.
     */
    private static final String[] PATTERNS = {
            "HH:mm", "HH:mm:ss", "H:mm a", "mm:ss", "HH':'''mm", "", " ",
            "невалидный", "HH:HH", "'открыто", "yyyy-MM-dd HH:mm", null,
    };

    /** Заведомо невалидный паттерн — {@code ofPattern} на него бросается. */
    private static final String BROKEN = "'без закрытия";

    @Test
    void everyPatternMatchesLegacyCode() {
        LocalTime at = LocalTime.of(14, 3, 45);
        for (String pattern : PATTERNS) {
            assertEquals(legacy(at).timestamp(pattern), mine(at).timestamp(pattern),
                    "паттерн " + pattern);
        }
    }

    @Test
    void alternatingPatternsDoNotBleedIntoEachOther() {
        LocalTime at = LocalTime.of(9, 8, 7);
        ChatMessage mine = mine(at);
        String hhmm = legacy(at).timestamp("HH:mm");
        String hhmmss = legacy(at).timestamp("HH:mm:ss");
        assertNotEquals(hhmm, hhmmss);

        for (int round = 0; round < 500; round++) {
            assertEquals(hhmm, mine.timestamp("HH:mm"), "раунд " + round + " дал другой формат");
            assertEquals(hhmmss, mine.timestamp("HH:mm:ss"), "чередование перемешала кеш");
        }
    }

    @Test
    void repeatedSamePatternIsStable() {
        ChatMessage mine = mine(LocalTime.of(23, 59, 58));
        String first = mine.timestamp("HH:mm:ss");
        for (int i = 0; i < 5_000; i++) {
            assertEquals(first, mine.timestamp("HH:mm:ss"), "вызов " + i);
        }
    }

    /** Кеш помнит паттерн, а не строку: одно время, разные моменты — разный вывод. */
    @Test
    void formatterIsReusedButResultIsNotCached() {
        ChatMessage mine = mine(LocalTime.of(1, 2, 3));
        String first = mine.timestamp("HH:mm:ss");

        mine.time = LocalTime.of(4, 5, 6);
        String second = mine.timestamp("HH:mm:ss");

        assertEquals("01:02:03", first);
        assertEquals("04:05:06", second);
    }

    /** Неудачный паттерн не должен осесть в кеше как «HH:mm». */
    @Test
    void invalidPatternIsNotRemembered() {
        assertThrows(IllegalArgumentException.class, () -> DateTimeFormatter.ofPattern(BROKEN));
        LocalTime at = LocalTime.of(7, 6, 5);
        ChatMessage mine = mine(at);
        String fallback = legacy(at).timestamp("HH:mm");

        for (int i = 0; i < 3; i++) {
            assertEquals(fallback, mine.timestamp(BROKEN), "повтор " + i);
        }
        // После битого паттерна рабочий обязан остаться рабочим.
        assertEquals(legacy(at).timestamp("mm"), mine.timestamp("mm"));
        // И битый не «заразился» предыдущим успешным.
        assertEquals(fallback, mine.timestamp(BROKEN));
    }

    /** Прежний код при null-времени бросал NPE из catch; мемо не имел права это спрятать. */
    @Test
    void nullTimeThrowsExactlyLikeLegacy() {
        ChatMessage mine = mine(LocalTime.of(12, 0));
        LegacyChatBaseline.Message legacy = legacy(LocalTime.of(12, 0));
        mine.time = null;
        legacy.time = null;

        String mineResult = capture(mine);
        String legacyResult = capture(legacy);

        assertTrue(mineResult.startsWith("<throw:"), "исчезнувшее исключение: " + mineResult);
        assertEquals(legacyResult, mineResult);
    }

    // ── Хелперы ───────────────────────────────────────────────────────────────

    private static ChatMessage mine(LocalTime time) {
        return new ChatMessage("t", "t", 0, time, 0L);
    }

    private static LegacyChatBaseline.Message legacy(LocalTime time) {
        LegacyChatBaseline.Message message = new LegacyChatBaseline.Message("t", 0);
        message.time = time;
        return message;
    }

    private static String capture(ChatMessage m) {
        try {
            return m.timestamp("HH:mm");
        } catch (RuntimeException e) {
            return "<throw:" + e.getClass().getSimpleName() + ">";
        }
    }

    private static String capture(LegacyChatBaseline.Message m) {
        try {
            return m.timestamp("HH:mm");
        } catch (RuntimeException e) {
            return "<throw:" + e.getClass().getSimpleName() + ">";
        }
    }
}
