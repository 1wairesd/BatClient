package com.wairesd.batmine.batclient.core.quickchat;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Дословные копии прежней логики QuickChat (обе версии совпадали строка в строку)
 * — эталон для характеризационных тестов.
 *
 * <p>Источники (состояние рабочего дерева до C4):</p>
 * <ul>
 *   <li>{@code minecraft-1.21/common/src/client/java/com/wairesd/batmine/batclient/client/QuickChatHandler.java}
 *       — цикл поллинга, {@code onScroll}, {@code send};</li>
 *   <li>{@code minecraft-26/src/client/java/com/wairesd/batmine/batclient/client/BindCodec.java}
 *       — диапазоны кодов;</li>
 *   <li>{@code .../client/gui/QuickChatScreen.java} — {@code recomputeFilter} и арифметика окна.</li>
 * </ul>
 *
 * <p>Правки в этом файле недопустимы «по ходу дела»: он должен расходиться с ядром
 * только если ядро действительно меняет поведение.</p>
 */
final class LegacyQuickChatBaseline {

    private LegacyQuickChatBaseline() {}

    /** Снимок зажато-состояния на один тик. */
    static final class Pressed {
        final Set<Integer> keys  = new HashSet<>();
        final Set<Integer> mouse = new HashSet<>();

        static Pressed of(int... keyCodes) {
            Pressed p = new Pressed();
            for (int k : keyCodes) p.keys.add(k);
            return p;
        }

        Pressed mouseButtons(int... buttons) {
            for (int b : buttons) mouse.add(b);
            return this;
        }
    }

    // ── Диапазоны (бывший BindCodec, обе версии одинаковы) ────────────────────

    static final int LEGACY_MOUSE_BASE = 2000;
    static final int LEGACY_SCROLL_UP  = 3001;
    static final int LEGACY_SCROLL_DOWN = 3002;

    static boolean legacyIsUnset(int code)   { return code < 0; }
    static boolean legacyIsKey(int code)     { return code >= 0 && code < LEGACY_MOUSE_BASE; }
    static boolean legacyIsMouse(int code)   { return code >= LEGACY_MOUSE_BASE && code < 3000; }
    static boolean legacyIsScroll(int code)  { return code == LEGACY_SCROLL_UP || code == LEGACY_SCROLL_DOWN; }
    static int legacyMouseButton(int code)   { return code - LEGACY_MOUSE_BASE; }
    static int legacyEncodeMouse(int button) { return LEGACY_MOUSE_BASE + button; }

    // ── Поллинг тика (бывший QuickChatHandler.register) ──────────────────────

    /**
     * Точная копия прежнего замыкания {@code END_CLIENT_TICK}: состояние живёт между
     * вызовами, массивы настроек читаются на каждый тик (их мог поменять редактор).
     */
    static final class LegacyTicker {
        boolean[] wasPressed = new boolean[0];
        int[]     repeatCooldown = new int[0];

        /** @return выстрелы «tick:slot» за один тик. */
        List<String> tick(int t, String[] cmds, int[] keys, boolean[] rep, int intervalTicks, Pressed p) {
            List<String> fired = new ArrayList<>();

            int count = Math.min(keys.length, cmds.length);

            // Расширяем массивы состояний если биндов стало больше
            if (wasPressed.length < count) {
                boolean[] resized = new boolean[count];
                System.arraycopy(wasPressed, 0, resized, 0, wasPressed.length);
                wasPressed = resized;
            }
            if (repeatCooldown.length < count) {
                int[] resized = new int[count];
                System.arraycopy(repeatCooldown, 0, resized, 0, repeatCooldown.length);
                repeatCooldown = resized;
            }

            // Интервал повтора в тиках (защита от нуля/отрицательных значений).
            int interval = Math.max(1, intervalTicks);

            for (int i = 0; i < count; i++) {
                int code = keys[i];
                if (legacyIsUnset(code) || legacyIsScroll(code)) {
                    // Колёсико обрабатывается событием (onScroll), не поллингом.
                    wasPressed[i] = false;
                    repeatCooldown[i] = 0;
                    continue;
                }

                boolean pressed;
                if (legacyIsMouse(code)) {
                    pressed = p.mouse.contains(legacyMouseButton(code));
                } else {
                    pressed = p.keys.contains(code);
                }

                boolean repeat = i < rep.length && rep[i];

                if (pressed && !wasPressed[i]) {
                    // Переход «отпущено -> нажато»: всегда стреляем сразу.
                    fired.add(t + ":" + i);
                    repeatCooldown[i] = interval;
                } else if (pressed && repeat) {
                    // Клавиша удерживается и включён режим спама: повтор по интервалу.
                    if (--repeatCooldown[i] <= 0) {
                        fired.add(t + ":" + i);
                        repeatCooldown[i] = interval;
                    }
                }

                wasPressed[i] = pressed;
            }
            return fired;
        }
    }

    /** Прогон всей линейки времени одними и теми же массивами. */
    static List<String> legacyTick(List<Pressed> timeline, String[] cmds, int[] keys,
                                   boolean[] rep, int intervalTicks) {
        List<String> fired = new ArrayList<>();
        LegacyTicker ticker = new LegacyTicker();
        for (int t = 0; t < timeline.size(); t++) {
            fired.addAll(ticker.tick(t, cmds, keys, rep, intervalTicks, timeline.get(t)));
        }
        return fired;
    }

    // ── Колесо (бывший QuickChatHandler.onScroll) ────────────────────────────

    static List<String> legacyScroll(double vertical, String[] cmds, int[] keys) {
        List<String> fired = new ArrayList<>();
        if (vertical == 0) return fired;

        int target = vertical > 0 ? LEGACY_SCROLL_UP : LEGACY_SCROLL_DOWN;
        int count = Math.min(keys.length, cmds.length);
        for (int i = 0; i < count; i++) {
            if (keys[i] == target) {
                fired.add("scroll:" + i);
            }
        }
        return fired;
    }

    /** Бывший QuickChatHandler.fireSlot + send: что и куда уходит по слоту. */
    static String legacyFireSlot(String[] cmds, int i) {
        if (i >= cmds.length) return null;
        String cmd = cmds[i];
        if (cmd != null && !cmd.isBlank()) {
            return legacySend(cmd.trim());
        }
        return null;
    }

    static String legacySend(String cmd) {
        if (cmd.startsWith("/"))
            return "COMMAND:" + cmd.substring(1);
        else
            return "CHAT:" + cmd;
    }

    // ── Фильтр и окно списка (бывший QuickChatScreen) ────────────────────────

    static final int LEGACY_VISIBLE_ROWS = 8;

    static List<Integer> legacyRecomputeFilter(List<String> commands, List<Integer> keys,
                                               String searchQuery, java.util.function.IntFunction<String> keyName) {
        List<Integer> filtered = new ArrayList<>();
        String q = searchQuery.trim().toLowerCase();
        for (int i = 0; i < commands.size(); i++) {
            if (q.isEmpty()) { filtered.add(i); continue; }
            String cmd = commands.get(i) == null ? "" : commands.get(i).toLowerCase();
            String key = keys.get(i) < 0 ? "" : keyName.apply(i).toLowerCase();
            if (cmd.contains(q) || key.contains(q)) filtered.add(i);
        }
        return filtered;
    }

    static int legacyMaxScroll(int rows) {
        return Math.max(0, rows - LEGACY_VISIBLE_ROWS);
    }

    static int legacyClampScroll(int scrollOffset, int rows) {
        int maxScroll = legacyMaxScroll(rows);
        return scrollOffset > maxScroll ? maxScroll : scrollOffset;
    }

    static int legacyWindowEnd(int start, int rows) {
        return Math.min(start + LEGACY_VISIBLE_ROWS, rows);
    }
}
