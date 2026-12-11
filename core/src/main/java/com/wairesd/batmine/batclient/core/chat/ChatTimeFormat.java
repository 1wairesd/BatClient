package com.wairesd.batmine.batclient.core.chat;

/**
 * Форматы отметок времени: допустимые значения, их цикл и понятные подписи
 * для экрана (§11 — состояние экрана и его тексты отделены от виджетов).
 *
 * <p>Значения — это паттерны {@code java.time}, которые {@code ChatMessage.timestamp}
 * пишет в чат, поэтому список остался строковым: прежний конфиг с любым другим
 * значением продолжает работать, а подпись для него показывает само значение
 * (как в старом {@code default -> fmt}).</p>
 */
public final class ChatTimeFormat {

    private ChatTimeFormat() {}

    public static final String HOURS_MINUTES         = "HH:mm";
    public static final String HOURS_MINUTES_SECONDS = "HH:mm:ss";
    public static final String MINUTES_SECONDS       = "mm:ss";
    public static final String TWELVE_HOUR           = "h:mm a";

    /** Значение по умолчанию и цель цикла для незнакомого формата. */
    public static final String DEFAULT = HOURS_MINUTES;

    /** {@code null} трактуем как формат по умолчанию — прежняя строчка {@code if (fmt == null) fmt = "HH:mm";}. */
    public static String normalize(String fmt) {
        return fmt == null ? DEFAULT : fmt;
    }

    /** Подпись формата с примером вывода. */
    public static String label(String fmt) {
        return switch (normalize(fmt)) {
            case HOURS_MINUTES         -> "Часы:Минуты (14:03)";
            case HOURS_MINUTES_SECONDS -> "С секундами (14:03:27)";
            case MINUTES_SECONDS       -> "Минуты:Секунды (03:27)";
            case TWELVE_HOUR           -> "12-часовой (2:03 PM)";
            default                    -> normalize(fmt);
        };
    }

    /** Следующий формат цикла HH:mm → HH:mm:ss → mm:ss → h:mm a → HH:mm. */
    public static String next(String fmt) {
        return switch (normalize(fmt)) {
            case HOURS_MINUTES         -> HOURS_MINUTES_SECONDS;
            case HOURS_MINUTES_SECONDS -> MINUTES_SECONDS;
            case MINUTES_SECONDS       -> TWELVE_HOUR;
            default                    -> DEFAULT;
        };
    }
}
