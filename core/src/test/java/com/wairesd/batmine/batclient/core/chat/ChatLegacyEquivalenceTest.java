package com.wairesd.batmine.batclient.core.chat;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * Дифференциальный тест: новый код ядра обязан совпадать с прежней реализацией
 * на структурированном корпусе, а не только на примерах «из головы».
 */
class ChatLegacyEquivalenceTest {

    /** Корпус сообщений: дубли, пустые строки, пробельные, разные регистры, юникод. */
    private static final String[] CORPUS = {
            "hello world", "hello world", "HELLO WORLD", "", "   ", "x",
            "Привет §7мир", "привет §7мир", "a|b", "a|b", "a|b",
            "Tick 12", "Tick 13", "Tick 12", "   ", "hello world",
    };

    @Test
    void tabMatchingAgreesWithLegacy() {
        String[] probes = { "hello world", "", "   ", "HELLO", "a|b", "AB", "Привет", "xYz", "12" };
        List<List<String>> filterSets = List.of(
                List.of(),
                List.of("hello"),
                List.of("HELLO", "tick"),
                asList("", null, "  ", "b"),
                List.of("a|b"),
                List.of("[unclosed"),
                List.of("\\d+"),
                List.of("Привет"));

        for (List<String> filters : filterSets) {
            for (boolean useRegex : new boolean[] { false, true }) {
                for (boolean showAll : new boolean[] { false, true }) {
                    ChatTab mine = new ChatTab("t", showAll);
                    mine.useRegex = useRegex;
                    mine.filters = new ArrayList<>(filters);
                    LegacyChatBaseline.Tab legacy =
                            new LegacyChatBaseline.Tab(showAll, useRegex, new ArrayList<>(filters));
                    for (String probe : probes) {
                        assertEquals(LegacyChatBaseline.tabMatches(showAll, useRegex, filters, probe),
                                mine.matches(probe),
                                "filters=" + filters + " regex=" + useRegex
                                        + " showAll=" + showAll + " probe='" + probe + "'");
                        assertEquals(legacy.matches(probe), mine.matches(probe));
                    }
                }
            }
        }
    }

    @Test
    void stackingAgreesWithLegacy() {
        for (boolean stacking : new boolean[] { true, false }) {
            ChatTab mine = new ChatTab("Все", true);
            LegacyChatBaseline.Tab legacy = new LegacyChatBaseline.Tab(true, false, new ArrayList<>());

            for (int round = 0; round < 3; round++) {
                for (int index = 0; index < CORPUS.length; index++) {
                    String text = CORPUS[index];
                    int tick = round * 100 + index;

                    LegacyChatBaseline.Message old = new LegacyChatBaseline.Message(text, tick);
                    old.pinged = index == 1 || index == 9;
                    ChatMessage msg = new ChatMessage(text, text, tick, old.time, old.appearMillis);
                    msg.pinged = old.pinged;

                    boolean active = round != 1;
                    mine.addMessage(msg, active, stacking);
                    legacy.addMessage(old, active, stacking);

                    assertEquals(describe(legacy), describe(mine),
                            "stacking=" + stacking + " round=" + round + " text='" + text + "'");
                    assertEquals(legacy.scroll, mine.scroll, "scroll, stacking=" + stacking);
                    assertEquals(legacy.unread, mine.unread, "unread, stacking=" + stacking);
                }
            }
        }
    }

    @Test
    void messageBufferCapAgreesWithLegacy() {
        ChatTab mine = new ChatTab("Все", true);
        LegacyChatBaseline.Tab legacy = new LegacyChatBaseline.Tab(true, false, new ArrayList<>());

        for (int i = 0; i < ChatTab.MAX_MESSAGES + 250; i++) {
            String text = "msg-" + i;
            mine.addMessage(new ChatMessage(text, text, i), true, true);
            legacy.addMessage(new LegacyChatBaseline.Message(text, i), true, true);
        }

        assertEquals(ChatTab.MAX_MESSAGES, mine.messages.size());
        assertEquals(legacy.messages.size(), mine.messages.size());
        assertEquals(describe(legacy), describe(mine));
        // самое первое сообщение вытеснено, свежее — на месте
        assertEquals("msg-250", mine.messages.get(0).plain());
        assertEquals("msg-" + (ChatTab.MAX_MESSAGES + 249),
                mine.messages.get(mine.messages.size() - 1).plain());
    }

    @Test
    void distributionAgreesWithLegacy() {
        List<String> filters = List.of("tick", "привет");

        for (boolean matchedGlobally : new boolean[] { false, true }) {
            for (boolean stacking : new boolean[] { true, false }) {
                for (int selected : new int[] { 0, 1, 2 }) {
                    ChatWindow mine = window(filters);
                    LegacyChatBaseline.Window legacy = legacyWindow(filters);
                    mine.selectedTab = selected;
                    legacy.selectedTab = selected;

                    for (String text : CORPUS) {
                        mine.distribute(new ChatMessage(text, text, 1), matchedGlobally, stacking);
                        legacy.distribute(new LegacyChatBaseline.Message(text, 1), matchedGlobally, stacking);
                    }

                    for (int i = 0; i < mine.tabs.size(); i++) {
                        assertEquals(describe(legacy.tabs.get(i)), describe(mine.tabs.get(i)),
                                "tab " + i + " matched=" + matchedGlobally
                                        + " stacking=" + stacking + " selected=" + selected);
                        assertEquals(legacy.tabs.get(i).scroll, mine.tabs.get(i).scroll);
                        assertEquals(legacy.tabs.get(i).unread, mine.tabs.get(i).unread);
                    }
                }
            }
        }
    }

    @Test
    void globalFilterScanAgreesWithLegacy() {
        List<ChatWindow> windows =
                List.of(window(List.of("tick")), window(List.of("[оО]т")), window(List.of()));
        List<LegacyChatBaseline.Window> legacyWindows =
                List.of(legacyWindow(List.of("tick")), legacyWindow(List.of("[оО]т")), legacyWindow(List.of()));

        for (String probe : CORPUS) {
            assertEquals(LegacyChatBaseline.matchedByFilter(legacyWindows, probe),
                    ChatRouter.matchedByAnyFilter(windows, probe), "probe='" + probe + "'");
        }
    }

    @Test
    void mentionAndEchoAgreeWithLegacy() {
        long base = 1_700_000_000_000L;
        long[] offsets = { 0L, 2999L, 3000L, 3001L, 9000L };
        String[] sent = { "куплю алмазы", "ALMAZ", "", "x" };
        String[] incoming = { "сервер: куплю алмазы said", "куплю", "алмазы", "ничего", "  ", "ALMAZ!" };
        String[] names = { "Steve", "STEVE", "", null, "a b" };
        String[] keywords = { "алмаз", "", "   ", "ALMAZ", null };

        for (String s : sent) {
            for (long offset : offsets) {
                long[] now = { base };
                ChatMentions mine = new ChatMentions(() -> now[0]);
                mine.noteSelfSent(s);
                now[0] = base + offset;
                // старый код видит те же часы, что и ядро
                String lastSentLower = s.toLowerCase();

                for (String in : incoming) {
                    boolean legacy = LegacyChatBaseline.isSelfEcho(lastSentLower, base, in.toLowerCase(), now[0]);
                    assertEquals(legacy, mine.isSelfEcho(in.toLowerCase()),
                            "echo sent='" + s + "' offset=" + offset + " in='" + in + "'");
                }
            }
        }

        for (boolean useName : new boolean[] { false, true }) {
            for (String name : names) {
                for (String keyword : keywords) {
                    for (String in : incoming) {
                        String plain = in.toLowerCase();
                        boolean legacy = LegacyChatBaseline.mentionHit(plain, useName, name, keyword);
                        boolean mine = new ChatMentions().mentionsPlayer(plain, name, useName, keyword);
                        assertEquals(legacy, mine, "mention useName=" + useName + " name=" + name
                                + " keyword=" + keyword + " in='" + in + "'");
                    }
                }
            }
        }
    }

    @Test
    void geometryAgreesWithLegacy() {
        int[] screenHeights = { 240, 360, 844 };
        double[] scales = { 0.5, 1.0, 1.25, 2.0 };

        for (int screenH : screenHeights) {
            for (double scale : scales) {
                ChatWindow win = new ChatWindow("т", 7, 41, 321, 93);
                win.scale = scale;

                assertArrayEquals(LegacyChatBaseline.titleBar(screenH, win),
                        ChatGeometry.titleBar(screenH, win, LegacyChatBaseline.HEADER_H),
                        "titleBar screenH=" + screenH + " scale=" + scale);
                assertArrayEquals(LegacyChatBaseline.content(screenH, win),
                        ChatGeometry.content(screenH, win), "content screenH=" + screenH + " scale=" + scale);

                int[] content = ChatGeometry.content(screenH, win);
                int[] tb = ChatGeometry.titleBar(screenH, win, LegacyChatBaseline.HEADER_H);
                double[] probesX = { content[0] - 5, content[0] - 4, content[0], content[2] - 4, content[2],
                        content[2] + 4, content[2] + 5, (content[0] + content[2]) / 2.0 };
                double[] probesY = { content[1] - 5, content[1] - 4, content[1], content[1] + 4,
                        content[3] - 4, content[3], content[3] + 4, content[3] + 5 };

                for (double mx : probesX) {
                    for (double my : probesY) {
                        boolean[] legacy = LegacyChatBaseline.resizeHit(screenH, win, mx, my);
                        ChatGeometry.Edges mine = ChatGeometry.resizeEdges(content, mx, my, ChatInteraction.EDGE);
                        boolean inFrame = ChatGeometry.contains(content, mx, my, ChatInteraction.EDGE);
                        if (legacy == null) {
                            assertFalse(inFrame && mine.any(),
                                    "legacy сказал «не за край», а ядро нашело край: mx=" + mx + " my=" + my);
                        } else {
                            assertTrue(inFrame, "legacy попал по краю, ядро мимо: mx=" + mx + " my=" + my);
                            assertEquals(legacy[0], mine.right(), "right mx=" + mx + " my=" + my);
                            assertEquals(legacy[1], mine.top(), "top mx=" + mx + " my=" + my);
                        }

                        assertEquals(LegacyChatBaseline.onTitleBar(tb, mx, my),
                                ChatGeometry.contains(tb, mx, my), "titleBar hit mx=" + mx + " my=" + my);
                        assertEquals(LegacyChatBaseline.scrollHits(screenH, win, mx, my),
                                ChatGeometry.contains(content, mx, my), "scroll hit mx=" + mx + " my=" + my);
                    }
                }
            }
        }
    }

    /**
     * Жест обязан совпадать с прежним кодом там, где прижатие к экрану ничего не
     * меняет: окно и координаты мыши выбраны внутри экрана 640×360, чтобы
     * {@link ChatGeometry#place} был тождественным. Ограничения у краёв экрана —
     * отдельные тесты {@link ChatGeometryScreenFitTest}.
     */
    @Test
    void dragAndResizeAgreeWithLegacy() {
        int screenW = 640;
        int screenH = 360;

        for (int variant = 0; variant < 2; variant++) {
            boolean resize = variant == 0;
            ChatWindow mine = new ChatWindow("т", 100, 100, 320, 90);
            ChatWindow legacy = new ChatWindow("т", 100, 100, 320, 90);
            LegacyChatBaseline.Drag d = new LegacyChatBaseline.Drag();
            ChatInteraction it = new ChatInteraction();
            Random random = new Random(42 + variant);

            if (resize) {
                int[] c = ChatGeometry.content(screenH, mine);
                int mx = c[2], my = c[1];
                it.beginResize(mine, true, true, mx, my);
                d.resizing = true; d.resizeRight = true; d.resizeTop = true;
                d.startW = legacy.width; d.startH = legacy.height; d.startMX = mx; d.startMY = my;
            } else {
                int[] tb = ChatGeometry.titleBar(screenH, mine, LegacyChatBaseline.HEADER_H);
                int mx = tb[0] + 2, my = tb[1] + 5;
                it.beginDrag(mine, mx, my, ChatGeometry.place(mine, screenW, screenH).x(),
                        ChatGeometry.bottom(screenH, mine));
                d.dragging = true;
                d.dragOffX = mx - legacy.x;
                d.dragOffY = my - (screenH - legacy.y);
            }

            for (int step = 0; step < 40; step++) {
                int mx, my;
                if (resize) {
                    // Вправо-вверх: правый край ≥ 5px от экрана (иначе сработал бы магнит
                    // правого края), верх окна не выходит за шапку и не уходит ниже минимума.
                    mx = 200 + random.nextInt(436);   // [200, 635]
                    my = 18 + random.nextInt(213);    // [18, 230]
                } else {
                    // Перетаскивание: окно остаётся целиком на экране с прежними размерами
                    // и не попадает в зону магнита у правого (≥ 5px) и верхнего (≥ 5px) краёв.
                    mx = 2 + random.nextInt(316);     // [2, 317]
                    my = 10 + random.nextInt(253);    // [10, 262]
                }
                it.move(mx, my, screenW, screenH);
                LegacyChatBaseline.applyDrag(legacy, d, mx, my, screenH);
                assertEquals(legacy.x, mine.x, "x step=" + step);
                assertEquals(legacy.y, mine.y, "y step=" + step);
                assertEquals(legacy.width, mine.width, "width step=" + step);
                assertEquals(legacy.height, mine.height, "height step=" + step);
            }

            assertTrue(it.release(), "первый release должен сообщить об изменении");
            assertFalse(it.release(), "второй release — уже пусто");
            assertNull(it.target());
            it.move(0, 0, screenW, screenH);
            assertEquals(legacy.x, mine.x, "move без цели не меняет окно");
        }
    }

    @Test
    void timestampFallbackAgreesWithLegacy() {
        LocalTime at = LocalTime.of(14, 3, 45);
        String[] formats = { "HH:mm", "HH:mm:ss", "H:mm a", "", "невалидный", "HH:HH", null };
        for (String format : formats) {
            ChatMessage mine = new ChatMessage("t", "t", 0, at, 0L);
            LegacyChatBaseline.Message legacy = new LegacyChatBaseline.Message("t", 0);
            legacy.time = at;
            assertEquals(render(legacy, format), render(mine, format), "format=" + format);
        }
    }

    private static String render(LegacyChatBaseline.Message m, String format) {
        try {
            return m.timestamp(format);
        } catch (RuntimeException e) {
            return "<throw:" + e.getClass().getSimpleName() + ">";
        }
    }

    private static String render(ChatMessage m, String format) {
        try {
            return m.timestamp(format);
        } catch (RuntimeException e) {
            return "<throw:" + e.getClass().getSimpleName() + ">";
        }
    }

    // ── Хелперы ───────────────────────────────────────────────────────────────

    /** Снимок вкладки: "plain xN[!][@tick]". */
    private static List<String> describe(ChatTab tab) {
        List<String> out = new ArrayList<>();
        for (ChatMessage m : tab.messages) {
            out.add(m.plain() + " x" + m.stackCount + (m.pinged ? "!" : "") + "@" + m.addedTick);
        }
        return out;
    }

    private static List<String> describe(LegacyChatBaseline.Tab tab) {
        List<String> out = new ArrayList<>();
        for (LegacyChatBaseline.Message m : tab.messages) {
            out.add(m.plain() + " x" + m.stackCount + (m.pinged ? "!" : "") + "@" + m.addedTick);
        }
        return out;
    }

    /** List с null-элементами (List.of их не принимает). */
    private static List<String> asList(String... values) {
        return new ArrayList<>(Arrays.asList(values));
    }

    private static ChatWindow window(List<String> filters) {
        ChatWindow win = new ChatWindow("w", 0, 0, 100, 100);
        win.addTab("Все", true);
        ChatTab filtered = win.addTab("Фильтр", false);
        filtered.filters = new ArrayList<>(filters);
        ChatTab second = win.addTab("Второй", false);
        second.filters = new ArrayList<>(filters);
        return win;
    }

    private static LegacyChatBaseline.Window legacyWindow(List<String> filters) {
        LegacyChatBaseline.Window win = new LegacyChatBaseline.Window();
        win.tabs.add(new LegacyChatBaseline.Tab(true, false, new ArrayList<>()));
        win.tabs.add(new LegacyChatBaseline.Tab(false, false, new ArrayList<>(filters)));
        win.tabs.add(new LegacyChatBaseline.Tab(false, false, new ArrayList<>(filters)));
        return win;
    }
}
