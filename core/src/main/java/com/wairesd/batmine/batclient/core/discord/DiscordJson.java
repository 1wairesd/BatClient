package com.wairesd.batmine.batclient.core.discord;

/**
 * Минимальная сборка JSON для Discord IPC.
 *
 * <p>Рукописная, а не через Gson: порядок ключей в {@code SET_ACTIVITY} фиксированный и
 * читается в логах, а зависимость от Gson в ядре только ради трёх строк не нужна.
 */
public final class DiscordJson {

    private DiscordJson() {}

    /** Экранирование для вставки внутрь JSON-строки в кавычках. */
    public static String escape(String value) {
        if (value == null) return "";
        StringBuilder out = new StringBuilder(value.length() + 8);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\' -> out.append("\\\\");
                case '"'  -> out.append("\\\"");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    // Управляющие символы ломают JSON целиком — выводим их Unicode-escape'ом.
                    if (c < 0x20) {
                        out.append('\\').append('u').append(String.format("%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.toString();
    }

    /** Тело HANDSHAKE-фрейма: {@code {"v":1,"client_id":"..."}}. */
    public static String handshake(String clientId) {
        return "{\"v\":1,\"client_id\":\"" + escape(clientId) + "\"}";
    }

    /** Тело CLOSE-фрейма — тот же envelope, что и у HANDSHAKE. */
    public static String close(String clientId) {
        return handshake(clientId);
    }
}
