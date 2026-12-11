package com.wairesd.batmine.batclient.core.quickchat;

import com.wairesd.batmine.batclient.core.config.ClientConfigStore;
import com.wairesd.batmine.batclient.core.config.ClientSettings;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Модель бинда и её перевод в формат конфига: массивы в JSON обязаны остаться
 * теми же (обратная совместимость — §8), а рассинхрон длин не должен ни во что
 * упираться.
 */
class QuickChatBindsTest {

    private static ClientSettings settings(String[] cmds, int[] keys, boolean[] rep) {
        ClientSettings s = new ClientSettings();
        s.quickChatCommands = cmds;
        s.quickChatKeys     = keys;
        s.quickChatRepeat   = rep;
        return s;
    }

    @Test
    void emptySlotDefaultsMatchLegacyEditor() {
        // прежний «+ Добавить бинд»: commands.add(""); keys.add(-1); repeats.add(false);
        QuickChatBind bind = QuickChatBind.empty();
        assertEquals("", bind.command());
        assertEquals(-1, bind.code());
        assertFalse(bind.repeat());
        assertTrue(bind.isEmpty());
        assertTrue(bind.toggleRepeat());
        assertFalse(bind.toggleRepeat());
    }

    @Test
    void readSkipsBlankCommandsLikeTheEditorDid() {
        ClientSettings s = settings(
                new String[] { "/home", "   ", null, "привет" },
                new int[] { 16, 17, 18, 19 },
                new boolean[] { true, true, true, false });

        List<QuickChatBind> binds = QuickChatBinds.read(s);
        assertEquals(2, binds.size());
        assertEquals("/home", binds.get(0).command());
        assertEquals(16, binds.get(0).code());
        assertTrue(binds.get(0).repeat());
        assertEquals("привет", binds.get(1).command());
        // индекс 3: repeat[3] == false, а не «наследие» предыдущего слота
        assertFalse(binds.get(1).repeat());
    }

    @Test
    void repeatShorterThanCommandsReadsAsFalse() {
        ClientSettings s = settings(
                new String[] { "/a", "/b", "/c" },
                new int[] { 16, 17, 18 },
                new boolean[] { true });

        List<QuickChatBind> binds = QuickChatBinds.read(s);
        assertEquals(3, binds.size());
        assertTrue(binds.get(0).repeat());
        assertFalse(binds.get(1).repeat());
        assertFalse(binds.get(2).repeat());
    }

    @Test
    void nullArraysDoNotCrash() {
        ClientSettings s = new ClientSettings();
        s.quickChatCommands = null;
        s.quickChatKeys = null;
        s.quickChatRepeat = null;
        assertEquals(0, QuickChatBinds.slotCount(s));
        assertTrue(QuickChatBinds.read(s).isEmpty());
        assertEquals(0, QuickChatBinds.countFilled(s));
        assertNull(QuickChatBinds.commandAt(s, 0));
    }

    @Test
    void readStopsAtShortestArray() {
        // В живом конфиге массивы согласованы validate(); здесь проверка, что ядро
        // не читает за границу и не тонет, если конфиг поправили руками.
        ClientSettings s = settings(
                new String[] { "/a", "/b", "/c" },
                new int[] { 16, 17 },
                new boolean[] { true, true, true });
        assertEquals(2, QuickChatBinds.slotCount(s));
        assertEquals(2, QuickChatBinds.read(s).size());
        // команда длиннее клавиш — прежний экран падал на keys[2]; ядро не падает
        assertEquals(2, QuickChatBinds.countFilled(s));
    }

    @Test
    void writeKeepsOrderAndProducesThreeAlignedArrays() {
        ClientSettings s = settings(new String[0], new int[0], new boolean[0]);
        List<QuickChatBind> binds = List.of(
                new QuickChatBind("/home", 16, true),
                new QuickChatBind("  /tp 1 2 3  ", BindCode.SCROLL_UP, false),
                new QuickChatBind("", BindCode.encodeMouse(1), true));
        QuickChatBinds.write(s, binds);

        // текст пишется как есть (не тримится): прежний save() тоже писал поле целиком
        assertEquals(3, s.quickChatCommands.length);
        assertEquals(3, s.quickChatKeys.length);
        assertEquals(3, s.quickChatRepeat.length);
        assertEquals("/home", s.quickChatCommands[0]);
        assertEquals("  /tp 1 2 3  ", s.quickChatCommands[1]);
        assertEquals("", s.quickChatCommands[2]);
        assertEquals(16, s.quickChatKeys[0]);
        assertEquals(BindCode.SCROLL_UP, s.quickChatKeys[1]);
        assertEquals(2001, s.quickChatKeys[2]);
        assertTrue(s.quickChatRepeat[0]);
        assertFalse(s.quickChatRepeat[1]);
        assertTrue(s.quickChatRepeat[2]);
    }

    @Test
    void roundTripPreservesEveryField() {
        ClientSettings s = settings(
                new String[] { "/a", "текст", "/c" },
                new int[] { 16, 2001, 3002 },
                new boolean[] { false, true, false });
        List<QuickChatBind> binds = QuickChatBinds.read(s);
        QuickChatBinds.write(s, binds);

        assertEquals(List.of("/a", "текст", "/c"),
                List.of(s.quickChatCommands[0], s.quickChatCommands[1], s.quickChatCommands[2]));
        assertEquals(16, s.quickChatKeys[0]);
        assertEquals(2001, s.quickChatKeys[1]);
        assertEquals(3002, s.quickChatKeys[2]);
        assertFalse(s.quickChatRepeat[0]);
        assertTrue(s.quickChatRepeat[1]);
        List<QuickChatBind> again = QuickChatBinds.read(s);
        assertEquals(binds.size(), again.size());
        for (int i = 0; i < again.size(); i++) {
            assertEquals(binds.get(i).command(), again.get(i).command());
            assertEquals(binds.get(i).code(), again.get(i).code());
            assertEquals(binds.get(i).repeat(), again.get(i).repeat());
        }
    }

    @Test
    void jsonShapeStaysBackwardCompatible() {
        ClientSettings s = settings(new String[] { "/home" }, new int[] { 16 }, new boolean[] { true });
        s.quickChatRepeatIntervalTicks = 5;
        String json = ClientConfigStore.toJson(s);
        // прежние имена и тип: массивы, а не список объектов
        assertTrue(json.contains("\"quickChatCommands\": ["), json);
        assertTrue(json.contains("\"quickChatKeys\": ["), json);
        assertTrue(json.contains("\"quickChatRepeat\": ["), json);
        assertTrue(json.contains("\"quickChatRepeatIntervalTicks\": 5"), json);
        assertFalse(json.contains("\"binds\":"), "нового поля в конфиге быть не должно");
    }

    @Test
    void countFilledAndCommandAtMatchLegacyLoops() {
        ClientSettings s = settings(
                new String[] { "/a", "  ", "c", null },
                new int[] { 16, 17, 18, 19 },
                new boolean[4]);
        // прежний totalBinds(): непустых команд
        assertEquals(2, QuickChatBinds.countFilled(s));
        assertEquals("/a", QuickChatBinds.commandAt(s, 0));
        assertEquals("c", QuickChatBinds.commandAt(s, 2));
        assertNull(QuickChatBinds.commandAt(s, 3));   // null-команда остаётся null
        assertNull(QuickChatBinds.commandAt(s, 4));
        assertNull(QuickChatBinds.commandAt(s, -1));
    }
}
