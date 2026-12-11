package com.wairesd.batmine.batclient.core.quickchat;

import com.wairesd.batmine.batclient.core.config.ClientSettings;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Решение «команда или сообщение» и обращение с пустыми слотами: сверено с
 * прежними {@code QuickChatHandler.fireSlot}/{@code send}.
 */
class QuickChatSenderTest {

    /** Записывает, что реально ушло в сетевой слой. */
    private static final class Recording implements QuickChatSender.Sink {
        final List<String> sent = new ArrayList<>();
        @Override public void sendCommand(String commandWithoutSlash) { sent.add("COMMAND:" + commandWithoutSlash); }
        @Override public void sendChat(String message)                { sent.add("CHAT:" + message); }
    }

    @Test
    void prefixConstantIsPinned() {
        assertEquals("/", QuickChatSender.COMMAND_PREFIX);
    }

    @Test
    void decisionMatchesLegacyForEveryText() {
        String[] texts = {
            "/home", "/", "//tp", " /home 1 ", "привет", "   ", "  \t ", "/cmd a/b/c",
            "\\home", "cmd", "/ ", "/cmd\n", "ЁЛКА", "/ЁЛКА",
        };
        for (String raw : texts) {
            String legacy = (raw == null || raw.isBlank()) ? null : LegacyQuickChatBaseline.legacySend(raw.trim());
            Recording rec = new Recording();
            QuickChatSender.send(raw, rec);
            String actual = rec.sent.isEmpty() ? null : rec.sent.get(0);
            assertEquals(legacy, actual, "текст «" + raw + "»");
            assertEquals(legacy == null ? 0 : 1, rec.sent.size(), "не больше одного выстрела: " + rec.sent);
        }
    }

    @Test
    void blankAndNullCommandsSendNothing() {
        for (String raw : new String[] { null, "", " ", "\t\t", "   \n " }) {
            Recording rec = new Recording();
            QuickChatSender.send(raw, rec);
            assertTrue(rec.sent.isEmpty(), "текст «" + raw + "» не должен ничего отправлять");
            assertEquals(QuickChatSender.Destination.NONE, QuickChatSender.plan(raw).destination());
            assertEquals("", QuickChatSender.plan(raw).payload());
        }
    }

    @Test
    void outOfRangeSlotMatchesLegacyGuard() {
        String[] cmds = { "/a", "/b" };
        ClientSettings s = settingsWith(cmds, new int[] { 16, 17 });
        for (int slot : new int[] { 0, 1, 2, 9 }) {
            String legacy = LegacyQuickChatBaseline.legacyFireSlot(cmds, slot);
            Recording rec = new Recording();
            QuickChatSender.send(QuickChatBinds.commandAt(s, slot), rec);
            String actual = rec.sent.isEmpty() ? null : rec.sent.get(0);
            assertEquals(legacy, actual, "слот " + slot);
        }
        // Отрицательный слот прежний код не передавал никогда (цикл с нуля);
        // ядро на нём молчит, вместо индекса за границей массива.
        Recording rec = new Recording();
        QuickChatSender.send(QuickChatBinds.commandAt(s, -1), rec);
        assertTrue(rec.sent.isEmpty());
    }

    @Test
    void commandLosesOnlyTheLeadingSlash() {
        assertEquals("home", QuickChatSender.plan("/home").payload());
        assertEquals("home", QuickChatSender.plan("  /home  ").payload());
        assertEquals("/tp", QuickChatSender.plan("//tp").payload());
        assertEquals("", QuickChatSender.plan("/").payload());
        assertEquals(QuickChatSender.Destination.CHAT, QuickChatSender.plan("hi").destination());
        assertEquals("hi", QuickChatSender.plan("hi").payload());
    }

    private static ClientSettings settingsWith(String[] cmds, int[] keys) {
        ClientSettings s = new ClientSettings();
        s.quickChatCommands = cmds;
        s.quickChatKeys     = keys;
        s.quickChatRepeat   = new boolean[keys.length];
        return s;
    }
}
