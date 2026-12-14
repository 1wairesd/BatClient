package com.wairesd.batmine.batclient.core.update;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wairesd.batmine.batclient.core.config.JsonFiles;
import java.io.IOException;
import java.nio.file.Path;

/**
 * Атомарное хранилище состояния уведомлений ({@code batclient-updates.json}).
 * Повреждённый файл не роняет клиент: состояние сбрасывается в безопасное.
 */
public final class UpdateStore {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path path;

    public UpdateStore(Path path) {
        if (path == null) throw new IllegalArgumentException("Путь состояния не задан");
        this.path = path;
    }

    /** Читает состояние; при отсутствии или повреждении файла возвращает пустое. */
    public synchronized UpdatePersistentState load() {
        try {
            String raw = JsonFiles.readOrNull(path);
            if (raw == null || raw.isBlank()) return UpdatePersistentState.empty();
            JsonElement parsed = JsonParser.parseString(raw);
            if (!parsed.isJsonObject()) return UpdatePersistentState.empty();
            JsonObject obj = parsed.getAsJsonObject();
            String skipped = optString(obj, "skippedVersion");
            long snooze = optLong(obj, "snoozeUntilMs");
            long lastCheck = optLong(obj, "lastSuccessfulCheckMs");
            String mirror = optString(obj, "rememberedMirror");
            return new UpdatePersistentState(skipped, snooze, lastCheck, mirror);
        } catch (IOException | RuntimeException e) {
            return UpdatePersistentState.empty();
        }
    }

    /** Атомарная запись; ошибка записи не должна ломать клиент. */
    public synchronized boolean save(UpdatePersistentState state) {
        if (state == null) return false;
        try {
            JsonObject obj = new JsonObject();
            if (state.skippedVersion() != null) obj.addProperty("skippedVersion", state.skippedVersion());
            obj.addProperty("snoozeUntilMs", state.snoozeUntilMs());
            obj.addProperty("lastSuccessfulCheckMs", state.lastSuccessfulCheckMs());
            if (state.rememberedMirror() != null) {
                obj.addProperty("rememberedMirror", state.rememberedMirror());
            }
            JsonFiles.writeAtomic(path, GSON.toJson(obj));
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private static String optString(JsonObject obj, String key) {
        JsonElement e = obj.get(key);
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString()) return null;
        try {
            return e.getAsString();
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static long optLong(JsonObject obj, String key) {
        JsonElement e = obj.get(key);
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) return 0L;
        try {
            double d = e.getAsDouble();
            if (Double.isNaN(d) || Double.isInfinite(d) || d != Math.rint(d) || d < 0) return 0L;
            if (d > Long.MAX_VALUE) return 0L;
            return (long) d;
        } catch (RuntimeException ex) {
            return 0L;
        }
    }
}
