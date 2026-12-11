package com.wairesd.batmine.batclient.core.chat;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Вербатим-копия алгоритмов чата ДО рефакторинга (источник — git HEAD,
 * {@code minecraft-26/src/client/java/.../client/chat/Chat{Message,Tab,Window,Manager}.java}
 * и {@code mixin/client/ChatScreenMixin.java}).
 *
 * <p>Нужна ровно для одного: {@link ChatLegacyEquivalenceTest} прогоняет старый и новый
 * код на одном корпусе и требует одинакового результата. Тип {@code Component} заменён
 * на строку {@code plain}, потому что во всех перенесённых алгоритмах текст сообщения
 * использовался только через {@code plain()}. Значения полей, порядок проверок,
 * исключения и «магические» константы сохранены дословно.</p>
 */
final class LegacyChatBaseline {

    private LegacyChatBaseline() {}

    // ═══ ChatMessage ═══════════════════════════════════════════════════════════
    static final class Message {
        final String text;
        int    addedTick;
        LocalTime time;
        long   appearMillis;
        boolean pinged = false;
        int    stackCount = 1;

        Message(String text, int addedTick) {
            this.text         = text;
            this.addedTick    = addedTick;
            this.time         = LocalTime.now();
            this.appearMillis = System.currentTimeMillis();
        }

        String plain() {
            return text;
        }

        String timestamp(String format) {
            try {
                return time.format(DateTimeFormatter.ofPattern(format));
            } catch (Exception e) {
                return time.format(DateTimeFormatter.ofPattern("HH:mm"));
            }
        }
    }

    // ═══ ChatTab.matches ═══════════════════════════════════════════════════════
    static boolean tabMatches(boolean showAll, boolean useRegex, List<String> filters, String plain) {
        if (showAll) return true;
        if (filters == null || filters.isEmpty()) return false;
        for (String f : filters) {
            if (f == null || f.isBlank()) continue;
            try {
                if (useRegex) {
                    if (plain.matches("(?i).*" + f + ".*")) return true;
                } else {
                    if (plain.toLowerCase().contains(f.toLowerCase())) return true;
                }
            } catch (Exception ignored) {
                if (plain.toLowerCase().contains(f.toLowerCase())) return true;
            }
        }
        return false;
    }

    // ═══ ChatTab.addMessage ════════════════════════════════════════════════════
    static final class Tab {
        final boolean      showAll;
        final boolean      useRegex;
        final List<String> filters;
        final List<Message> messages = new ArrayList<>();
        int scroll = 0;
        int unread = 0;

        Tab(boolean showAll, boolean useRegex, List<String> filters) {
            this.showAll  = showAll;
            this.useRegex = useRegex;
            this.filters  = filters;
        }

        boolean matches(String plain) {
            return tabMatches(showAll, useRegex, filters, plain);
        }

        /** {@code stacking} — это прежний {@code ChatManager.get().stackMessages}. */
        void addMessage(Message msg, boolean active, boolean stacking) {
            if (stacking && !messages.isEmpty() && !msg.plain().isBlank()) {
                Message last = messages.get(messages.size() - 1);
                if (last.plain().equals(msg.plain())) {
                    last.stackCount++;
                    last.addedTick    = msg.addedTick;
                    last.appearMillis = msg.appearMillis;
                    last.time         = msg.time;
                    last.pinged       = last.pinged || msg.pinged;
                    if (!active) unread++;
                    return;
                }
            }

            messages.add(msg);
            if (messages.size() > 500) messages.remove(0);
            if (!active) unread++;
            if (scroll > 0) scroll++;
        }

        void markRead() { unread = 0; }
    }

    // ═══ ChatWindow.distribute ═════════════════════════════════════════════════
    static final class Window {
        final List<Tab> tabs = new ArrayList<>();
        int selectedTab = 0;

        void distribute(Message msg, boolean matchedGlobally, boolean stacking) {
            String plain = msg.plain();

            for (int i = 0; i < tabs.size(); i++) {
                Tab t = tabs.get(i);
                if (!t.showAll && t.matches(plain)) {
                    t.addMessage(msg, i == selectedTab, stacking);
                }
            }

            if (!matchedGlobally) {
                for (int i = 0; i < tabs.size(); i++) {
                    Tab t = tabs.get(i);
                    if (t.showAll) {
                        t.addMessage(msg, i == selectedTab, stacking);
                    }
                }
            }
        }
    }

    // ═══ ChatManager: глобальный фильтр, пинг, эхо ═════════════════════════════
    static final long SELF_ECHO_WINDOW_MS = 3000;

    static boolean matchedByFilter(List<Window> windows, String plain) {
        boolean matchedByFilter = false;
        outer:
        for (Window win : windows) {
            for (Tab t : win.tabs) {
                if (!t.showAll && t.matches(plain)) {
                    matchedByFilter = true;
                    break outer;
                }
            }
        }
        return matchedByFilter;
    }

    static boolean isSelfEcho(String lastSentMessage, long lastSentMs, String plainLower, long nowMs) {
        if (lastSentMessage == null) return false;
        if (nowMs - lastSentMs > SELF_ECHO_WINDOW_MS) return false;
        return plainLower.contains(lastSentMessage);
    }

    static boolean mentionHit(String plain, boolean pingUsePlayerName, String playerName, String pingKeyword) {
        boolean hit = false;
        if (pingUsePlayerName) {
            if (playerName != null) {
                String name = playerName.toLowerCase();
                if (!name.isBlank() && plain.contains(name)) hit = true;
            }
        }
        if (!hit && pingKeyword != null && !pingKeyword.isBlank()
                && plain.contains(pingKeyword.toLowerCase())) {
            hit = true;
        }
        return hit;
    }

    // ═══ Геометрия из ChatScreenMixin / BatChatRenderer ════════════════════════
    static final int MIN_W = 100;
    static final int MIN_H = 30;
    static final int EDGE  = 4;
    static final int HEADER_H = 12;

    /**
     * Геометрия считается по полям {@link ChatWindow} — они в HEAD были такими же
     * (x, y, width, height, scale); под тестом именно арифметика, а не структура.
     */
    static int[] titleBar(int screenH, ChatWindow win) {
        int winTop  = (screenH - win.y) - (int) (win.height * win.scale);
        int headerY = winTop - HEADER_H - 1;
        return new int[] { win.x, headerY, win.x + win.width, headerY + HEADER_H };
    }

    static int[] content(int screenH, ChatWindow win) {
        int x1 = win.x, x2 = win.x + win.width;
        int y2 = screenH - win.y;
        int y1 = y2 - (int) (win.height * win.scale);
        return new int[] { x1, y1, x2, y2 };
    }

    static boolean onTitleBar(int[] tb, double mx, double my) {
        return mx >= tb[0] && mx <= tb[2] && my >= tb[1] && my <= tb[3];
    }

    /** true — если клик в расширенной рамке; возвращает [onRight, onTop] или null. */
    static boolean[] resizeHit(int screenH, ChatWindow win, double mx, double my) {
        int[] c = content(screenH, win);
        int x1 = c[0], x2 = c[2], y1 = c[1], y2 = c[3];
        if (mx < x1 - EDGE || mx > x2 + EDGE || my < y1 - EDGE || my > y2 + EDGE) return null;
        boolean onRight = mx >= x2 - EDGE;
        boolean onTop   = my <= y1 + EDGE;
        if (!onRight && !onTop) return null;
        return new boolean[] { onRight, onTop };
    }

    static void applyDrag(ChatWindow win, Drag d, int mouseX, int mouseY, int screenH) {
        if (d.dragging) {
            win.x = mouseX - d.dragOffX;
            int newBottom = mouseY - d.dragOffY;
            win.y = screenH - newBottom;
        } else if (d.resizing) {
            int dw = mouseX - d.startMX;
            int dh = mouseY - d.startMY;
            if (d.resizeRight) win.width  = Math.max(MIN_W, d.startW + dw);
            if (d.resizeTop)   win.height = Math.max(MIN_H, d.startH - dh);
        }
    }

    static final class Drag {
        boolean dragging, resizing, resizeRight, resizeTop;
        int dragOffX, dragOffY, startW, startH, startMX, startMY;
    }

    /** Скролл-хиттест из ChatScreenMixin.mouseScrolled. */
    static boolean scrollHits(int screenH, ChatWindow win, double mx, double my) {
        int[] c = content(screenH, win);
        return mx >= c[0] && mx <= c[2] && my >= c[1] && my <= c[3];
    }

    static int scrollStep(boolean shift) {
        return shift ? 1 : 4;
    }

    // ═══ Прежний SaveData (форма JSON обязана остаться байт-в-байт) ════════════
    static final class LegacySaveData {
        boolean enabled;
        List<Object> windows;
        boolean showTimestamps;
        String  timestampFormat;
        boolean pingEnabled = true;
        boolean pingUsePlayerName = true;
        String  pingKeyword;
        String  pingSound;
        float   pingVolume = 1.0f;
        boolean smoothAppear = true;
        boolean copyEnabled = true;
        boolean stackMessages = true;
        /** 26.x: com.mojang.blaze3d.platform.InputConstants.KEY_LSHIFT == 225. */
        int     copyModifierKey = 225;
        boolean excludeFilteredFromAll = true;
    }
}
