package com.wairesd.batmine.batclient.core.chat;

import java.util.List;
import java.util.function.LongSupplier;

/**
 * Детектор упоминаний: «не пинговать своё эхо» + «упомянут ли игрок/ключевое слово».
 *
 * <p>Время приходит через {@link LongSupplier}, чтобы поведение окна самоподавления
 * можно было проверить без реальных задержек.</p>
 */
public final class ChatMentions {

    /** Как долго своё отправленное сообщение считается эхом. */
    public static final long SELF_ECHO_WINDOW_MS = 3000L;

    private final LongSupplier clock;

    private String lastSentLower;
    private long   lastSentMs;

    public ChatMentions() {
        this(System::currentTimeMillis);
    }

    public ChatMentions(LongSupplier clock) {
        this.clock = clock;
    }

    /** Вызывается при отправке своего сообщения/команды, чтобы не пинговать эхо. */
    public void noteSelfSent(String content) {
        if (content == null) return;
        lastSentLower = content.toLowerCase();
        lastSentMs = clock.getAsLong();
    }

    /**
     * Похоже ли входящее сообщение на эхо только что отправленного нами.
     * Сообщение сервера обычно содержит наш текст целиком, поэтому — contains, а не equals.
     */
    public boolean isSelfEcho(String plainLower) {
        if (lastSentLower == null) return false;
        if (clock.getAsLong() - lastSentMs > SELF_ECHO_WINDOW_MS) return false;
        return plainLower.contains(lastSentLower);
    }

    /**
     * Упоминание: ник игрока (если включено) или одно ключевое слово.
     *
     * @param plainLower   текст сообщения уже в нижнем регистре
     * @param playerName   ник локального игрока либо {@code null}, если игрока нет
     */
    public boolean mentionsPlayer(String plainLower, String playerName,
                                  boolean usePlayerName, String keyword) {
        return mentionsPlayer(plainLower, playerName, usePlayerName,
                keyword == null || keyword.isBlank() ? List.of() : List.of(keyword));
    }

    /**
     * Упоминание: ник игрока (если включено) или любое из ключевых слов.
     * Пустые элементы списка игнорируются.
     *
     * @param plainLower текст сообщения уже в нижнем регистре
     * @param playerName ник локального игрока либо {@code null}, если игрока нет
     */
    public boolean mentionsPlayer(String plainLower, String playerName,
                                  boolean usePlayerName, List<String> keywords) {
        if (usePlayerName && playerName != null) {
            String name = playerName.toLowerCase();
            if (!name.isBlank() && plainLower.contains(name)) return true;
        }
        if (keywords == null) return false;
        for (String keyword : keywords) {
            if (keyword != null && !keyword.isBlank()
                    && plainLower.contains(keyword.toLowerCase())) {
                return true;
            }
        }
        return false;
    }

    /** Забыть последнее своё сообщение (например, при разрыве соединения). */
    public void reset() {
        lastSentLower = null;
        lastSentMs = 0L;
    }
}
