package com.wairesd.batmine.batclient.core.update;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.wairesd.batmine.batclient.core.update.UpdateModels.UpdateArtifact;
import com.wairesd.batmine.batclient.core.update.UpdateModels.UpdateRelease;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Строгий разбор ответа публичного API. Любое отклонение структуры — ошибка
 * ответа, а не частично принятые данные: недоверенные строки не попадают в GUI,
 * URL не выходят за относительный путь загрузки API.
 */
public final class UpdateJsonParser {

    public static final int MAX_BODY_BYTES = 262_144;
    public static final int MAX_ARTIFACTS = 16;

    private static final Pattern FILE_NAME = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._+-]{0,199}\\.jar$");
    private static final Pattern MINECRAFT_VERSION = Pattern.compile("^[0-9A-Za-z][0-9A-Za-z._+-]{0,31}$");
    private static final Pattern LOADER = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._-]{0,31}$");
    private static final Pattern MOD_ID = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._-]{0,63}$");
    private static final Pattern CHANNEL = Pattern.compile("^[a-z0-9][a-z0-9_-]{0,31}$");
    private static final Pattern DOWNLOAD_URL = Pattern.compile(
            "^/api/client/download/[A-Za-z0-9._%+~-]+(?:/[A-Za-z0-9._%+~-]+)*$");
    private static final Pattern ERROR_CODE = Pattern.compile("^[A-Z0-9_]{1,64}$");
    private static final Pattern SHA256 = Pattern.compile("^[0-9A-Fa-f]{64}$");
    private static final Pattern REQUIREMENT = Pattern.compile("^[A-Za-z0-9.+<>=~^*, _-]{1,64}$");

    private static final long MAX_ARTIFACT_SIZE = 1_073_741_824L;

    private UpdateJsonParser() {}

    public static final class ParseException extends Exception {
        public ParseException(String message) {
            super(message);
        }
    }

    public record ErrorBody(String code, String message) {}

    /** Разбирает успешный ответ {@code /api/client/latest}. */
    public static UpdateRelease parseLatestResponse(byte[] body) throws ParseException {
        JsonObject root = parseObject(body);
        if (!optBoolean(root, "success", false)) {
            throw new ParseException("Ответ API не подтверждает успех");
        }
        JsonObject data = requireObject(root, "data");
        JsonObject releaseObj = requireObject(data, "release");
        return parseRelease(releaseObj);
    }

    /** Мягкий разбор тела ошибки: нужен только код и безопасное сообщение. */
    public static ErrorBody parseErrorBody(byte[] body) {
        if (body == null || body.length == 0 || body.length > MAX_BODY_BYTES) return null;
        try {
            JsonElement parsed = JsonParser.parseString(UpdateModels.utf8(body));
            if (!parsed.isJsonObject()) return null;
            JsonObject root = parsed.getAsJsonObject();
            String code = null;
            String message = null;
            JsonElement codeEl = root.get("code");
            if (codeEl != null && codeEl.isJsonPrimitive() && codeEl.getAsJsonPrimitive().isString()) {
                String raw = codeEl.getAsString().trim();
                if (ERROR_CODE.matcher(raw).matches()) code = raw;
            }
            JsonElement errorEl = root.get("error");
            if (errorEl != null) {
                if (errorEl.isJsonPrimitive() && errorEl.getAsJsonPrimitive().isString()) {
                    message = ChangelogSanitizer.sanitizeTitle(errorEl.getAsString());
                } else if (errorEl.isJsonObject()) {
                    JsonObject errObj = errorEl.getAsJsonObject();
                    if (code == null) {
                        JsonElement nestedCode = errObj.get("code");
                        if (nestedCode != null && nestedCode.isJsonPrimitive()
                                && nestedCode.getAsJsonPrimitive().isString()) {
                            String raw = nestedCode.getAsString().trim();
                            if (ERROR_CODE.matcher(raw).matches()) code = raw;
                        }
                    }
                    JsonElement msgEl = errObj.get("message");
                    if (msgEl != null && msgEl.isJsonPrimitive() && msgEl.getAsJsonPrimitive().isString()) {
                        message = ChangelogSanitizer.sanitizeTitle(msgEl.getAsString());
                    }
                }
            }
            if (message == null) {
                JsonElement msgEl = root.get("message");
                if (msgEl != null && msgEl.isJsonPrimitive() && msgEl.getAsJsonPrimitive().isString()) {
                    message = ChangelogSanitizer.sanitizeTitle(msgEl.getAsString());
                }
            }
            return new ErrorBody(code, message);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static UpdateRelease parseRelease(JsonObject obj) throws ParseException {
        String versionRaw = requireString(obj, "version", 64);
        SemVer semVer = SemVer.tryParse(versionRaw);
        if (semVer == null) throw new ParseException("Некорректная версия релиза");
        String version = versionRaw.trim();

        String title = optString(obj, "title", 512);
        if (title != null) title = ChangelogSanitizer.sanitizeTitle(title);
        if (title == null || title.isEmpty()) title = "BatClient " + version;

        String changelogRaw = optString(obj, "changelog", 100_000);
        String changelog = ChangelogSanitizer.sanitizeChangelog(changelogRaw == null ? "" : changelogRaw);

        String publishedRaw = requireString(obj, "publishedAt", 64);
        Instant publishedAt;
        try {
            publishedAt = Instant.parse(publishedRaw.trim());
        } catch (DateTimeParseException e) {
            throw new ParseException("Некорректная дата публикации");
        }

        String channel = requireString(obj, "channel", 32).trim().toLowerCase(Locale.ROOT);
        if (!CHANNEL.matcher(channel).matches()) throw new ParseException("Некорректный канал релиза");

        JsonElement artifactsEl = obj.get("artifacts");
        if (artifactsEl == null || !artifactsEl.isJsonArray()) {
            throw new ParseException("Список артефактов отсутствует");
        }
        var array = artifactsEl.getAsJsonArray();
        if (array.isEmpty() || array.size() > MAX_ARTIFACTS) {
            throw new ParseException("Недопустимое количество артефактов");
        }
        List<UpdateArtifact> artifacts = new ArrayList<>(array.size());
        for (JsonElement element : array) {
            if (!element.isJsonObject()) throw new ParseException("Артефакт не является объектом");
            artifacts.add(parseArtifact(element.getAsJsonObject()));
        }
        return new UpdateRelease(version, title, changelog, publishedAt, channel, artifacts);
    }

    private static UpdateArtifact parseArtifact(JsonObject obj) throws ParseException {
        String fileName = requireString(obj, "fileName", 200).trim();
        if (!isSafeFileName(fileName)) {
            throw new ParseException("Недопустимое имя файла артефакта");
        }
        JsonElement mcEl = obj.get("minecraftVersions");
        if (mcEl == null || !mcEl.isJsonArray()) throw new ParseException("Не указаны версии Minecraft");
        var mcArray = mcEl.getAsJsonArray();
        if (mcArray.isEmpty() || mcArray.size() > MAX_ARTIFACTS) {
            throw new ParseException("Недопустимое количество версий Minecraft");
        }
        List<String> minecraftVersions = new ArrayList<>(mcArray.size());
        for (JsonElement e : mcArray) {
            if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString()) {
                throw new ParseException("Версия Minecraft не строка");
            }
            String mc = e.getAsString().trim();
            if (!MINECRAFT_VERSION.matcher(mc).matches()) {
                throw new ParseException("Недопустимая версия Minecraft в артефакте");
            }
            if (!minecraftVersions.contains(mc)) minecraftVersions.add(mc);
        }

        String loader = requireString(obj, "loader", 32).trim();
        if (!LOADER.matcher(loader).matches()) throw new ParseException("Недопустимый загрузчик");

        String minLoader = requireString(obj, "minimumLoaderVersion", 32).trim();
        if (SemVer.tryParse(minLoader) == null) {
            throw new ParseException("Некорректная минимальная версия загрузчика");
        }

        int javaMajor = requireInt(obj, "javaMajor", 1, 999);
        long size = requireLong(obj, "size", 0L, MAX_ARTIFACT_SIZE);

        String sha256 = requireString(obj, "sha256", 64).trim();
        if (!SHA256.matcher(sha256).matches()) {
            throw new ParseException("Некорректная контрольная сумма артефакта");
        }
        sha256 = sha256.toLowerCase(Locale.ROOT);

        String downloadUrl = requireString(obj, "downloadUrl", 300).trim();
        if (!isSafeDownloadUrl(downloadUrl)) {
            throw new ParseException("Недопустимая ссылка на артефакт");
        }

        Map<String, String> dependencies = parseStringMap(obj.get("dependencies"), true);
        Map<String, String> buildVersions = parseStringMap(obj.get("buildDependencyVersions"), false);

        return new UpdateArtifact(fileName, minecraftVersions, loader, minLoader, javaMajor,
                dependencies, buildVersions, size, downloadUrl, sha256);
    }

    /** Имя JAR-файла без каталогов и обхода сегментов. */
    static boolean isSafeFileName(String name) {
        return name != null && FILE_NAME.matcher(name).matches() && !name.contains("..");
    }

    static boolean isSafeDownloadUrl(String url) {
        if (url == null || url.length() < 21 || url.length() > 300) return false;
        if (!DOWNLOAD_URL.matcher(url).matches()) return false;
        if (url.contains("..")) return false;
        String lower = url.toLowerCase(Locale.ROOT);
        // Процентное кодирование точки/слэшей не должно позволять обход сегментов.
        return !lower.contains("%2e") && !lower.contains("%2f") && !lower.contains("%5c");
    }

    private static Map<String, String> parseStringMap(JsonElement element, boolean required) throws ParseException {
        if (element == null || element.isJsonNull()) {
            if (required) throw new ParseException("Отсутствует объект зависимостей");
            return Map.of();
        }
        if (!element.isJsonObject()) throw new ParseException("Зависимости не объект");
        JsonObject obj = element.getAsJsonObject();
        if (obj.size() > 32) throw new ParseException("Слишком много зависимостей");
        Map<String, String> result = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
            String key = entry.getKey();
            if (key == null || !MOD_ID.matcher(key).matches()) {
                throw new ParseException("Недопустимый идентификатор зависимости");
            }
            JsonElement valEl = entry.getValue();
            if (valEl == null || !valEl.isJsonPrimitive() || !valEl.getAsJsonPrimitive().isString()) {
                throw new ParseException("Версия зависимости не строка");
            }
            String value = valEl.getAsString().trim();
            if (!REQUIREMENT.matcher(value).matches()) {
                throw new ParseException("Недопустимое требование зависимости");
            }
            result.put(key, value);
        }
        return result;
    }

    private static JsonObject parseObject(byte[] body) throws ParseException {
        if (body == null || body.length == 0) throw new ParseException("Пустой ответ API");
        if (body.length > MAX_BODY_BYTES) throw new ParseException("Ответ API слишком большой");
        try {
            JsonElement parsed = JsonParser.parseString(UpdateModels.utf8(body));
            if (parsed == null || !parsed.isJsonObject()) throw new ParseException("Ответ API не JSON-объект");
            return parsed.getAsJsonObject();
        } catch (ParseException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new ParseException("Ответ API не является корректным JSON");
        }
    }

    private static JsonObject requireObject(JsonObject parent, String key) throws ParseException {
        JsonElement el = parent.get(key);
        if (el == null || !el.isJsonObject()) throw new ParseException("Поле " + key + " не объект");
        return el.getAsJsonObject();
    }

    private static String requireString(JsonObject parent, String key, int maxLen) throws ParseException {
        String value = optString(parent, key, maxLen);
        if (value == null || value.isBlank()) throw new ParseException("Отсутствует строковое поле " + key);
        return value;
    }

    private static String optString(JsonObject parent, String key, int maxLen) throws ParseException {
        JsonElement el = parent.get(key);
        if (el == null || el.isJsonNull()) return null;
        if (!el.isJsonPrimitive() || !el.getAsJsonPrimitive().isString()) {
            throw new ParseException("Поле " + key + " не строка");
        }
        String value = el.getAsString();
        if (value.length() > maxLen) throw new ParseException("Слишком длинное поле " + key);
        return value;
    }

    private static int requireInt(JsonObject parent, String key, int min, int max) throws ParseException {
        long value = requireLong(parent, key, min, max);
        return (int) value;
    }

    private static long requireLong(JsonObject parent, String key, long min, long max) throws ParseException {
        JsonElement el = parent.get(key);
        if (el == null || !el.isJsonPrimitive()) throw new ParseException("Отсутствует числовое поле " + key);
        JsonPrimitive primitive = el.getAsJsonPrimitive();
        if (!primitive.isNumber()) throw new ParseException("Поле " + key + " не число");
        double d;
        try {
            d = primitive.getAsDouble();
        } catch (RuntimeException e) {
            throw new ParseException("Поле " + key + " не число");
        }
        if (Double.isNaN(d) || Double.isInfinite(d) || d != Math.rint(d)) {
            throw new ParseException("Поле " + key + " не целое число");
        }
        if (d < min || d > max) throw new ParseException("Поле " + key + " вне допустимого диапазона");
        return (long) d;
    }

    private static boolean optBoolean(JsonObject parent, String key, boolean fallback) {
        JsonElement el = parent.get(key);
        if (el == null || !el.isJsonPrimitive() || !el.getAsJsonPrimitive().isBoolean()) return fallback;
        try {
            return el.getAsBoolean();
        } catch (RuntimeException e) {
            return fallback;
        }
    }
}
