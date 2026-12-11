package com.wairesd.batmine.batclient.core.quickchat;

import com.wairesd.batmine.batclient.core.config.ClientSettings;
import com.wairesd.batmine.batclient.core.quickchat.LegacyQuickChatBaseline.Pressed;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Характеризация состояния повторов: ядро обязано выдавать ровно те же выстрелы
 * по тикам и слотам, что и прежний {@code QuickChatHandler} (обе версии).
 */
class QuickChatRepeatsTest {

    private static ClientSettings settings(String[] cmds, int[] keys, boolean[] rep, int intervalTicks) {
        ClientSettings s = new ClientSettings();
        s.quickChatCommands = cmds;
        s.quickChatKeys     = keys;
        s.quickChatRepeat   = rep;
        s.quickChatRepeatIntervalTicks = intervalTicks;
        return s;
    }

    private static QuickChatRepeats.InputProbe probe(Pressed p) {
        return new QuickChatRepeats.InputProbe() {
            @Override public boolean keyDown(int keyCode)   { return p.keys.contains(keyCode); }
            @Override public boolean mouseDown(int button)  { return p.mouse.contains(button); }
        };
    }

    /** Тот же прогон, что и в эталоне, но через ядро: состояние живёт в одном объекте. */
    private static List<String> coreTick(QuickChatRepeats repeats, ClientSettings s, List<Pressed> timeline) {
        List<String> fired = new ArrayList<>();
        for (int t = 0; t < timeline.size(); t++) {
            final int tick = t;
            repeats.tick(s, probe(timeline.get(t)), slot -> fired.add(tick + ":" + slot));
        }
        return fired;
    }

    @Test
    void tickMatchesLegacyOnRandomTimelines() {
        Random rnd = new Random(20261210L);
        int[] codes = { -1, -7, 0, 16, 17, 1999, 2000, 2001, 2008, 2999, 3000, 3001, 3002 };
        String[] commands = { "", "   ", "/home", "привет", null, "  /tp 1 2 3 " };
        int[] intervals = { -3, 0, 1, 2, 4, 7, 20 };

        int checked = 0;
        for (int scenario = 0; scenario < 400; scenario++) {
            int slots = 1 + rnd.nextInt(6);
            String[] cmds = new String[slots];
            int[]    keys = new int[slots];
            // массив repeat бывает короче — прежний код читал его с проверкой индекса
            boolean[] rep = new boolean[rnd.nextBoolean() ? slots : Math.max(0, slots - 1)];
            for (int i = 0; i < slots; i++) {
                cmds[i] = commands[rnd.nextInt(commands.length)];
                keys[i] = codes[rnd.nextInt(codes.length)];
                if (i < rep.length) rep[i] = rnd.nextBoolean();
            }
            int ticks = 1 + rnd.nextInt(14);
            List<Pressed> timeline = new ArrayList<>();
            for (int t = 0; t < ticks; t++) {
                Pressed p = Pressed.of();
                for (int code : codes) if (rnd.nextInt(4) == 0) p.keys.add(code);
                for (int b = 0; b < 5; b++) if (rnd.nextInt(5) == 0) p.mouse.add(b);
                timeline.add(p);
            }

            ClientSettings s = settings(cmds, keys, rep, intervals[rnd.nextInt(intervals.length)]);
            List<String> expected = LegacyQuickChatBaseline.legacyTick(timeline, cmds, keys, rep,
                    s.quickChatRepeatIntervalTicks);
            List<String> actual = coreTick(new QuickChatRepeats(), s, timeline);
            assertEquals(expected, actual, "сценарий " + scenario + " из " + ticks + " тиков");
            checked += ticks;
        }
        assertTrue(checked > 2000, "проверено тиков: " + checked);
    }

    @Test
    void pressFiresAtOnceAndHeldBindRepeatsEveryInterval() {
        String[]  cmds = { "/home" };
        int[]     keys = { 16 };
        boolean[] rep  = { true };
        ClientSettings s = settings(cmds, keys, rep, 3);
        QuickChatRepeats repeats = new QuickChatRepeats();

        List<Pressed> timeline = new ArrayList<>();
        for (int t = 0; t < 8; t++) timeline.add(Pressed.of(16));

        assertEquals(List.of("0:0", "3:0", "6:0"), coreTick(repeats, s, timeline));
    }

    @Test
    void repeatDisabledFiresOnlyOnThePressEdge() {
        ClientSettings s = settings(new String[] { "/home" }, new int[] { 16 }, new boolean[] { false }, 1);
        List<Pressed> timeline = new ArrayList<>();
        for (int t = 0; t < 6; t++) timeline.add(Pressed.of(16));
        timeline.add(Pressed.of());
        timeline.add(Pressed.of(16));

        assertEquals(List.of("0:0", "7:0"), coreTick(new QuickChatRepeats(), s, timeline));
    }

    /**
     * Пустая команда не удаляет слот из поллинга: индекс остаётся занятым,
     * состояние «уже зажато» копит именно он, и заполнение команды на лету
     * не даёт мгновенного повтора — ровно как прежний код.
     */
    @Test
    void blankSlotKeepsItsIndexAndItsHeldState() {
        String[]  cmds = { "", "/home" };
        int[]     keys = { 16, 17 };
        boolean[] rep  = { false, false };
        ClientSettings s = settings(cmds, keys, rep, 1);
        QuickChatRepeats repeats = new QuickChatRepeats();
        LegacyQuickChatBaseline.LegacyTicker legacy = new LegacyQuickChatBaseline.LegacyTicker();

        // t0 — нажатие пустой команды, t1 — команда появилась при живой клавише,
        // t2 — отпустили, t3 — снова нажали.
        boolean[] held = { true, true, false, true };
        List<String> expected = new ArrayList<>();
        List<String> actual = new ArrayList<>();
        for (int t = 0; t < held.length; t++) {
            if (t == 1) s.quickChatCommands[0] = "/msg a";
            Pressed p = held[t] ? Pressed.of(16) : Pressed.of();
            expected.addAll(legacy.tick(t, s.quickChatCommands, s.quickChatKeys, s.quickChatRepeat, 1, p));
            final int tick = t;
            repeats.tick(s, probe(p), slot -> actual.add(tick + ":" + slot));
        }

        assertEquals(expected, actual);
        // Пустой слот всё равно «потратил» фронт нажатия: пока не отпустить, выстрела нет.
        assertEquals(List.of("0:0", "3:0"), actual);

        // Прежний fireSlot на пустой команде молчал — ядро тоже ничего не отправляет.
        assertEquals(null, LegacyQuickChatBaseline.legacyFireSlot(new String[] { "   " }, 0));
        assertEquals(QuickChatSender.Destination.NONE, QuickChatSender.plan("   ").destination());
    }

    @Test
    void scrollAndUnsetCodesAreNeverPolledButClearState() {
        String[]  cmds = { "привет", "привет" };
        int[]     keys = { BindCode.SCROLL_UP, 16 };
        boolean[] rep  = { true, true };
        ClientSettings s = settings(cmds, keys, rep, 1);
        QuickChatRepeats repeats = new QuickChatRepeats();

        assertEquals(List.of("0:1", "1:1"),
                coreTick(repeats, s, List.of(Pressed.of(16), Pressed.of(16))));

        // Перевешиваем слот 1 на колесо: поллинг замолкает, состояние обнуляется.
        s.quickChatKeys[1] = BindCode.SCROLL_DOWN;
        assertEquals(List.of(), coreTick(repeats, s, List.of(Pressed.of(16), Pressed.of(16))));

        // И обратно — при зажато клавише выстрел сразу, потому что wasPressed сброшен.
        List<String> back = new ArrayList<>();
        repeats.tick(s, probe(Pressed.of(16)), slot -> back.add("t:" + slot));
        assertEquals(List.of(), back, "слот снова колесо — поллинг его не трогает");
        s.quickChatKeys[1] = 16;
        back.clear();
        repeats.tick(s, probe(Pressed.of(16)), slot -> back.add("t:" + slot));
        assertEquals(List.of("t:1"), back);
    }

    @Test
    void stateArraysGrowWithoutReFiringHeldBind() {
        // Биндов стало больше прямо между тиками (редактор сохранил конфиг).
        String[]  oneCmds = { "/a" };
        int[]     oneKeys = { 16 };
        boolean[] oneRep  = { true };
        String[]  twoCmds = { "/a", "/b" };
        int[]     twoKeys = { 16, 17 };
        boolean[] twoRep  = { true, true };
        int       interval = 4;

        List<Pressed> timeline = List.of(
                Pressed.of(16),                      // t0: слот 0 только что нажат
                Pressed.of(16, 17),                  // t1: появился второй бинд, обе зажаты
                Pressed.of(16, 17),                  // t2
                Pressed.of(16, 17),                  // t3: у слота 0 вышел интервал
                Pressed.of(),                        // t4: отпустили
                Pressed.of(16, 17));                 // t5: снова нажали — новый фронт нажатия

        ClientSettings one = settings(oneCmds, oneKeys, oneRep, interval);
        ClientSettings two = settings(twoCmds, twoKeys, twoRep, interval);

        LegacyQuickChatBaseline.LegacyTicker legacy = new LegacyQuickChatBaseline.LegacyTicker();
        List<String> expected = new ArrayList<>();
        QuickChatRepeats core = new QuickChatRepeats();
        List<String> actual = new ArrayList<>();
        for (int t = 0; t < timeline.size(); t++) {
            ClientSettings s = t == 0 ? one : two;
            expected.addAll(legacy.tick(t, s.quickChatCommands, s.quickChatKeys,
                    s.quickChatRepeat, interval, timeline.get(t)));
            final int tick = t;
            core.tick(s, probe(timeline.get(t)), slot -> actual.add(tick + ":" + slot));
        }
        assertEquals(expected, actual);
        assertFalse(actual.isEmpty(), "в тесте должны быть выстрелы");
        assertTrue(actual.contains("1:1"), "новый слот стреляет сразу: " + actual);
    }

    @Test
    void zeroOrNegativeIntervalRepeatsEveryTick() {
        List<Pressed> held = List.of(Pressed.of(16), Pressed.of(16), Pressed.of(16));
        for (int interval : new int[] { 0, -5, 1 }) {
            ClientSettings s = settings(new String[] { "/a" }, new int[] { 16 }, new boolean[] { true }, interval);
            assertEquals(List.of("0:0", "1:0", "2:0"), coreTick(new QuickChatRepeats(), s, held),
                    "интервал " + interval);
            assertEquals(LegacyQuickChatBaseline.legacyTick(held, s.quickChatCommands, s.quickChatKeys,
                            s.quickChatRepeat, interval),
                    coreTick(new QuickChatRepeats(), s, held), "эталон, интервал " + interval);
        }
    }

    @Test
    void scrollFiresEveryMatchingSlotInOrder() {
        String[] cmds = { "/up", "текст", "/down", "/up" };
        int[]    keys = { BindCode.SCROLL_UP, 16, BindCode.SCROLL_DOWN, BindCode.SCROLL_UP };
        ClientSettings s = settings(cmds, keys, new boolean[4], 4);
        QuickChatRepeats repeats = new QuickChatRepeats();

        List<String> up = new ArrayList<>();
        repeats.fireScroll(s, 1.0, slot -> up.add("scroll:" + slot));
        assertEquals(List.of("scroll:0", "scroll:3"), up);

        List<String> down = new ArrayList<>();
        repeats.fireScroll(s, -3.0, slot -> down.add("scroll:" + slot));
        assertEquals(List.of("scroll:2"), down);

        List<String> none = new ArrayList<>();
        repeats.fireScroll(s, 0.0, slot -> none.add("scroll:" + slot));
        assertTrue(none.isEmpty(), "прокрутки не было");

        // Совпадение с эталоном по всем направлениям, включая «странное» NaN.
        for (double v : new double[] { 0.0, 1.0, -1.0, 0.5, -0.5, Double.NaN, Double.POSITIVE_INFINITY }) {
            List<String> core = new ArrayList<>();
            repeats.fireScroll(s, v, slot -> core.add("scroll:" + slot));
            assertEquals(LegacyQuickChatBaseline.legacyScroll(v, cmds, keys), core, "vertical=" + v);
        }
    }

    @Test
    void intervalNumbersArePinned() {
        // Прежний код: Math.max(1, cfg.quickChatRepeatIntervalTicks) и 1..100 в редакторе.
        assertEquals(1, ClientSettings.MIN_REPEAT_INTERVAL_TICKS);
        assertEquals(100, QuickChatRepeats.UI_INTERVAL_MAX);
        assertEquals(1, QuickChatRepeats.effectiveInterval(0));
        assertEquals(1, QuickChatRepeats.effectiveInterval(-9));
        assertEquals(4, QuickChatRepeats.effectiveInterval(4));
        assertEquals(1, QuickChatRepeats.clampInterval(-5));
        assertEquals(100, QuickChatRepeats.clampInterval(101));
        assertEquals(37, QuickChatRepeats.clampInterval(37));
    }

    @Test
    void mouseBindingsUseThePlatformButtonNumber() {
        int code = BindCode.encodeMouse(3);
        ClientSettings s = settings(new String[] { "/ok" }, new int[] { code }, new boolean[] { true }, 2);
        QuickChatRepeats repeats = new QuickChatRepeats();

        List<String> wrong = coreTick(repeats, s, List.of(Pressed.of().mouseButtons(2)));
        assertTrue(wrong.isEmpty(), "другая кнопка не должна стрелять");

        List<String> right = new ArrayList<>();
        repeats.tick(s, probe(Pressed.of().mouseButtons(3)), slot -> right.add("m:" + slot));
        assertEquals(List.of("m:0"), right);
        assertFalse(BindCode.isKey(code));
        assertTrue(BindCode.isMouse(code));
        assertEquals(3, BindCode.mouseButton(code));
    }
}
