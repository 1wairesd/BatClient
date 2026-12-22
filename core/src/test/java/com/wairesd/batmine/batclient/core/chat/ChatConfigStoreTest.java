package com.wairesd.batmine.batclient.core.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Форма {@code batclient-chat.json} должна остаться прежней: пользовательский конфиг
 * не имеет права измениться или потеряться после рефакторинга.
 */
class ChatConfigStoreTest {

    private static final Gson LEGACY_GSON = new GsonBuilder().setPrettyPrinting().create();

    @Test
    void serializedFormMatchesCurrentSchema() {
        ChatState state = state();
        state.enabled = true;
        state.showTimestamps = true;
        state.timestampFormat = "HH:mm:ss";
        state.pingEnabled = false;
        state.pingUsePlayerName = false;
        state.pingKeywords = new ArrayList<>(List.of("batmine", "алмазы"));
        state.pingSound = "minecraft:entity.experience_orb.pickup";
        state.pingVolume = 0.4f;
        state.smoothAppear = false;
        state.copyEnabled = false;
        state.stackMessages = false;
        state.copyModifierKey = 225;
        state.excludeFilteredFromAll = false;

        ChatWindow win = new ChatWindow("Основной", 4, 40, 320, 90);
        ChatTab all = win.addTab("Все", true);
        ChatTab filtered = win.addTab("Бой", false);
        filtered.useRegex = true;
        filtered.filters = new ArrayList<>(List.of("^\\[", "умер"));
        ChatTab last = win.addTab("Личные", false);
        last.filters = new ArrayList<>(List.of("лс"));
        state.getWindows().add(win);
        // messages — transient, не должен попасть в JSON даже будучи заполненным
        all.addMessage(new ChatMessage("x", "x", 1), true, false);
        filtered.addMessage(new ChatMessage("умер", "умер", 2), false, false);
        last.markRead();

        ExpectedSaveData expected = new ExpectedSaveData();
        expected.enabled = state.enabled;
        expected.windows = new ArrayList<Object>(state.getWindows());
        expected.showTimestamps = state.showTimestamps;
        expected.timestampFormat = state.timestampFormat;
        expected.pingEnabled = state.pingEnabled;
        expected.pingUsePlayerName = state.pingUsePlayerName;
        expected.pingKeywords = state.pingKeywords;
        expected.pingSound = state.pingSound;
        expected.pingVolume = state.pingVolume;
        expected.smoothAppear = state.smoothAppear;
        expected.copyEnabled = state.copyEnabled;
        expected.stackMessages = state.stackMessages;
        expected.copyModifierKey = state.copyModifierKey;
        expected.excludeFilteredFromAll = state.excludeFilteredFromAll;

        String mine = ChatConfigStore.toJson(state);
        assertEquals(LEGACY_GSON.toJson(expected), mine);
        assertFalse(mine.contains("\"messages\""), "runtime-буфер утёк в JSON");
        assertFalse(mine.contains("\"scroll\""), "runtime-прокрутка утёкла в JSON");
        assertFalse(mine.contains("\"unread\""), "runtime-unread утёк в JSON");
        assertFalse(mine.contains("\"pingKeyword\""), "устаревшее одиночное поле не должно писаться");
    }

    @Test
    void legacySingleKeywordConfigMigratesIntoKeywordList() {
        LegacyChatBaseline.LegacySaveData legacy = new LegacyChatBaseline.LegacySaveData();
        legacy.pingKeyword = "batmine";
        legacy.pingSound = "minecraft:ui.button.click";
        String json = LEGACY_GSON.toJson(legacy);

        ChatState state = state();
        ChatConfigStore.apply(state, LEGACY_GSON.fromJson(json, ChatConfigStore.Data.class));

        assertEquals(List.of("batmine"), state.pingKeywords);
        String written = ChatConfigStore.toJson(state);
        assertFalse(written.contains("\"pingKeyword\""), "старое поле не должно оставаться в новом конфиге");
        assertTrue(written.contains("\"pingKeywords\""));
    }

    @Test
    void defaultConfigFileIsStillReadableAndRoundTrips(@TempDir Path directory) throws IOException {
        Path file = directory.resolve("batclient-chat.json");

        ChatState state = state();
        state.enabled = true;
        ChatWindow win = new ChatWindow("Основной", 4, 40, 320, 90);
        win.addTab("Все", true);
        state.getWindows().add(win);

        ChatConfigStore.write(file, state);
        String written = Files.readString(file);

        ChatState restored = state();
        assertTrue(ChatConfigStore.readInto(file, restored));
        assertEquals(written, ChatConfigStore.toJson(restored), "round-trip изменил конфиг");
        assertEquals(state.getWindows().get(0).tabs.size(), restored.getWindows().get(0).tabs.size());
        assertNotNull(restored.getWindows().get(0).getSelectedTab());
        assertTrue(restored.getWindows().get(0).getSelectedTab().showAll);
    }

    @Test
    void missingFileAndEmptyFileKeepDefaults(@TempDir Path directory) throws IOException {
        Path absent = directory.resolve("nope.json");
        assertFalse(ChatConfigStore.readInto(absent, state()));

        Path empty = directory.resolve("empty.json");
        Files.writeString(empty, "");
        ChatState state = state();
        assertFalse(ChatConfigStore.readInto(empty, state));
        assertTrue(state.pingEnabled, "пустой файл не должен выключать пинг");
    }

    @Test
    void partialConfigKeepsDefaultsForAbsentKeys() {
        // ровно то, что писал бы пользователь руками: часть ключей отсутствует
        String json = "{\n"
                + "  \"enabled\": true,\n"
                + "  \"timestampFormat\": \"HH:mm:ss\",\n"
                + "  \"pingSound\": \"minecraft:ui.button.click\",\n"
                + "  \"windows\": []\n"
                + "}";
        ChatState state = state();
        ChatConfigStore.apply(state, LEGACY_GSON.fromJson(json, ChatConfigStore.Data.class));

        assertTrue(state.enabled);
        assertTrue(state.pingEnabled, "отсутствующий ключ не должен превращаться в false");
        assertTrue(state.pingUsePlayerName);
        assertTrue(state.smoothAppear);
        assertTrue(state.copyEnabled);
        assertTrue(state.stackMessages);
        assertTrue(state.excludeFilteredFromAll);
        assertEquals("HH:mm:ss", state.timestampFormat);
        assertEquals("minecraft:ui.button.click", state.pingSound);
        assertEquals(225, state.copyModifierKey, "отсутствующий модификатор сохраняет умолчание версии");
        assertEquals(1.0f, state.pingVolume);
        assertTrue(state.pingKeywords.isEmpty(), "без ключей список ключевых слов пуст");
    }

    @Test
    void legacyGlfwModifierSurvivesAsProvidedByVersion() {
        // 1.21 хранит GLFW-код (304); ядро обязано перенести его без интерпретации
        String json = "{\"copyModifierKey\": 304}";
        ChatState state = state();
        ChatConfigStore.apply(state, LEGACY_GSON.fromJson(json, ChatConfigStore.Data.class));
        assertEquals(304, state.copyModifierKey);
    }

    @Test
    void corruptJsonThrowsForTheVersionLayerToLog(@TempDir Path directory) throws IOException {
        Path broken = directory.resolve("batclient-chat.json");
        Files.writeString(broken, "{ это не json");
        ChatState state = state();
        assertThrows(JsonSyntaxException.class, () -> ChatConfigStore.readInto(broken, state));
        assertTrue(state.pingEnabled, "до сбоя состояние не должно измениться");
    }

    @Test
    void nullWindowEntriesAreSkippedInsteadOfCrashingLoad() {
        String json = "{\"windows\": [null, {\"name\": \"Окно\", \"tabs\": null}]}";
        ChatState state = state();
        ChatConfigStore.apply(state, LEGACY_GSON.fromJson(json, ChatConfigStore.Data.class));

        assertEquals(1, state.getWindows().size());
        ChatWindow win = state.getWindows().get(0);
        assertNotNull(win.tabs);
        win.addTab("Все", true);
        // после загрузки runtime-поля обязаны быть пригодны к работе
        win.distribute(new ChatMessage("a", "a", 1), false, true);
        assertEquals(1, win.tabs.get(0).messages.size());
        assertFalse(state.getWindows().get(0).tabs.isEmpty());
    }

    @Test
    void zeroOrNegativeScaleIsRepairedOnLoad() {
        String json = "{\"windows\": [{\"name\": \"О\", \"scale\": 0.0, \"tabs\": []},"
                + " {\"name\": \"О2\", \"scale\": -2.0, \"tabs\": []}]}";
        ChatState state = state();
        ChatConfigStore.apply(state, LEGACY_GSON.fromJson(json, ChatConfigStore.Data.class));

        assertEquals(1.0, state.getWindows().get(0).scale);
        assertEquals(1.0, state.getWindows().get(1).scale);
    }

    @Test
    void anchorsDefaultToFalseForOldConfigsAndSurviveRoundTrip() {
        String legacy = "{\"windows\": [{\"id\": \"a\", \"name\": \"О\", \"x\": 2, \"y\": 40,"
                + " \"width\": 320, \"height\": 90, \"scale\": 1.0, \"tabs\": [], \"selectedTab\": 0}]}";
        ChatState state = state();
        ChatConfigStore.apply(state, LEGACY_GSON.fromJson(legacy, ChatConfigStore.Data.class));
        ChatWindow loaded = state.getWindows().get(0);
        assertFalse(loaded.anchorRight, "старый конфиг без ключа не привязан к правому краю");
        assertFalse(loaded.anchorTop, "старый конфиг без ключа не привязан к верхнему краю");

        loaded.anchorRight = true;
        loaded.anchorTop = true;
        ChatState restored = state();
        ChatConfigStore.apply(restored,
                LEGACY_GSON.fromJson(ChatConfigStore.toJson(state), ChatConfigStore.Data.class));
        assertTrue(restored.getWindows().get(0).anchorRight);
        assertTrue(restored.getWindows().get(0).anchorTop);
    }

    @Test
    void writeIsAtomicAndLeavesNoTemporaryFile(@TempDir Path directory) throws IOException {
        Path file = directory.resolve("batclient-chat.json");
        ChatState state = state();
        ChatWindow win = new ChatWindow("Основной", 4, 40, 320, 90);
        win.addTab("Все", true);
        state.getWindows().add(win);

        ChatConfigStore.write(file, state);
        ChatConfigStore.write(file, state);

        try (var files = Files.list(directory)) {
            List<String> names = files.map(p -> p.getFileName().toString()).toList();
            assertEquals(List.of("batclient-chat.json"), names, "остались временные файлы: " + names);
        }
    }

    /** Форма нового конфига: то же, что {@link ChatConfigStore.Data}, но без устаревшего поля. */
    private static final class ExpectedSaveData {
        boolean enabled;
        List<Object> windows;
        boolean showTimestamps;
        String  timestampFormat;
        boolean pingEnabled = true;
        boolean pingUsePlayerName = true;
        List<String> pingKeywords;
        String  pingSound;
        float   pingVolume = 1.0f;
        boolean smoothAppear = true;
        boolean copyEnabled = true;
        boolean stackMessages = true;
        int     copyModifierKey = 225;
        boolean excludeFilteredFromAll = true;
    }

    private static ChatState state() {
        return new ChatState(225);
    }
}
