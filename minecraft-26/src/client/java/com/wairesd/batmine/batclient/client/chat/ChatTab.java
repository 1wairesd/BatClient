package com.wairesd.batmine.batclient.client.chat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Вкладка внутри чат-окна.
 * Хранит имя, фильтры и собственный буфер сообщений.
 */
public class ChatTab {

    // ── Persisted ─────────────────────────────────────────────────────────────
    public String       id;
    public String       name;
    public boolean      showAll;   // принимает любое сообщение
    public boolean      useRegex;  // фильтры как regex, иначе contains (ignoreCase)
    public List<String> filters;

    // ── Runtime ───────────────────────────────────────────────────────────────
    /** Все сообщения этой вкладки (newest в конце). */
    public transient List<ChatMessage> messages = new ArrayList<>();
    /** Позиция прокрутки (0 = внизу, показываем последние). */
    public transient int scroll = 0;
    /** Кол-во непрочитанных для бейджика. */
    public transient int unread = 0;

    public ChatTab() {}

    public ChatTab(String name, boolean showAll) {
        this.id       = UUID.randomUUID().toString().substring(0, 8);
        this.name     = name;
        this.showAll  = showAll;
        this.useRegex = false;
        this.filters  = new ArrayList<>();
    }

    public void initRuntime() {
        if (messages == null) messages = new ArrayList<>();
        if (filters  == null) filters  = new ArrayList<>();
    }

    /** Подходит ли сообщение под фильтры вкладки. */
    public boolean matches(String plain) {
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

    public void addMessage(ChatMessage msg, boolean active) {
        // Стакание: если включено и текст совпадает с последним — увеличиваем счётчик.
        // Пустые сообщения не стакаем (сервер шлёт их как отступы).
        if (ChatManager.get().stackMessages && !messages.isEmpty()
                && !msg.plain().isBlank()) {
            ChatMessage last = messages.get(messages.size() - 1);
            if (last.plain().equals(msg.plain())) {
                last.stackCount++;
                // Обновляем время — сообщение снова "всплывает" как свежее
                last.addedTick    = msg.addedTick;
                last.appearMillis = msg.appearMillis;
                last.time         = msg.time;
                last.pinged       = last.pinged || msg.pinged;
                if (!active) unread++;
                return; // новую строку не добавляем
            }
        }

        messages.add(msg);
        if (messages.size() > 500) messages.remove(0);
        if (!active) unread++;
        // Автопрокрутка вниз при новом сообщении (если уже внизу)
        if (scroll > 0) scroll++;
    }

    public void markRead() { unread = 0; }

    public void clear() {
        messages.clear();
        scroll = 0;
        unread = 0;
    }
}
