package com.wairesd.batmine.batclient.core.config;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Форма {@code batclient.json} и поведение при повреждённых конфигах (§10).
 *
 * <p>Сравниваем с {@code LEGACY_GSON.toJson(...)} и с дословной копией прежнего
 * класса ({@link LegacyConfigBaseline}), а не с описанием намерений: уже лежащий на
 * диске конфиг пользователя не имеет права измениться или потеряться.</p>
 */
class ClientConfigStoreTest {

    private static final Gson LEGACY_GSON = new GsonBuilder().setPrettyPrinting().create();

    /** Ключи ровно в том порядке, в котором их писала прежняя версия 1.21. */
    private static final List<String> LEGACY_KEYS = List.of(
            "hologramOcclusion", "hologramOcclusionMode", "particleCulling", "packetDeduplication",
            "textRenderCache", "invisibleArmorStandSkip", "physgunScrollLock", "physgunBeam",
            "physgunRaiseArms", "physgunHandX", "physgunHandY", "physgunHandZ",
            "physgunFpRight", "physgunFpDown", "physgunFpForward",
            "physgunMuzzleSide", "physgunMuzzleForward", "physgunMuzzleHeight",
            "physgunViewX", "physgunViewY", "physgunViewZ", "physgunViewFov",
            "handViewX", "handViewY", "handViewZ", "handViewFov",
            "quickChatCommands", "quickChatKeys", "quickChatRepeat", "quickChatRepeatIntervalTicks",
            "discordRpcEnabled", "discordAppId", "discordRpcDetails", "discordRpcState");

    /** Ключи удалённых оптимизаций: старый файл их содержит, текущая модель — уже нет. */
    private static final List<String> REMOVED_KEYS = List.of(
            "particleCulling", "textRenderCache", "invisibleArmorStandSkip");

    /** Ключи проверки обновлений дописаны в конец базовой модели. */
    private static final List<String> UPDATE_KEYS = List.of(
            "updateAutoCheck", "updateNotifications", "updateServer");

    /** Текущий файл: legacy-порядок без удалённых ключей плюс поля обновлений в конце. */
    private static final List<String> ALL_KEYS = currentKeys();

    private static List<String> currentKeys() {
        java.util.ArrayList<String> out = new java.util.ArrayList<>(LEGACY_KEYS);
        out.removeAll(REMOVED_KEYS);
        out.addAll(UPDATE_KEYS);
        return List.copyOf(out);
    }

    private static void removeUpdateKeys(JsonObject tree) {
        for (String key : UPDATE_KEYS) tree.remove(key);
    }

    @Test
    void serializedFormMatchesLegacyFileExceptRemovedKeys() {
        ClientSettings mine = new ClientSettings();
        mine.hologramOcclusionMode = "WHOLE";
        mine.physgunHandY = 12.5;
        mine.quickChatCommands = new String[] { "привет", "gg" };
        mine.quickChatKeys = new int[] { 16, 17 };
        mine.quickChatRepeat = new boolean[] { true, false };
        mine.quickChatRepeatIntervalTicks = 7;
        mine.discordRpcState = "BatMine";
        mine.discordAppId = "1234";

        LegacyConfigBaseline.LegacyConfig legacy = LEGACY_GSON.fromJson(
                ClientConfigStore.toJson(mine), LegacyConfigBaseline.LegacyConfig.class);

        JsonObject tree = ClientConfigStore.toTree(mine);
        assertEquals(ALL_KEYS, List.copyOf(tree.keySet()));
        for (String removed : REMOVED_KEYS) {
            assertFalse(tree.has(removed), "ключ удалённой оптимизации не пишется: " + removed);
        }
        // Сверка с прежним классом: без удалённых ключей файл байт-в-байт совпадает с legacy.
        JsonObject legacyTree = LEGACY_GSON.toJsonTree(legacy).getAsJsonObject();
        for (String removed : REMOVED_KEYS) legacyTree.remove(removed);
        removeUpdateKeys(tree);
        assertEquals(LEGACY_GSON.toJson(legacyTree), LEGACY_GSON.toJson(tree));
    }

    @Test
    void keyOrderAndSetMatchTheLegacyFile() {
        JsonObject tree = ClientConfigStore.toTree(new ClientSettings());
        assertEquals(ALL_KEYS, List.copyOf(tree.keySet()),
                "порядок ключей = порядок объявления полей; он виден пользователю в файле");
        assertFalse(tree.has("bindsMigrated26"), "версионный ключ не должен течь в общую модель");
    }

    @Test
    void emptyObjectGivesDeclaredDefaultsNotJavaDefaults() {
        // падение этого теста означало бы, что Gson сконструировал модель через Unsafe:
        // тогда пропущенный ключ молча превращается в false/0/null и настройки теряются
        ClientSettings s = new ClientSettings();
        ClientConfigStore.apply(JsonParser.parseString("{}").getAsJsonObject(), s);

        assertTrue(s.hologramOcclusion);
        assertTrue(s.packetDeduplication);
        assertTrue(s.physgunScrollLock);
        assertTrue(s.physgunBeam);
        assertFalse(s.physgunRaiseArms);
        assertEquals("LINE", s.hologramOcclusionMode);
        assertEquals(-1.5, s.physgunHandX);
        assertEquals(24.0, s.physgunHandY);
        assertEquals(4, s.quickChatRepeatIntervalTicks);
        assertTrue(s.discordRpcEnabled);
        assertEquals("BatMine", s.discordRpcState);
        assertTrue(s.updateAutoCheck);
        assertTrue(s.updateNotifications);
        assertEquals("AUTO", s.updateServer);
    }

    @Test
    void partialLegacyFileKeepsDefaultsAndReadsWhatIsThere() {
        String json = "{\n"
                + "  \"packetDeduplication\": false,\n"
                + "  \"quickChatCommands\": [\"привет\"],\n"
                + "  \"quickChatKeys\": [16],\n"
                + "  \"discordAppId\": \"42\"\n"
                + "}";
        ClientSettings s = new ClientSettings();
        ClientConfigStore.apply(JsonParser.parseString(json).getAsJsonObject(), s);

        assertFalse(s.packetDeduplication);
        assertTrue(s.hologramOcclusion, "отсутствующий ключ не имеет права становиться false");
        assertTrue(s.discordRpcEnabled);
        assertEquals("LINE", s.hologramOcclusionMode);
        assertArrayEquals(new String[] { "привет" }, s.quickChatCommands);
        assertArrayEquals(new int[] { 16 }, s.quickChatKeys);
        assertArrayEquals(new boolean[] { false }, s.quickChatRepeat);
        assertEquals("42", s.discordAppId);
        assertTrue(s.updateAutoCheck, "старый конфиг без поля получает дефолт");
        assertTrue(s.updateNotifications);
        assertEquals("AUTO", s.updateServer);
    }

    @Test
    void nullValuesFromFileRepairedInsteadOfCrashingUi() {
        String json = "{\"hologramOcclusionMode\": null, \"discordRpcState\": null,"
                + " \"discordAppId\": null, \"quickChatKeys\": null,"
                + " \"quickChatCommands\": null, \"quickChatRepeatIntervalTicks\": null}";
        ClientSettings s = new ClientSettings();
        ClientConfigStore.apply(JsonParser.parseString(json).getAsJsonObject(), s);

        assertEquals("LINE", s.hologramOcclusionMode);
        assertEquals("BatMine", s.discordRpcState);
        assertEquals("", s.discordAppId);
        assertEquals(0, s.quickChatKeys.length);
        assertEquals(0, s.quickChatCommands.length);
        assertEquals(4, s.quickChatRepeatIntervalTicks,
                "JSON-null для примитива Gson пропускает: остаётся объявленный default, а не 0");
    }

    @Test
    void zeroIntervalFromFileIsClampedButDefaultIsKept() {
        ClientSettings clamped = new ClientSettings();
        ClientConfigStore.apply(
                JsonParser.parseString("{\"quickChatRepeatIntervalTicks\": 0}").getAsJsonObject(), clamped);
        assertEquals(1, clamped.quickChatRepeatIntervalTicks, "настоящий 0 с диска зажимается в минимум");

        ClientSettings kept = new ClientSettings();
        ClientConfigStore.apply(
                JsonParser.parseString("{\"quickChatRepeatIntervalTicks\": 9}").getAsJsonObject(), kept);
        assertEquals(9, kept.quickChatRepeatIntervalTicks, "верхней границы никогда не было");
    }

    @Test
    void wronglyTypedKeyIsSkippedAndTheRestOfTheConfigSurvives(@TempDir Path directory) throws IOException {
        Path file = directory.resolve("batclient.json");
        Files.writeString(file, "{\n"
                + "  \"quickChatCommands\": [\"привет\"],\n"
                + "  \"quickChatKeys\": [16],\n"
                + "  \"quickChatRepeat\": [true],\n"
                + "  \"discordAppId\": {\"не\": \"строка\"},\n"
                + "  \"physgunHandX\": 8.0\n"
                + "}");

        ClientSettings s = new ClientSettings();
        List<String> skipped = new java.util.ArrayList<>();
        assertTrue(ClientConfigStore.apply(ClientConfigStore.readTree(file), s, skipped::add));

        assertEquals(List.of("discordAppId"), skipped, "о пропущенном ключе обязаны сообщить в лог");
        assertEquals(8.0, s.physgunHandX, "остальные поля доходят до модели");
        assertArrayEquals(new String[] { "привет" }, s.quickChatCommands);
        assertArrayEquals(new int[] { 16 }, s.quickChatKeys);
        assertEquals("", s.discordAppId, "нечитаемое поле остаётся объявленным умолчанием");
    }

    @Test
    void leftoverStoreKeyFromEarlierBuildDoesNotResetBinds() {
        // 1.0.1–1.0.2 писали приватное поле store в batclient.json; обратно Gson его
        // прочитать не мог, загрузка откатывалась к умолчаниям, а первое же сохранение
        // записывало пустые бинды поверх файла. Пользователь видел «бинды сбросились».
        String poisoned = "{\n"
                + "  \"quickChatCommands\": [\"/spit\"],\n"
                + "  \"quickChatKeys\": [11],\n"
                + "  \"quickChatRepeat\": [true],\n"
                + "  \"quickChatRepeatIntervalTicks\": 1,\n"
                + "  \"hologramOcclusion\": false,\n"
                + "  \"store\": {},\n"
                + "  \"bindsMigrated26\": true\n"
                + "}";

        ClientSettings s = new ClientSettings();
        List<String> skipped = new java.util.ArrayList<>();
        assertTrue(ClientConfigStore.apply(
                JsonParser.parseString(poisoned).getAsJsonObject(), s, skipped::add));

        assertArrayEquals(new String[] { "/spit" }, s.quickChatCommands);
        assertArrayEquals(new int[] { 11 }, s.quickChatKeys);
        assertArrayEquals(new boolean[] { true }, s.quickChatRepeat);
        assertEquals(1, s.quickChatRepeatIntervalTicks);
        assertFalse(s.hologramOcclusion);
        assertTrue(skipped.isEmpty(), "transient-поле не должно доходить до Gson вообще");
        assertFalse(ClientConfigStore.toTree(s).has("store"), "ключ не должен возвращаться в файл");
    }

    @Test
    void savingAfterReadingAPoisonedFileHealsItAndKeepsTheBinds(@TempDir Path directory) throws IOException {
        // apply() не имеет права уронить живое хранилище: copyFrom копирует только
        // данные. Иначе следующее save() — NPE, а «бинды вернутся после первой же
        // настройки» превращается в «мод вылетает при сохранении».
        Path file = directory.resolve("batclient.json");
        Files.writeString(file, "{\n"
                + "  \"quickChatCommands\": [\"/spit\"],\n"
                + "  \"quickChatKeys\": [11],\n"
                + "  \"quickChatRepeat\": [true],\n"
                + "  \"store\": {}\n"
                + "}");

        ClientSettings s = new ClientSettings();
        s.setStore(new ClientSettings.Store() {
            @Override public void write(ClientSettings settings) {
                JsonObject tree = ClientConfigStore.toTree(settings);
                tree.addProperty("bindsMigrated26", true);
                try {
                    ClientConfigStore.writeJson(file, tree);
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            }
            @Override public void read(ClientSettings settings) {
                try {
                    ClientConfigStore.apply(ClientConfigStore.readTree(file), settings);
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            }
        });

        s.load();
        s.save();

        String written = Files.readString(file);
        assertFalse(written.contains("\"store\""), "служебный ключ обязан исчезнуть из файла");
        assertTrue(written.contains("/spit"), "сохранение не имеет права терять бинды");

        ClientSettings reread = new ClientSettings();
        assertTrue(ClientConfigStore.apply(ClientConfigStore.readTree(file), reread));
        assertArrayEquals(new String[] { "/spit" }, reread.quickChatCommands);
        assertArrayEquals(new int[] { 11 }, reread.quickChatKeys);
    }

    @Test
    void serviceFieldsNeverEnterTheFile() {
        ClientSettings s = new ClientSettings();
        s.setStore(new ClientSettings.Store() {
            @Override public void write(ClientSettings settings) {}
            @Override public void read(ClientSettings settings) {}
        });

        assertEquals(ALL_KEYS, List.copyOf(ClientConfigStore.toTree(s).keySet()),
                "служебное поле без transient делает конфиг нечитаемым для следующего запуска");
    }

    @Test
    void brokenJsonIsReportedForTheVersionLayerToLog(@TempDir Path directory) throws IOException {
        Path file = directory.resolve("batclient.json");
        Files.writeString(file, "{ это не json");
        assertThrows(JsonParseException.class, () -> ClientConfigStore.readTree(file));
    }

    @Test
    void nonObjectContentIsCorrupt(@TempDir Path directory) throws IOException {
        Path array = directory.resolve("array.json");
        Files.writeString(array, "[1, 2]");
        assertThrows(JsonParseException.class, () -> ClientConfigStore.readTree(array));

        Path literal = directory.resolve("literal.json");
        Files.writeString(literal, "null");
        assertThrows(JsonParseException.class, () -> ClientConfigStore.readTree(literal));

        Path number = directory.resolve("number.json");
        Files.writeString(number, "42");
        assertThrows(JsonParseException.class, () -> ClientConfigStore.readTree(number));
    }

    @Test
    void missingAndBlankFilesAreFirstRunNotError(@TempDir Path directory) throws IOException {
        assertNull(ClientConfigStore.readTree(directory.resolve("nope.json")));

        Path blank = directory.resolve("blank.json");
        Files.writeString(blank, "   ");
        assertNull(ClientConfigStore.readTree(blank));

        ClientSettings s = new ClientSettings();
        assertFalse(ClientConfigStore.apply(null, s));
        assertTrue(s.discordRpcEnabled, "первый запуск оставляет значения по умолчанию");
    }

    @Test
    void diskRoundTripIsStableAndAtomic(@TempDir Path directory) throws IOException {
        Path file = directory.resolve("batclient.json");
        ClientSettings s = new ClientSettings();
        s.quickChatCommands = new String[] { "первая", "вторая" };
        s.quickChatKeys = new int[] { 16, 17 };
        s.quickChatRepeat = new boolean[] { true, true };
        s.hologramOcclusionMode = "PIXEL";

        ClientConfigStore.write(file, s);
        String first = Files.readString(file);
        ClientConfigStore.apply(ClientConfigStore.readTree(file), s);
        ClientConfigStore.write(file, s);

        assertEquals(first, Files.readString(file), "round-trip изменил файл");
        try (var files = Files.list(directory)) {
            assertEquals(List.of("batclient.json"),
                    files.map(p -> p.getFileName().toString()).toList(), "остались .tmp файлы");
        }
    }

    @Test
    void subclassFieldsDoNotLeakIntoTheFile() {
        // версионный слой наследует модель; его собственные поля не должны
        // неожиданно появляться в batclient.json — пишет только базовый тип
        class VersionConfig extends ClientSettings {
            @SuppressWarnings("unused")
            public boolean onlyForThisVersion = true;
        }

        assertEquals(ClientConfigStore.toJson(new ClientSettings()),
                ClientConfigStore.toJson(new VersionConfig()));
    }

    @Test
    void versionFlagRoundTripsThroughTheTreeSeam(@TempDir Path directory) throws IOException {
        Path file = directory.resolve("batclient.json");
        ClientSettings s = new ClientSettings();

        JsonObject tree = ClientConfigStore.toTree(s);
        tree.addProperty("bindsMigrated26", false);
        ClientConfigStore.writeJson(file, tree);

        JsonObject reread = ClientConfigStore.readTree(file);
        assertFalse(ClientConfigStore.optBoolean(reread, "bindsMigrated26", true));

        // миграция выполнена — флаг true, остальные значения сохранены
        s.physgunHandY = 11.0;
        tree = ClientConfigStore.toTree(s);
        tree.addProperty("bindsMigrated26", true);
        ClientConfigStore.writeJson(file, tree);

        JsonObject after = ClientConfigStore.readTree(file);
        assertTrue(ClientConfigStore.optBoolean(after, "bindsMigrated26", false));
        ClientSettings restored = new ClientSettings();
        ClientConfigStore.apply(after, restored);
        assertEquals(11.0, restored.physgunHandY);
        assertTrue(after.keySet().containsAll(ALL_KEYS), "общие поля не потерялись");
    }

    @Test
    void garbageFlagValueFallsBackInsteadOfThrowing() {
        JsonObject tree = new JsonObject();
        tree.add("bindsMigrated26", JsonParser.parseString("\"да\""));
        assertTrue(ClientConfigStore.optBoolean(tree, "bindsMigrated26", true),
                "строка — не boolean; иначе getAsBoolean() вернул бы false и миграция зациклилась");

        tree.add("bindsMigrated26", JsonParser.parseString("1"));
        assertFalse(ClientConfigStore.optBoolean(tree, "bindsMigrated26", false));

        tree.add("bindsMigrated26", com.google.gson.JsonNull.INSTANCE);
        assertFalse(ClientConfigStore.optBoolean(tree, "bindsMigrated26", false));

        assertFalse(ClientConfigStore.optBoolean(null, "bindsMigrated26", false));
        assertFalse(ClientConfigStore.optBoolean(new JsonObject(), "bindsMigrated26", false));
    }

    @Test
    void legacyTwentySixFileIsFullyReadable() {
        // дословно прежний формат 26.x: флаг миграции стоит в середине объекта
        String legacyJson = "{\n"
                + "  \"hologramOcclusion\": true,\n"
                + "  \"hologramOcclusionMode\": \"LINE\",\n"
                + "  \"particleCulling\": false,\n"
                + "  \"packetDeduplication\": true,\n"
                + "  \"textRenderCache\": true,\n"
                + "  \"invisibleArmorStandSkip\": true,\n"
                + "  \"physgunScrollLock\": true,\n"
                + "  \"physgunBeam\": false,\n"
                + "  \"physgunRaiseArms\": true,\n"
                + "  \"physgunHandX\": -1.5,\n"
                + "  \"physgunHandY\": 24.0,\n"
                + "  \"physgunHandZ\": -3.0,\n"
                + "  \"physgunFpRight\": 0.3,\n"
                + "  \"physgunFpDown\": 0.25,\n"
                + "  \"physgunFpForward\": 0.6,\n"
                + "  \"physgunMuzzleSide\": 0.4,\n"
                + "  \"physgunMuzzleForward\": 0.6,\n"
                + "  \"physgunMuzzleHeight\": 0.0,\n"
                + "  \"physgunViewX\": 0.0,\n"
                + "  \"physgunViewY\": 0.0,\n"
                + "  \"physgunViewZ\": 0.0,\n"
                + "  \"physgunViewFov\": 0.0,\n"
                + "  \"handViewX\": 0.0,\n"
                + "  \"handViewY\": 0.0,\n"
                + "  \"handViewZ\": 0.0,\n"
                + "  \"handViewFov\": 0.0,\n"
                + "  \"quickChatCommands\": [\"привет\", \"gg\"],\n"
                + "  \"quickChatKeys\": [304, 17],\n"
                + "  \"bindsMigrated26\": false,\n"
                + "  \"quickChatRepeat\": [true],\n"
                + "  \"quickChatRepeatIntervalTicks\": 0,\n"
                + "  \"discordRpcEnabled\": false,\n"
                + "  \"discordAppId\": \"\",\n"
                + "  \"discordRpcDetails\": \"\",\n"
                + "  \"discordRpcState\": \"BatMine\"\n"
                + "}";
        JsonObject tree = JsonParser.parseString(legacyJson).getAsJsonObject();

        ClientSettings s = new ClientSettings();
        List<String> skipped = new java.util.ArrayList<>();
        ClientConfigStore.apply(tree, s, skipped::add);

        assertTrue(skipped.isEmpty(),
                "ключи удалённых оптимизаций читаются молча и не пишутся в лог: " + skipped);
        assertEquals(ALL_KEYS.size(), ClientConfigStore.toTree(s).size(),
                "модель пишет ровно общие ключи, без версионного");
        assertFalse(ClientConfigStore.toTree(s).has("bindsMigrated26"));
        for (String removed : REMOVED_KEYS) {
            assertFalse(ClientConfigStore.toTree(s).has(removed),
                    "удалённый ключ исчезает из файла при сохранении: " + removed);
        }
        assertFalse(s.physgunBeam);
        assertTrue(s.physgunRaiseArms);
        // ядро не понимает номера клавиш — оно переносит их как есть, миграция в версии
        assertArrayEquals(new int[] { 304, 17 }, s.quickChatKeys);
        assertArrayEquals(new boolean[] { true, false }, s.quickChatRepeat);
        assertEquals(1, s.quickChatRepeatIntervalTicks);
        assertFalse(ClientConfigStore.optBoolean(tree, "bindsMigrated26", true),
                "ядро видит флаг так же, как прежний класс");
        LegacyConfigBaseline.LegacyConfig26 legacy26 =
                LEGACY_GSON.fromJson(legacyJson, LegacyConfigBaseline.LegacyConfig26.class);
        assertFalse(legacy26.bindsMigrated26,
                "прежняя модель тоже прочитала false — миграция обязана выполниться один раз");

        // сверка с прежним кодом: тот же набор починки даёт те же значения
        LegacyConfigBaseline.LegacyConfig legacy =
                LEGACY_GSON.fromJson(legacyJson, LegacyConfigBaseline.LegacyConfig.class);
        LegacyConfigBaseline.legacyLoadRepair(legacy);
        JsonObject legacyTree = LEGACY_GSON.toJsonTree(legacy).getAsJsonObject();
        for (String removed : REMOVED_KEYS) legacyTree.remove(removed);
        JsonObject repaired = ClientConfigStore.toTree(s);
        assertTrue(repaired.get("updateAutoCheck").getAsBoolean());
        assertTrue(repaired.get("updateNotifications").getAsBoolean());
        assertEquals("AUTO", repaired.get("updateServer").getAsString());
        removeUpdateKeys(repaired);
        assertEquals(LEGACY_GSON.toJson(legacyTree), LEGACY_GSON.toJson(repaired));
    }
}
