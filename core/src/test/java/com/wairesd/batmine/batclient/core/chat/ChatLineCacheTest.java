package com.wairesd.batmine.batclient.core.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.lang.ref.WeakReference;
import org.junit.jupiter.api.Test;

/**
 * Кеш разобранных строк (§13): перестроение должно случаться только когда изменились
 * содержимое вкладки, ширина или шрифт, и никогда — из-за прокрутки, тика или подсветки.
 *
 * <p>Эталон — прежний код {@code BatChatRenderer.buildLines}: он каждый кадр заново
 * переносил весь буфер вкладки. Здесь проверяется, что решение об актуальности
 * совпадает с «изменилось ли что-то, от чего зависит перенос».</p>
 */
class ChatLineCacheTest {

    /** Два разных шрифта: перезагрузка ресурсов меняет объект {@code Font}, не трогая ленту. */
    private static final int FONT_A = 0x1111;
    private static final int FONT_B = 0x2222;

    @Test
    void emptyCacheForcesRebuild() {
        ChatLineCache<String> cache = new ChatLineCache<>();
        ChatTab tab = tab();

        assertNull(cache.lines(tab, 100, 0, FONT_A));
        assertEquals(0, cache.size());
    }

    @Test
    void sameContentAndWidthReusesEntry() {
        ChatLineCache<String> cache = new ChatLineCache<>();
        ChatTab tab = tab();
        cache.remember(tab, 100, 0, FONT_A, "лента");

        String first = cache.lines(tab, 100, 0, FONT_A);
        String second = cache.lines(tab, 100, 0, FONT_A);

        assertNotNull(first);
        assertSame(first, second, "без изменений ленты кеш отдаёт тот же список");
        assertEquals("лента", second);
        assertEquals(1, cache.size());
    }

    @Test
    void newMessageInvalidatesEntry() {
        ChatLineCache<String> cache = new ChatLineCache<>();
        ChatTab tab = tab();
        cache.remember(tab, 100, 0, FONT_A, "лента");

        tab.addMessage(new ChatMessage("x", "новое", 1), true, false);

        assertNull(cache.lines(tab, 100, 0, FONT_A), "новое сообщение обязано спросить перенос заново");
        assertEquals(0, cache.size(), "устаревшая запись вычищается, а не копится");
    }

    @Test
    void stackedMessageInvalidatesEntryBecauseTheLineRefreshed() {
        ChatLineCache<String> cache = new ChatLineCache<>();
        ChatTab tab = tab();
        tab.addMessage(new ChatMessage("a", "раз", 1), true, false);
        cache.remember(tab, 100, 0, FONT_A, "лента");

        // Стакание не добавляет строку, но меняет addedTick и счётчик xN — вывод тот изменится.
        tab.addMessage(new ChatMessage("a", "раз", 2), true, true);

        assertNull(cache.lines(tab, 100, 0, FONT_A));
    }

    @Test
    void scrollAndReadStateDoNotInvalidateEntry() {
        ChatLineCache<String> cache = new ChatLineCache<>();
        ChatTab tab = tab();
        tab.addMessage(new ChatMessage("x", "текст", 1), true, false);
        cache.remember(tab, 100, 0, FONT_A, "лента");

        tab.scrollBy(4);
        tab.markRead();
        tab.unread = 7;
        tab.name = "переименована";

        assertNotNull(cache.lines(tab, 100, 0, FONT_A), "прокрутка и счётчики не меняют перенос");
    }

    @Test
    void fontReloadInvalidatesEntry() {
        ChatLineCache<String> cache = new ChatLineCache<>();
        ChatTab tab = tab();
        cache.remember(tab, 100, 0, FONT_A, "лента");

        assertNull(cache.lines(tab, 100, 0, FONT_B), "перезагруженный шрифт считает перенос заново");
    }

    @Test
    void widthChangeInvalidatesEntry() {
        ChatLineCache<String> cache = new ChatLineCache<>();
        ChatTab tab = tab();
        cache.remember(tab, 100, 0, FONT_A, "лента");

        assertNull(cache.lines(tab, 96, 0, FONT_A), "другая ширина — другой перенос");
        cache.remember(tab, 96, 0, FONT_A, "уже");
        assertNull(cache.lines(tab, 96, 12, FONT_A), "префикс времени отъедает место у текста");
    }

    @Test
    void clearForgetsEveryTab() {
        ChatLineCache<String> cache = new ChatLineCache<>();
        cache.remember(tab(), 100, 0, FONT_A, "a");
        cache.remember(tab(), 100, 0, FONT_A, "b");
        assertEquals(2, cache.size());

        cache.clear();

        assertEquals(0, cache.size());
    }

    @Test
    void removedTabDoesNotLeakEntry() throws Exception {
        ChatLineCache<String> cache = new ChatLineCache<>();
        ChatTab doomed = tab();
        WeakReference<ChatTab> ref = new WeakReference<>(doomed);
        cache.remember(doomed, 100, 0, FONT_A, "лента");
        assertEquals(1, cache.size());

        doomed = null;
        for (int i = 0; i < 20 && ref.get() != null; i++) {
            System.gc();
            Thread.sleep(25L);
        }
        assumeTrue(ref.get() == null, "JVM не собрал вкладку — о слабой ссылке судить рано");

        cache.lines(fresh(), 1, 1, FONT_A);   // WeakHashMap чистит себя на обращении
        assertEquals(0, cache.size(), "удалённая вкладка уносит свою запись");
    }

    // ── Арифметика ширины: сверка с прежним кодом рендера ─────────────────────

    @Test
    void textWidthMatchesLegacyRendererArithmetic() {
        assertEquals(legacyWrapWidth(320, 1.0), ChatGeometry.textWidth(window(320, 1.0)));
        assertEquals(legacyWrapWidth(320, 1.5), ChatGeometry.textWidth(window(320, 1.5)));
        assertEquals(legacyWrapWidth(20, 1.0), ChatGeometry.textWidth(window(20, 1.0)));
        assertEquals(legacyWrapWidth(4, 2.0), ChatGeometry.textWidth(window(4, 2.0)));
        assertEquals(legacyWrapWidth(137, 0.75), ChatGeometry.textWidth(window(137, 0.75)));
    }

    @Test
    void messageWidthMatchesLegacyRendererArithmetic() {
        for (int width : new int[] { 20, 24, 60, 315, 400 }) {
            for (int ts : new int[] { 0, 1, 20, 47, 315 }) {
                assertEquals(legacyEffWidth(width, ts),
                        ChatGeometry.messageWidth(ChatGeometry.textWidth(window(width, 1.0)), ts),
                        "width=" + width + " ts=" + ts);
            }
        }
    }

    // ── Дословная прежняя арифметика BatChatRenderer.buildLines ───────────────

    private static int legacyWrapWidth(int winWidth, double scale) {
        int wrapW = (int) (winWidth / scale) - 5;
        if (wrapW < 20) wrapW = 20;
        return wrapW;
    }

    private static int legacyEffWidth(int winWidth, int timestampWidth) {
        return Math.max(20, legacyWrapWidth(winWidth, 1.0) - timestampWidth);
    }

    // ── Хелперы ───────────────────────────────────────────────────────────────

    private static ChatTab tab() {
        ChatTab tab = new ChatTab("Все", true);
        tab.initRuntime();
        return tab;
    }

    private static ChatWindow window(int width, double scale) {
        ChatWindow win = new ChatWindow("w", 0, 0, width, 90);
        win.scale = scale;
        return win;
    }

    /** Нужна, чтобы спровоцировать обращение к WeakHashMap после очистки ключа. */
    private static ChatTab fresh() {
        return tab();
    }
}
