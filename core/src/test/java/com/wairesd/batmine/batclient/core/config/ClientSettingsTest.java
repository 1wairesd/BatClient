package com.wairesd.batmine.batclient.core.config;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Платформо-независимая логика модели настроек: согласование массивов биндов,
 * валидация после произвольного JSON и единая точка записи из UI.
 */
class ClientSettingsTest {

    /** Gson точно такой же, как у прежнего BatClientConfig. */
    private static final Gson LEGACY_GSON = new GsonBuilder().setPrettyPrinting().create();

    /** Ключи удалённых оптимизаций: в legacy-модели они есть, в текущей — нет. */
    private static final List<String> REMOVED_KEYS = List.of(
            "particleCulling", "textRenderCache", "invisibleArmorStandSkip");

    /** Пишет в память и считает обращения — проверки «не забыть save()». */
    private static final class RecordingStore implements ClientSettings.Store {
        final List<String> writes = new ArrayList<>();
        ClientSettings snapshot;

        @Override public void write(ClientSettings settings) {
            writes.add(ClientConfigStore.toJson(settings));
            snapshot = settings;
        }

        @Override public void read(ClientSettings settings) {}
    }

    @Test
    void freshModelMatchesLegacyDefaults() {
        ClientSettings mine = new ClientSettings();
        LegacyConfigBaseline.LegacyConfig legacy = new LegacyConfigBaseline.LegacyConfig();

        JsonObject mineTree = JsonParser.parseString(ClientConfigStore.toJson(mine)).getAsJsonObject();
        JsonObject legacyTree = JsonParser.parseString(LEGACY_GSON.toJson(legacy)).getAsJsonObject();
        for (String key : legacyTree.keySet()) {
            if (REMOVED_KEYS.contains(key)) {
                assertFalse(mineTree.has(key), "ключ удалённой оптимизации не пишется: " + key);
                continue;
            }
            assertEquals(legacyTree.get(key), mineTree.get(key),
                    "значение по умолчанию разошлось с прежним BatClientConfig: " + key);
        }
        assertEquals(legacyTree.size() - REMOVED_KEYS.size() + 3, mineTree.size(),
                "новые поля дописаны в конец");
        assertTrue(mine.updateAutoCheck);
        assertTrue(mine.updateNotifications);
        assertEquals(ClientSettings.DEFAULT_UPDATE_SERVER, mine.updateServer);
    }

    @Test
    void validateRepairsNullsThatWouldCrashTheUi() {
        ClientSettings s = new ClientSettings();
        // руки и UI зовут .isBlank()/switch на этих значениях — null ронял клиент
        s.hologramOcclusionMode = null;
        s.discordAppId          = null;
        s.discordRpcDetails     = null;
        s.discordRpcState       = null;
        s.quickChatCommands     = null;
        s.quickChatKeys         = null;
        s.quickChatRepeat       = null;
        s.updateServer          = null;

        s.validate();

        assertEquals("LINE", s.hologramOcclusionMode);
        assertEquals("", s.discordAppId);
        assertEquals("", s.discordRpcDetails);
        assertEquals("BatMine", s.discordRpcState);
        assertArrayEquals(new String[0], s.quickChatCommands);
        assertArrayEquals(new int[0], s.quickChatKeys);
        assertArrayEquals(new boolean[0], s.quickChatRepeat);
        assertEquals(ClientSettings.DEFAULT_UPDATE_SERVER, s.updateServer);
    }

    @Test
    void validateNormalizesUpdateServerAndFallsBackToAuto() {
        for (String raw : new String[] { null, "", "  ", "unknown", "http://evil" }) {
            ClientSettings s = new ClientSettings();
            s.updateServer = raw;
            s.validate();
            assertEquals("AUTO", s.updateServer, "мусор в настройке сервера: " + raw);
        }
        ClientSettings ru = new ClientSettings();
        ru.updateServer = " ru ";
        ru.validate();
        assertEquals("RU", ru.updateServer);
        ClientSettings global = new ClientSettings();
        global.updateServer = "global";
        global.validate();
        assertEquals("GLOBAL", global.updateServer);
    }

    @Test
    void validateClampsRepeatIntervalButNeverAbove() {
        ClientSettings zero = new ClientSettings();
        zero.quickChatRepeatIntervalTicks = 0;
        zero.validate();
        assertEquals(ClientSettings.MIN_REPEAT_INTERVAL_TICKS, zero.quickChatRepeatIntervalTicks);

        ClientSettings negative = new ClientSettings();
        negative.quickChatRepeatIntervalTicks = -5;
        negative.validate();
        assertEquals(1, negative.quickChatRepeatIntervalTicks);

        ClientSettings big = new ClientSettings();
        big.quickChatRepeatIntervalTicks = 40;
        big.validate();
        assertEquals(40, big.quickChatRepeatIntervalTicks, "upper bound не существовал и раньше");
    }

    @Test
    void validateLeavesUnknownHologramModeUntouched() {
        // прежний код на незнакомое значение вёл себя как «не PIXEL»; подмена
        // изменила бы поведение на отредактированном вручную конфиге
        ClientSettings s = new ClientSettings();
        s.hologramOcclusionMode = "ЛИНИЯ";
        s.validate();
        assertEquals("ЛИНИЯ", s.hologramOcclusionMode);
    }

    @Test
    void normalizeAlignsParallelArraysToShortestOfCommandsAndKeys() {
        ClientSettings s = new ClientSettings();
        s.quickChatCommands = new String[] { "a", "b", "c" };
        s.quickChatKeys     = new int[] { 16, 17 };
        s.quickChatRepeat   = new boolean[] { true };

        s.normalizeQuickChat();

        assertArrayEquals(new String[] { "a", "b" }, s.quickChatCommands);
        assertArrayEquals(new int[] { 16, 17 }, s.quickChatKeys);
        assertArrayEquals(new boolean[] { true, false }, s.quickChatRepeat,
                "repeat дополняется false — старые конфиги без этого поля");
    }

    @Test
    void normalizeMatchesLegacyBehaviourOnEveryShape() {
        int[][] shapes = { { 0, 0, 0 }, { 3, 1, 5 }, { 1, 3, 0 }, { 2, 2, 2 }, { 5, 0, 3 } };
        for (int[] shape : shapes) {
            ClientSettings mine = new ClientSettings();
            mine.quickChatCommands = commands(shape[0]);
            mine.quickChatKeys     = keys(shape[1]);
            mine.quickChatRepeat   = repeats(shape[2]);

            LegacyConfigBaseline.LegacyConfig legacy = new LegacyConfigBaseline.LegacyConfig();
            legacy.quickChatCommands = commands(shape[0]);
            legacy.quickChatKeys     = keys(shape[1]);
            legacy.quickChatRepeat   = repeats(shape[2]);

            mine.normalizeQuickChat();
            LegacyConfigBaseline.normalize(legacy);

            JsonObject legacyTree = JsonParser.parseString(LEGACY_GSON.toJson(legacy)).getAsJsonObject();
            JsonObject mineTree = JsonParser.parseString(ClientConfigStore.toJson(mine)).getAsJsonObject();
            for (String key : legacyTree.keySet()) {
                if (REMOVED_KEYS.contains(key)) {
                    assertFalse(mineTree.has(key), "ключ удалённой оптимизации не пишется: " + key);
                    continue;
                }
                assertEquals(legacyTree.get(key), mineTree.get(key),
                        "расхождение на форме " + java.util.Arrays.toString(shape) + ": " + key);
            }
            assertEquals(legacyTree.size() - REMOVED_KEYS.size() + 3, mineTree.size(),
                    "новые поля дописаны в конец");
        }
    }

    @Test
    void normalizeKeepsArraysWhenAlreadyAligned() {
        ClientSettings s = new ClientSettings();
        String[] cmds = { "a" };
        int[] keys = { 16 };
        boolean[] rep = { true };
        s.quickChatCommands = cmds;
        s.quickChatKeys     = keys;
        s.quickChatRepeat   = rep;

        s.normalizeQuickChat();

        assertSame(cmds, s.quickChatCommands, "согласованный конфиг не должен порождать новые массивы");
        assertSame(keys, s.quickChatKeys);
        assertSame(rep, s.quickChatRepeat);
    }

    @Test
    void updateValidatesAndPersistsInOneCall() {
        ClientSettings s = new ClientSettings();
        RecordingStore store = new RecordingStore();
        s.setStore(store);

        s.update(cfg -> cfg.quickChatRepeatIntervalTicks = 0);

        assertEquals(1, store.writes.size(), "ровно одно сохранение на правку");
        assertEquals(1, s.quickChatRepeatIntervalTicks, "валидация обязана идти до записи");
    }

    @Test
    void updateWithoutStoreIsHarmless() {
        ClientSettings s = new ClientSettings();
        s.update(cfg -> cfg.physgunBeam = false);
        assertFalse(s.physgunBeam);
    }

    @Test
    void copyFromTransfersEveryPersistedField() {
        ClientSettings src = new ClientSettings();
        src.hologramOcclusion = false;
        src.hologramOcclusionMode = "PIXEL";
        src.packetDeduplication = false;
        src.physgunScrollLock = false;
        src.physgunBeam = false;
        src.physgunRaiseArms = true;
        src.physgunHandX = 1.25;
        src.physgunHandY = -2.5;
        src.physgunHandZ = 3.75;
        src.physgunFpRight = 0.5;
        src.physgunFpDown = 0.75;
        src.physgunFpForward = 1.0;
        src.physgunMuzzleSide = 1.5;
        src.physgunMuzzleForward = 2.0;
        src.physgunMuzzleHeight = 2.5;
        src.physgunViewX = 3.0;
        src.physgunViewY = 3.5;
        src.physgunViewZ = 4.0;
        src.physgunViewFov = 4.5;
        src.handViewX = 5.0;
        src.handViewY = 5.5;
        src.handViewZ = 6.0;
        src.handViewFov = 6.5;
        src.quickChatCommands = new String[] { "привет", "gg" };
        src.quickChatKeys = new int[] { 16, 17 };
        src.quickChatRepeat = new boolean[] { false, true };
        src.quickChatRepeatIntervalTicks = 9;
        src.discordRpcEnabled = false;
        src.discordAppId = "1234567890";
        src.discordRpcDetails = "рудники";
        src.discordRpcState = "BatMine 26";
        src.updateAutoCheck = false;
        src.updateNotifications = false;
        src.updateServer = "RU";

        ClientSettings dst = new ClientSettings();
        dst.copyFrom(src);

        assertEquals(ClientConfigStore.toJson(src), ClientConfigStore.toJson(dst),
                "copyFrom потерял поле");
    }

    @Test
    void copyFromIgnoresNullAndSelf() {
        ClientSettings s = new ClientSettings();
        s.physgunHandX = 9.0;

        s.copyFrom(null);
        s.copyFrom(s);

        assertEquals(9.0, s.physgunHandX);
    }

    @Test
    void copyFromDoesNotAliasTheSourceArrays() {
        // после загрузки live-модель и loaded-копия живут вместе; это осознанно —
        // loaded выбрасывается сразу после apply, а UI меняет массивы целиком
        ClientSettings src = new ClientSettings();
        src.quickChatKeys = new int[] { 16 };
        ClientSettings dst = new ClientSettings();
        dst.copyFrom(src);

        assertSame(src.quickChatKeys, dst.quickChatKeys);
        dst.quickChatKeys = new int[] { 17 };
        assertNotSame(src.quickChatKeys, dst.quickChatKeys);
        assertEquals(16, src.quickChatKeys[0], "замена массива не должна задевать источник");
    }

    @Test
    void viewResetsTouchOnlyTheirOwnGroup() {
        ClientSettings s = new ClientSettings();
        s.physgunViewX = 1; s.physgunViewY = 1; s.physgunViewZ = 1; s.physgunViewFov = 1;
        s.handViewX = 2;    s.handViewY = 2;    s.handViewZ = 2;    s.handViewFov = 2;

        s.resetPhysgunView();
        assertEquals(0, s.physgunViewX + s.physgunViewY + s.physgunViewZ + s.physgunViewFov);
        assertEquals(8.0, s.handViewX + s.handViewY + s.handViewZ + s.handViewFov);

        s.resetHandView();
        assertEquals(0.0, s.handViewX + s.handViewY + s.handViewZ + s.handViewFov);
    }

    private static String[] commands(int n) {
        String[] out = new String[n];
        for (int i = 0; i < n; i++) out[i] = "cmd" + i;
        return out;
    }

    private static int[] keys(int n) {
        int[] out = new int[n];
        for (int i = 0; i < n; i++) out[i] = 16 + i;
        return out;
    }

    private static boolean[] repeats(int n) {
        boolean[] out = new boolean[n];
        for (int i = 0; i < n; i++) out[i] = i % 2 == 0;
        return out;
    }
}
