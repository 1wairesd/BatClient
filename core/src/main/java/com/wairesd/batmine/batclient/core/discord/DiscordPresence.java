package com.wairesd.batmine.batclient.core.discord;

/**
 * Как из состояния игры получается текст Rich Presence, и как этот текст упаковывается
 * в команду {@code SET_ACTIVITY}.
 *
 * <p>Чистая функция над immutable-снимком: снимок формирует версионный адаптер
 * только из клиентского треда, фоновый поток читает уже готовый результат.
 * Это закрывает гонку, когда планировщик Discord обращался к состоянию игры напрямую.
 */
public final class DiscordPresence {

    public static final String DEFAULT_APP_ID       = "1544358686124806187";
    public static final String FALLBACK_STATE       = "BatMine";
    public static final String DETAILS_MULTIPLAYER  = "Играет на сервере";
    public static final String DETAILS_SINGLEPLAYER = "Одиночная игра";
    public static final String DETAILS_MAIN_MENU    = "В главном меню";

    private DiscordPresence() {}

    /**
     * Снимок состояния игры, переданный из клиентского треда.
     *
     * @param inGame            игрок в мире (одиночном или серверном)
     * @param serverAddress     адрес подключения, {@code null} для одиночной игры
     * @param configuredState   значение из настройки {@code discordRpcState} (может быть {@code null})
     * @param configuredDetails значение из настройки {@code discordRpcDetails} (может быть {@code null})
     */
    public record Snapshot(boolean inGame,
                           String serverAddress,
                           String configuredState,
                           String configuredDetails) {}

    /** Готовые строки presence. */
    public record Text(String details, String state) {}

    /** Резолв строк по снимку. Совпадает с поведением до рефакторинга для валидных конфигов. */
    public static Text resolve(Snapshot snapshot) {
        String details;
        String state;

        if (snapshot.inGame() && notBlank(snapshot.serverAddress())) {
            details = DETAILS_MULTIPLAYER;
            state   = snapshot.serverAddress();
        } else if (snapshot.inGame()) {
            details = DETAILS_SINGLEPLAYER;
            state   = blankToFallback(snapshot.configuredState());
        } else {
            details = DETAILS_MAIN_MENU;
            state   = blankToFallback(snapshot.configuredState());
        }

        if (notBlank(snapshot.configuredDetails())) {
            details = snapshot.configuredDetails();
        }
        return new Text(details, state);
    }

    /** Тело FRAME-команды SET_ACTIVITY. */
    public static String setActivityCommand(Text text, long startTimestamp, long pid, String nonce) {
        return "{"
            + "\"cmd\":\"SET_ACTIVITY\","
            + "\"args\":{"
            +   "\"pid\":" + pid + ","
            +   "\"activity\":{"
            +     "\"details\":\"" + DiscordJson.escape(text.details()) + "\","
            +     "\"state\":\"" + DiscordJson.escape(text.state()) + "\","
            +     "\"timestamps\":{\"start\":" + startTimestamp + "},"
            +     "\"instance\":false"
            +   "}"
            + "},"
            + "\"nonce\":\"" + DiscordJson.escape(nonce) + "\""
            + "}";
    }

    public static String blankToFallback(String value) {
        return notBlank(value) ? value : FALLBACK_STATE;
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
