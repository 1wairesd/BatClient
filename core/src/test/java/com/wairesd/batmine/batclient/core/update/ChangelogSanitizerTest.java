package com.wairesd.batmine.batclient.core.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ChangelogSanitizerTest {

    @Test
    void nullAndEmptyBecomeEmpty() {
        assertEquals("", ChangelogSanitizer.sanitizeChangelog(null));
        assertEquals("", ChangelogSanitizer.sanitizeChangelog(""));
        assertEquals("", ChangelogSanitizer.sanitizeTitle(null));
        assertEquals("", ChangelogSanitizer.sanitizeTitle("   "));
    }

    @Test
    void removesFormattingControlAndInvisibleCharacters() {
        String sanitized = ChangelogSanitizer.sanitizeChangelog("§cКрасный§r\u0000\u0007\u200B\u202E текст");
        assertFalse(sanitized.contains("§"));
        assertFalse(sanitized.contains("\u0000"));
        assertFalse(sanitized.contains("\u200B"));
        assertFalse(sanitized.contains("\u202E"));
        assertTrue(sanitized.contains("Красный"));
        assertTrue(sanitized.contains("текст"));
    }

    @Test
    void normalizesNewlinesTabsAndRepeatedSpaces() {
        assertEquals("a  b", ChangelogSanitizer.sanitizeChangelog("a\tb"));
        assertEquals("a b", ChangelogSanitizer.sanitizeChangelog("a     b"));
        assertEquals("a\nb", ChangelogSanitizer.sanitizeChangelog("a\r\nb\r"));
        assertEquals("a\n\nb", ChangelogSanitizer.sanitizeChangelog("a\n\n\n\nb"));
        assertEquals("a\nb", ChangelogSanitizer.sanitizeChangelog("\n\n  a  \n  b  \n\n"));
    }

    @Test
    void truncatesOversizedChangelogToLimit() {
        String raw = "x".repeat(ChangelogSanitizer.MAX_CHANGELOG_CHARS + 500);
        String sanitized = ChangelogSanitizer.sanitizeChangelog(raw);
        assertEquals(ChangelogSanitizer.MAX_CHANGELOG_CHARS, sanitized.length());
        assertTrue(sanitized.endsWith("..."));
    }

    @Test
    void titleIsSingleLineAndBounded() {
        String title = ChangelogSanitizer.sanitizeTitle("Первая\nВторая\r\nТретья");
        assertEquals("Первая Вторая Третья", title);
        assertFalse(title.contains("\n"));

        String longTitle = ChangelogSanitizer.sanitizeTitle("a".repeat(ChangelogSanitizer.MAX_TITLE_CHARS + 20));
        assertEquals(ChangelogSanitizer.MAX_TITLE_CHARS, longTitle.length());
    }

    @Test
    void keepsOrdinaryCyrillicAndEmojiFreeSymbols() {
        String raw = "Добавлено: кнопка «Проверить обновления» — 100% безопасно (v1.1.0).";
        assertEquals(raw, ChangelogSanitizer.sanitizeChangelog(raw));
        assertEquals(raw, ChangelogSanitizer.sanitizeTitle(raw));
    }
}
