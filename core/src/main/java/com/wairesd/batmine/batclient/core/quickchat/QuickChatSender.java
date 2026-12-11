package com.wairesd.batmine.batclient.core.quickchat;

/**
 * Решение «что отправить» по тексту бинда: слэш в начале — команда серверу,
 * иначе — сообщение в чат.
 *
 * <p>Трим, проверка пустоты и отсечение слэша были написаны заново в каждой
 * версии; здесь они одни. Отправка (типы игроков и сетевые методы) остаётся
 * версионной — {@link Sink} реализует её в адаптере.</p>
 */
public final class QuickChatSender {

    /** Префикс, отделяющий команду от сообщения. */
    public static final String COMMAND_PREFIX = "/";

    /** Куда уходит текст бинда. */
    public enum Destination { NONE, COMMAND, CHAT }

    /** Итог разбора: куда отправлять и текст без ведущего слэша. */
    public record Outbound(Destination destination, String payload) {
        static final Outbound SKIP = new Outbound(Destination.NONE, "");
    }

    /** Версионный способ фактической отправки. */
    public interface Sink {
        void sendCommand(String commandWithoutSlash);
        void sendChat(String message);
    }

    private QuickChatSender() {}

    /** Разбор без побочных эффектов — отдельно, чтобы решение можно было проверить. */
    public static Outbound plan(String raw) {
        if (raw == null || raw.isBlank()) return Outbound.SKIP;
        String cmd = raw.trim();
        return cmd.startsWith(COMMAND_PREFIX)
            ? new Outbound(Destination.COMMAND, cmd.substring(COMMAND_PREFIX.length()))
            : new Outbound(Destination.CHAT, cmd);
    }

    /** Отправка текста через версионный канал. Пустой текст не отправляется ничего. */
    public static void send(String raw, Sink sink) {
        Outbound outbound = plan(raw);
        switch (outbound.destination()) {
            case COMMAND -> sink.sendCommand(outbound.payload());
            case CHAT    -> sink.sendChat(outbound.payload());
            case NONE    -> { /* пустой слот: молча пропускаем, как раньше */ }
        }
    }
}
