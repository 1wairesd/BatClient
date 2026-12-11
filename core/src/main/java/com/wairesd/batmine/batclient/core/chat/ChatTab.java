package com.wairesd.batmine.batclient.core.chat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Вкладка внутри чат-окна.
 * Хранит имя, фильтры и собственный буфер сообщений.
 *
 * <p>Флаг стакания приходит параметром в {@link #addMessage(ChatMessage, boolean, boolean)}:
 * вкладка не знает ни о каком глобальном менеджере и не лезет в синглтон.</p>
 */
public class ChatTab {

    /** Сколько сообщений держит вкладка; старые вытесняются спереди. */
    public static final int MAX_MESSAGES = 500;

    // ── Persisted ─────────────────────────────────────────────────────────────
    public String       id;
    public String       name;
    public boolean      showAll;   // принимает любое сообщение
    public boolean      useRegex;  // фильтры как regex, иначе contains (ignoreCase)
    public List<String> filters;

    // ── Runtime ───────────────────────────────────────────────────────────────
    /** Все сообщения этой вкладки (newest в конце). */
    public transient List<ChatMessage> messages = new ArrayList<>();
    /**
     * Сколько раз изменилось содержимое вкладки. Нужен рендеру, чтобы не переносить
     * текст каждого кадра заново (§13): пока {@code revision} и ширина не менялись,
     * разобранная лента строка в строку та же. Скролл, бейдж непрочитанных и отметка
     * «прочитано» содержимого не меняют — счётчик они не трогают.
     */
    public transient long revision = 0;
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

    /** Восстанавливает runtime-поля после загрузки из JSON. */
    public void initRuntime() {
        if (messages == null) messages = new ArrayList<>();
        if (filters  == null) filters  = new ArrayList<>();
    }

    /** Подходит ли сообщение под фильтры вкладки. */
    public boolean matches(String plain) {
        if (showAll) return true;
        if (filters == null || filters.isEmpty()) return false;
        String text = plain == null ? "" : plain;
        for (String f : filters) {
            if (f == null || f.isBlank()) continue;
            try {
                if (useRegex) {
                    if (text.matches("(?i).*" + f + ".*")) return true;
                } else {
                    if (text.toLowerCase().contains(f.toLowerCase())) return true;
                }
            } catch (RuntimeException ignored) {
                // Сломанный regex не должен ронять чат — откатываемся к contains.
                if (text.toLowerCase().contains(f.toLowerCase())) return true;
            }
        }
        return false;
    }

    /**
     * Добавляет сообщение.
     *
     * @param active    вкладка сейчас открыта (тогда непрочитанные не копятся)
     * @param stacking  стакать ли одинаковые подряд идущие сообщения
     */
    public void addMessage(ChatMessage msg, boolean active, boolean stacking) {
        // Стакание: если включено и текст совпадает с последним — увеличиваем счётчик.
        // Пустые сообщения не стакаем (сервер шлёт их как отступы).
        if (stacking && !messages.isEmpty() && !msg.plain().isBlank()) {
            ChatMessage last = messages.get(messages.size() - 1);
            if (last.plain().equals(msg.plain())) {
                last.absorb(msg);
                if (!active) unread++;
                revision++;        // строка та же, но «освежилась»: тик и счётчик поменялись
                return; // новую строку не добавляем
            }
        }

        messages.add(msg);
        revision++;
        if (messages.size() > MAX_MESSAGES) messages.remove(0);
        if (!active) unread++;
        // Автопрокрутка вниз при новом сообщении (если уже внизу)
        if (scroll > 0) scroll++;
    }

    /** Прокрутка на {@code delta} строк; отрицательных позиций не бывает. */
    public void scrollBy(int delta) {
        scroll = Math.max(0, scroll + delta);
    }

    public void markRead() { unread = 0; }

    public void clear() {
        messages.clear();
        revision++;
        scroll = 0;
        unread = 0;
    }
}
