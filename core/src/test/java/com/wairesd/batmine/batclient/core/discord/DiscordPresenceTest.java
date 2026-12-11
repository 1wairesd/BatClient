package com.wairesd.batmine.batclient.core.discord;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Характеризация резолва строк presence и wire-формата SET_ACTIVITY — поведение
 * перенесено из {@code DiscordRPCManager.buildActivityPayload()} без изменений
 * для валидных конфигов.
 */
class DiscordPresenceTest {

    private static DiscordPresence.Snapshot server(String address, String state, String details) {
        return new DiscordPresence.Snapshot(true, address, state, details);
    }

    @Test
    void multiplayerShowsServerAddress() {
        DiscordPresence.Text text = DiscordPresence.resolve(server("mc.batmine.org", "", ""));

        assertEquals("Играет на сервере", text.details());
        assertEquals("mc.batmine.org", text.state());
    }

    @Test
    void singleplayerUsesConfiguredState() {
        DiscordPresence.Text text = DiscordPresence.resolve(server(null, "Копаю", ""));

        assertEquals("Одиночная игра", text.details());
        assertEquals("Копаю", text.state());
    }

    @Test
    void singleplayerFallsBackToBatMineWhenStateBlank() {
        DiscordPresence.Text text = DiscordPresence.resolve(server(null, "   ", ""));

        assertEquals("BatMine", text.state());
    }

    @Test
    void menuWhenNotInGame() {
        DiscordPresence.Text text = DiscordPresence.resolve(
                new DiscordPresence.Snapshot(false, null, "", ""));

        assertEquals("В главном меню", text.details());
        assertEquals("BatMine", text.state());
    }

    @Test
    void configuredDetailsOverridesEveryContext() {
        for (DiscordPresence.Snapshot snapshot : new DiscordPresence.Snapshot[] {
                server("mc.batmine.org", "", "Переопределение"),
                server(null, "", "Переопределение"),
                new DiscordPresence.Snapshot(false, null, "", "Переопределение") }) {
            assertEquals("Переопределение", DiscordPresence.resolve(snapshot).details());
        }
    }

    @Test
    void nullAddressDoesNotCrashPresence() {
        // До рефакторинга server.ip == null приводил к NPE внутри фонового потока
        // и молча убивало периодическое обновление.
        DiscordPresence.Text text = DiscordPresence.resolve(new DiscordPresence.Snapshot(true, null, null, null));

        assertEquals("Одиночная игра", text.details());
        assertEquals("BatMine", text.state());
    }

    @Test
    void blankAddressIsNotShownAsEmptyState() {
        DiscordPresence.Text text = DiscordPresence.resolve(server("   ", "", ""));

        assertEquals("Одиночная игра", text.details());
    }

    @Test
    void setActivityCommandKeepsTheLegacyWireShape() {
        String command = DiscordPresence.setActivityCommand(
                new DiscordPresence.Text("Играет на сервере", "mc.batmine.org"),
                1700000000L, 4242L, "0f6c0a5e-1111-2222-3333-444455556666");

        assertEquals("{\"cmd\":\"SET_ACTIVITY\",\"args\":{\"pid\":4242,"
                + "\"activity\":{\"details\":\"Играет на сервере\",\"state\":\"mc.batmine.org\","
                + "\"timestamps\":{\"start\":1700000000},\"instance\":false}},"
                + "\"nonce\":\"0f6c0a5e-1111-2222-3333-444455556666\"}", command);
    }

    @Test
    void setActivityCommandEscapesUserValues() {
        String command = DiscordPresence.setActivityCommand(
                new DiscordPresence.Text("a\"b", "c\\d"), 1L, 2L, "n");

        assertTrue(command.contains("\"details\":\"a\\\"b\""), command);
        assertTrue(command.contains("\"state\":\"c\\\\d\""), command);
    }

    @Test
    void defaultAppIdIsThePublishedOne() {
        assertEquals("1544358686124806187", DiscordPresence.DEFAULT_APP_ID);
    }
}
