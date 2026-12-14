package com.wairesd.batmine.batclient.core.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * Сериализация {@link ClientSettings}: форма JSON и правила восстановления.
 *
 * <p>Снимок пишется через базовый тип, поэтому подкласс версионного слоя не может
 * незаметно добавить в файл свои поля — версии, которым нужен собственный ключ,
 * дописывают его явно через {@link #writeJson}. Порядок ключей равен порядку
 * объявления полей модели, а значения по умолчанию подставляются Gson, потому что
 * модель конструируется конструктором без аргументов (проверяется тестом).</p>
 *
 * <p>Здесь нет ни пути к файлу, ни логгера: {@link #readTree} различает «файла нет»
 * ({@code null}) и «файл битый» ({@link JsonParseException}), а что с этим делать и
 * чем сигнализировать — решает вызвавший слой. Битый конфиг не должен перезаписываться
 * молча, иначе пользователь теряет настройки.</p>
 *
 * <p>Нечитаемый ключ дерева не обнуляет загрузку целиком: {@link #apply(JsonObject,
 * ClientSettings, Consumer)} отбрасывает только его. Иначе одна лишняя строка в файле
 * означала бы молчаливый сброс всех настроек, а первое же сохранение записывал
 * дефолты поверх хорошего конфига — настройки терялись навсегда.</p>
 */
public final class ClientConfigStore {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private ClientConfigStore() {}

    /** JSON-дерево базовых настроек — для записи и для версионных дополнений. */
    public static JsonObject toTree(ClientSettings settings) {
        return GSON.toJsonTree(settings, ClientSettings.class).getAsJsonObject();
    }

    /** Строка JSON без записи на диск — для тестов и отладки. */
    public static String toJson(ClientSettings settings) {
        return GSON.toJson(settings, ClientSettings.class);
    }

    /** Атомарная запись базовых полей. */
    public static void write(Path target, ClientSettings settings) throws IOException {
        JsonFiles.writeAtomic(target, toJson(settings));
    }

    /** Атомарная запись готового дерева — когда версии нужен собственный ключ. */
    public static void writeJson(Path target, JsonObject tree) throws IOException {
        JsonFiles.writeAtomic(target, GSON.toJson(tree));
    }

    /**
     * Читает файл как JSON-объект.
     *
     * @return {@code null}, если файла нет или он пустой — это не ошибка, а первый запуск
     * @throws IOException если файл есть, но не читается
     * @throws JsonParseException если содержимое не JSON или не объект
     */
    public static JsonObject readTree(Path source) throws IOException {
        String raw = JsonFiles.readOrNull(source);
        if (raw == null || raw.isBlank()) return null;
        JsonElement parsed;
        try {
            parsed = GSON.fromJson(raw, JsonElement.class);
        } catch (JsonParseException e) {
            throw new JsonParseException("Не разобран конфиг " + source.getFileName() + ": " + e.getMessage(), e);
        }
        if (parsed == null || !parsed.isJsonObject()) {
            throw new JsonParseException("Конфиг " + source.getFileName() + " — не JSON-объект");
        }
        return parsed.getAsJsonObject();
    }

    /**
     * Применяет базовые поля дерева к живой модели и валидирует результат.
     *
     * <p>Отсутствующий ключ оставляет значение по умолчанию модели; {@code null}
     * в поле чинит {@link ClientSettings#validate()}.</p>
     *
     * @return false, если дерева нет (модель остаётся дефолтной)
     */
    public static boolean apply(JsonObject tree, ClientSettings target) {
        return apply(tree, target, null);
    }

    /**
     * То же, что {@link #apply(JsonObject, ClientSettings)}, но с сигналом о
     * пропущенных ключах — версионный слой обязан показать их в логе, а не молчать.
     *
     * @param skippedKey вызывается по одному разу на каждый ключ, который модель
     *                   не смогла прочитать; может быть {@code null}
     */
    public static boolean apply(JsonObject tree, ClientSettings target, Consumer<String> skippedKey) {
        if (tree == null) return false;
        ClientSettings loaded = readTolerant(tree, skippedKey);
        target.copyFrom(loaded);
        target.validate();
        return true;
    }

    /**
     * Читает дерево, отбрасывая по одному ключу, на котором спотыкается Gson.
     *
     * <p>Быстрый путь — обычное чтение. На медленном проверяется каждый ключ
     * отдельно: незнакомые модели ключи (версионные флаги вроде
     * {@code bindsMigrated26}) Gson пропускает молча и они остаются в дереве,
     * отбрасывается только то, что в модели есть, но не читается.</p>
     */
    private static ClientSettings readTolerant(JsonObject tree, Consumer<String> skippedKey) {
        try {
            return GSON.fromJson(tree, ClientSettings.class);
        } catch (RuntimeException rejected) {
            JsonObject usable = new JsonObject();
            for (String key : tree.keySet()) {
                JsonElement value = tree.get(key);
                JsonObject probe = new JsonObject();
                probe.add(key, value);
                try {
                    GSON.fromJson(probe, ClientSettings.class);
                    usable.add(key, value);
                } catch (RuntimeException badKey) {
                    if (skippedKey != null) skippedKey.accept(key);
                }
            }
            // Падение и здесь — уже не мусорный ключ, а весь файл: пусть версия
            // сообщит и оставит значения по умолчанию.
            return GSON.fromJson(usable, ClientSettings.class);
        }
    }

    /**
     * Логический ключ из дерева с защитой от мусора: то, что не является JSON-boolean,
     * считается отсутствующим. Нужен версионному слою для флагов миграции.
     *
     * <p>Строгий {@code isBoolean()} вместо {@code getAsBoolean()}: второй на строке
     * {@code "да"} молча вернул бы false, и миграция повторилась бы при каждом запуске.</p>
     */
    public static boolean optBoolean(JsonObject tree, String key, boolean fallback) {
        if (tree == null || !tree.has(key)) return fallback;
        JsonElement e = tree.get(key);
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isBoolean()) return fallback;
        try {
            return e.getAsBoolean();
        } catch (RuntimeException e1) {
            return fallback;
        }
    }
}
