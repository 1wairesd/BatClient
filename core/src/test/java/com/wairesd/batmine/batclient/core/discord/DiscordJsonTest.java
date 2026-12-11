package com.wairesd.batmine.batclient.core.discord;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * Экранирование JSON-строк. До рефакторинга CLOSE-фрейм собирался конкатенацией без
 * экранирования, а HANDSHAKE — через Gson: два разных результата для одного и того же
 * app id. Теперь путь один.
 */
class DiscordJsonTest {

    @Test
    void escapesJsonStructuralCharacters() {
        assertEquals("a\\\"b", DiscordJson.escape("a\"b"));
        assertEquals("a\\\\b", DiscordJson.escape("a\\b"));
        assertEquals("a\\nb", DiscordJson.escape("a\nb"));
        assertEquals("a\\rb", DiscordJson.escape("a\rb"));
        assertEquals("a\\tb", DiscordJson.escape("a\tb"));
    }

    @Test
    void escapesControlCharactersAsUnicode() {
        String bell = String.valueOf((char) 7);
        // Ожидаем буквальный текст a\u0007b (9 символов), а не BEL внутри строки.
        String expected = "a" + (char) 92 + "u0007b";
        assertEquals(expected, DiscordJson.escape("a" + bell + "b"));
    }

    @Test
    void treatsNullAsEmptyString() {
        // Конфиг может содержать явный null: раньше это было NPE в фоновом потоке.
        assertEquals("", DiscordJson.escape(null));
    }

    @Test
    void leavesPlainTextAndNonAsciiUntouched() {
        assertEquals("mc.batmine.org", DiscordJson.escape("mc.batmine.org"));
        assertEquals("Играет на сервере", DiscordJson.escape("Играет на сервере"));
    }

    @Test
    void handshakeMatchesLegacyShape() {
        assertEquals("{\"v\":1,\"client_id\":\"1544358686124806187\"}",
                DiscordJson.handshake("1544358686124806187"));
    }

    @Test
    void closeUsesSameEnvelopeAsHandshake() {
        assertEquals(DiscordJson.handshake("123"), DiscordJson.close("123"));
    }

    @Test
    void handshakeEscapesQuotedAppId() {
        // Пользовательский app id из конфига не должен ломать кадр.
        assertEquals("{\"v\":1,\"client_id\":\"1\\\"2\"}", DiscordJson.handshake("1\"2"));
    }
}
