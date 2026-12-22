package com.wairesd.batmine.batclient.core.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Поведение полного цикла обработки сообщения в ядре: гейт {@code enabled},
 * подсветка упоминаний, маршрутизация и связь жеста с сохранением.
 */
class ChatStateTest {

    private List<String> writes;
    private ChatState state;
    private long[] clock;

    @BeforeEach
    void setUp() {
        writes = new ArrayList<>();
        clock = new long[] { 1_000L };
        state = new ChatState(225, new ChatMentions(() -> clock[0]));
        state.setStore(new ChatState.Store() {
            @Override public void write(ChatState s) { writes.add("write"); }
            @Override public void read(ChatState s) { writes.add("read"); }
        });
    }

    @Test
    void disabledChatIgnoresMessages() {
        state.enabled = false;
        window("Все");

        assertFalse(state.accept(message("anything"), "Steve", noNotifier()));
        assertTrue(writes.isEmpty());
        assertEquals(0, tab(0).messages.size());
    }

    @Test
    void enabledChatRoutesToDefaultTabAndPersistsNothing() {
        state.enabled = true;
        window("Все");

        assertTrue(state.accept(message("привет"), "Steve", noNotifier()));
        assertEquals(1, tab(0).messages.size());
        assertTrue(writes.isEmpty(), "приём сообщения не должен писать конфиг");
    }

    @Test
    void mentionMarksMessageAndNotifiesOnce() {
        state.enabled = true;
        state.pingKeywords.clear();
        window("Все");
        List<String> notified = new ArrayList<>();

        assertTrue(state.accept(message("Steve зашёл"), "Steve",
                (soundId, volume) -> notified.add(soundId + "@" + volume)));

        assertEquals(1, notified.size(), "пинг должен звучать ровно один раз");
        assertEquals("minecraft:block.note_block.pling@1.0", notified.get(0));
        assertTrue(tab(0).messages.get(0).pinged);
    }

    @Test
    void selfEchoIsNeverPingged() {
        state.enabled = true;
        state.pingUsePlayerName = false;
        state.pingKeywords.add("алмазы");
        window("Все");
        List<String> notified = new ArrayList<>();

        state.onSelfSend("куплю алмазы");
        state.accept(message("Notch: куплю алмазы"), "Steve", (id, v) -> notified.add(id));

        assertTrue(notified.isEmpty());
        assertFalse(tab(0).messages.get(0).pinged);

        // окно самоподавления проходит — то же сообщение снова пингуется
        clock[0] += ChatMentions.SELF_ECHO_WINDOW_MS + 1;
        state.accept(message("Notch: куплю алмазы"), "Steve", (id, v) -> notified.add(id));
        assertEquals(1, notified.size());
        assertTrue(tab(0).messages.get(0).pinged);
    }

    @Test
    void pingDisabledSkipsDetectionButKeepsRouting() {
        state.enabled = true;
        state.pingEnabled = false;
        window("Все");
        List<String> notified = new ArrayList<>();

        state.accept(message("steve"), "steve", (id, v) -> notified.add(id));

        assertTrue(notified.isEmpty());
        assertEquals(1, tab(0).messages.size());
        assertFalse(tab(0).messages.get(0).pinged);
    }

    @Test
    void keywordWorksWhenPlayerNameIsUnavailable() {
        state.enabled = true;
        state.pingUsePlayerName = false;
        state.pingKeywords.add("ВНИМАНИЕ");
        window("Все");
        List<String> notified = new ArrayList<>();

        state.accept(message("§cВнимание §7все"), null, (id, v) -> notified.add(id));

        assertEquals(1, notified.size());
    }

    @Test
    void anyKeywordInListTriggersPingAndBlankEntriesAreIgnored() {
        state.enabled = true;
        state.pingUsePlayerName = false;
        state.pingKeywords.addAll(List.of("алмазы", "", "   ", "продам"));
        window("Все");
        List<String> notified = new ArrayList<>();

        state.accept(message("Steve: ПРОДАМ дом"), null, (id, v) -> notified.add(id));
        assertEquals(1, notified.size(), "пинг по второму слову списка");

        state.accept(message("Steve: привет"), null, (id, v) -> notified.add(id));
        assertEquals(1, notified.size(), "пустые элементы списка не должны совпадать");
    }

    @Test
    void excludeFilteredFromAllHidesMatchedMessagesFromShowAllTabs() {
        state.enabled = true;
        state.excludeFilteredFromAll = true;
        ChatWindow win = window("Все");
        ChatTab filtered = win.addTab("Бой", false);
        filtered.filters = new ArrayList<>(List.of("умер"));

        state.accept(message("Steve умер"), "Steve", noNotifier());

        assertEquals(0, win.tabs.get(0).messages.size(), "пойманное фильтром не должно попадать в «Все»");
        assertEquals(1, filtered.messages.size());
    }

    @Test
    void unfilteredMessagesStillReachShowAllTabsWhenExclusionIsOn() {
        state.enabled = true;
        state.excludeFilteredFromAll = true;
        ChatWindow win = window("Все");
        ChatTab filtered = win.addTab("Бой", false);
        filtered.filters = new ArrayList<>(List.of("умер"));

        state.accept(message("обычный текст"), "Steve", noNotifier());

        assertEquals(1, win.tabs.get(0).messages.size());
        assertEquals(0, filtered.messages.size());
    }

    @Test
    void excludeFilteredFromAllOffDuplicatesIntoEveryTab() {
        state.enabled = true;
        state.excludeFilteredFromAll = false;
        ChatWindow win = window("Все");
        ChatTab filtered = win.addTab("Бой", false);
        filtered.filters = new ArrayList<>(List.of("умер"));

        state.accept(message("Steve умер"), "Steve", noNotifier());

        assertEquals(1, win.tabs.get(0).messages.size());
        assertEquals(1, filtered.messages.size());
    }

    @Test
    void stackingFlagReachesTabsWithoutGlobalLookup() {
        state.enabled = true;
        window("Все");

        state.accept(message("tick"), "Steve", noNotifier());
        state.accept(message("tick"), "Steve", noNotifier());
        assertEquals(1, tab(0).messages.size());
        assertEquals(2, tab(0).messages.get(0).stackCount);

        state.stackMessages = false;
        state.accept(message("tick"), "Steve", noNotifier());
        assertEquals(2, tab(0).messages.size(), "стакание выключено — новая строка");
    }

    @Test
    void emptyLinesAreNeverStacked() {
        state.enabled = true;
        window("Все");

        state.accept(message(""), "Steve", noNotifier());
        state.accept(message(""), "Steve", noNotifier());

        assertEquals(2, tab(0).messages.size());
    }

    @Test
    void ensureDefaultsCreatesSingleWindowWithShowAllTabAndSaves() {
        state.ensureDefaults();
        state.ensureDefaults();

        assertEquals(1, state.getWindows().size());
        ChatWindow win = state.getWindows().get(0);
        assertEquals(ChatState.DEFAULT_WINDOW_NAME, win.name);
        assertEquals(4, win.x);
        assertEquals(40, win.y);
        assertEquals(320, win.width);
        assertEquals(90, win.height);
        assertEquals(1.0, win.scale);
        assertEquals(1, win.tabs.size());
        assertTrue(win.getSelectedTab().showAll);
        assertEquals(List.of("write"), writes, "второй вызов не должен пересохранять");
    }

    @Test
    void addAndRemoveWindowPersist() {
        ChatWindow win = state.addWindow("Логи", 4, 100, 200, 60);
        state.removeWindow(win);

        assertEquals(List.of("write", "write"), writes);
        assertTrue(state.getWindows().isEmpty());
    }

    @Test
    void selectTabMarksReadAndPersists() {
        ChatWindow win = window("Все");
        ChatTab second = win.addTab("Бой", false);
        second.unread = 7;

        state.selectTab(win, 1);

        assertEquals(1, win.selectedTab);
        assertEquals(0, second.unread);
        assertEquals(List.of("write"), writes);
    }

    @Test
    void resetScrollAndClearAllTouchEveryTab() {
        state.enabled = true;
        ChatWindow win = window("Все");
        ChatTab second = win.addTab("Бой", false);
        state.accept(message("a"), "Steve", noNotifier());
        state.accept(message("b"), "Steve", noNotifier());
        win.tabs.get(0).scroll = 1;
        second.scroll = 3;
        second.unread = 2;

        state.resetScroll();
        assertEquals(0, win.tabs.get(0).scroll);
        assertEquals(0, second.scroll);
        assertEquals(2, second.unread, "resetScroll не отмечает прочитанное");
        assertEquals(2, win.tabs.get(0).messages.size());

        state.clearAll();
        assertTrue(win.tabs.get(0).messages.isEmpty());
        assertEquals(0, second.unread);
    }

    @Test
    void interactionReleaseDrivesExactlyOneSave() {
        ChatWindow win = window("Все");
        int screenH = 360;
        int grabX = win.x + 1;
        int headerBefore = ChatGeometry.headerTop(screenH, win, 12);
        int grabY = headerBefore + 3;

        state.interaction().beginDrag(win, grabX, grabY, win.x, ChatGeometry.bottom(screenH, win));
        assertNotNull(state.interaction().target());
        assertTrue(state.interaction().isDragging());
        assertFalse(state.interaction().isResizing());

        state.interaction().move(40, 200, 640, screenH);
        // точка захвата остаётся под курсором
        assertEquals(39, win.x, "x: было 0, схватили на 1, курсор на 40");
        assertEquals(50, win.y, "y: было 0, схватили на 250 (низ 360), курсор на 200");
        // шапка следом за курсором: смещение захвата внутри шапки не меняется
        int[] tb = ChatGeometry.titleBar(screenH, win, 12);
        assertEquals(grabY - headerBefore, 200 - tb[1], "шапка не догнала курсор");
        assertEquals(3, 200 - tb[1]);

        assertTrue(state.interaction().release());
        assertFalse(state.interaction().release());
        assertNull(state.interaction().target());
        assertTrue(writes.isEmpty(), "сырой release ядра не сохраняет");
    }

    @Test
    void releaseInteractionPersistsGeometryOnce() {
        ChatWindow win = window("Все");

        assertFalse(state.releaseInteraction(), "без активного жеста сохранения быть не должно");
        state.interaction().beginDrag(win, 1, 10, 0, 30);
        assertTrue(state.releaseInteraction());
        assertFalse(state.releaseInteraction());
        assertEquals(List.of("write"), writes);
    }

    @Test
    void addedTickComesFromTheAdapterNotFromSharedState() {
        state.enabled = true;
        window("Все");

        // Ровно так делает версионный ChatManager: читает счётчик HUD в момент прихода
        // сообщения и передаёт его в сообщение, а не берёт из общего поля (§13).
        state.accept(new ChatMessage("x", "x", 1234), "Steve", noNotifier());

        assertEquals(1234, tab(0).messages.get(0).addedTick);
    }

    @Test
    void adoptEdgeAnchorsMigrationPersistsExactlyOnce() {
        // Окно из старого конфига: прижато к правому краю экрана 960px (зазор 3px).
        ChatWindow right = new ChatWindow("Правое", 657, 15, 300, 90);
        state.getWindows().add(right);

        state.adoptEdgeAnchors(960, 400);
        assertTrue(right.anchorRight, "окно у правого края должно получить привязку");
        assertFalse(right.anchorTop);
        assertEquals(List.of("write"), writes);

        // Повторные кадры и растягивание окна игры конфиг не пересохраняют.
        state.adoptEdgeAnchors(960, 400);
        state.adoptEdgeAnchors(1652, 400);
        assertEquals(List.of("write"), writes);
        assertEquals(1652 - 300, ChatGeometry.place(right, 1652, 400).x(),
                "после растягивания окно остаётся у правого края");
    }

    @Test
    void adoptEdgeAnchorsIgnoresWindowInTheMiddle() {
        ChatWindow win = window("Все");
        state.adoptEdgeAnchors(640, 360);

        assertFalse(win.anchorRight);
        assertFalse(win.anchorTop);
        assertTrue(writes.isEmpty(), "нечего привязывать — сохранять не нужно");
    }

    @Test
    void stateHasNoPerFrameTickField() throws Exception {
        // Покадровая запись в поле менеджера исчезла вместе с полем: рендер больше
        // не является источником данных для входящих сообщений.
        assertThrows(NoSuchFieldException.class, () -> ChatState.class.getField("currentTick"));
    }

    // ── Хелперы ───────────────────────────────────────────────────────────────

    private ChatState.MentionNotifier noNotifier() {
        return (soundId, volume) -> { };
    }

    private static ChatMessage message(String plain) {
        return new ChatMessage(plain, plain, 0);
    }

    private ChatWindow window(String firstName) {
        ChatWindow win = new ChatWindow("w", 0, 0, 100, 100);
        win.addTab(firstName, true);
        state.getWindows().add(win);
        return win;
    }

    private ChatTab tab(int index) {
        return state.getWindows().get(0).tabs.get(index);
    }
}
