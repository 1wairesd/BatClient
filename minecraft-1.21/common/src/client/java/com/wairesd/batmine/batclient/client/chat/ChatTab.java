package com.wairesd.batmine.batclient.client.chat;

import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Одна чат-вкладка: имя, список фильтров, история сообщений, счётчик непрочитанных.
 */
public class ChatTab {

    // ── Постоянные поля (сохраняются в конфиг) ────────────────────────────────
    public String       id;
    public String       name;
    public boolean      showAll;      // true = вкладка «Все» — принимает любое сообщение
    public List<String> filters;      // список фраз/regex — сообщение попадает если совпадает любой
    public boolean      useRegex;     // true = фильтры — Java regex, false = contains (ignoreCase)

    // Позиция и размер плавающего окна (режим А)
    public int floatX = 10;
    public int floatY = 40;
    public int floatW = 280;
    public int floatH = 120;

    // ── Runtime (не сохраняется) ──────────────────────────────────────────────
    public transient List<Text> messages = new ArrayList<>();
    public transient int        unread   = 0;
    public transient boolean    active   = false; // активна ли вкладка прямо сейчас
    public transient com.wairesd.batmine.batclient.client.chat.FloatingChatWindow window = null;

    // Gson нужен пустой конструктор
    public ChatTab() {}

    public ChatTab(String name, boolean showAll) {
        this.id      = UUID.randomUUID().toString().substring(0, 8);
        this.name    = name;
        this.showAll = showAll;
        this.filters = new ArrayList<>();
        this.useRegex = false;
    }

    /** Проверяет, подходит ли plain-text сообщения под фильтры этой вкладки. */
    public boolean matches(String plainText) {
        if (showAll) return true;
        if (filters == null || filters.isEmpty()) return false;
        for (String f : filters) {
            if (f == null || f.isBlank()) continue;
            try {
                if (useRegex) {
                    if (plainText.matches("(?i).*" + f + ".*")) return true;
                } else {
                    if (plainText.toLowerCase().contains(f.toLowerCase())) return true;
                }
            } catch (Exception ignored) {
                // битый regex — fallback на contains
                if (plainText.toLowerCase().contains(f.toLowerCase())) return true;
            }
        }
        return false;
    }

    /** Инициализирует runtime-поля после десериализации из JSON. */
    public void initRuntime() {
        if (messages == null) messages = new ArrayList<>();
        if (filters  == null) filters  = new ArrayList<>();
    }

    /** Добавляет сообщение и увеличивает unread если вкладка не активна. */
    public void addMessage(Text msg) {
        messages.add(msg);
        // Держим не больше 200 сообщений в памяти
        if (messages.size() > 200) messages.remove(0);
        if (!active) unread++;
    }

    public void markRead() { unread = 0; }
}
