package com.wairesd.batmine.batclient.core.chat;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.wairesd.batmine.batclient.core.config.JsonFiles;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Сериализация настроек чата: форма JSON и правила восстановления.
 *
 * <p>Поля {@link Data} и их порядок повторяют прежний {@code ChatManager.SaveData},
 * поэтому уже лежащий на диске {@code batclient-chat.json} читается и перезаписывается
 * без изменений. Где лежит файл и как протоколировать ошибки — решение версионного
 * слоя: он вызывает {@link #write} / {@link #readInto} из своей реализации хранения.</p>
 */
public final class ChatConfigStore {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private ChatConfigStore() {}

    /** Плоский снимок настроек. Значения по умолчанию важны: они подставляются при отсутствующем ключе. */
    public static final class Data {
        public boolean enabled;
        public List<ChatWindow> windows;
        public boolean showTimestamps;
        public String  timestampFormat;
        public boolean pingEnabled = true;
        public boolean pingUsePlayerName = true;
        public List<String> pingKeywords;
        /** Устаревшее одиночное слово: читается только из старых конфигов. */
        public String  pingKeyword;
        public String  pingSound;
        public float   pingVolume = 1.0f;
        public boolean smoothAppear = true;
        public boolean copyEnabled = true;
        public boolean stackMessages = true;
        /** 0 = ключ отсутствовал; тогда сохраняется умолчание версии (GLFW в 1.21, InputConstants в 26.x). */
        public int     copyModifierKey;
        public boolean excludeFilteredFromAll = true;
    }

    public static Data snapshot(ChatState state) {
        Data d = new Data();
        d.enabled                = state.enabled;
        d.windows                = state.getWindows();
        d.showTimestamps         = state.showTimestamps;
        d.timestampFormat        = state.timestampFormat;
        d.pingEnabled            = state.pingEnabled;
        d.pingUsePlayerName      = state.pingUsePlayerName;
        d.pingKeywords           = new ArrayList<>(state.pingKeywords);
        d.pingSound              = state.pingSound;
        d.pingVolume             = state.pingVolume;
        d.smoothAppear           = state.smoothAppear;
        d.copyEnabled            = state.copyEnabled;
        d.stackMessages          = state.stackMessages;
        d.copyModifierKey        = state.copyModifierKey;
        d.excludeFilteredFromAll = state.excludeFilteredFromAll;
        return d;
    }

    /**
     * Перенос снимка в состояние. Проверяются только поля, где {@code null} или ноль
     * означают «в старом конфиге ключа не было» — остальные переносятся как есть,
     * включая {@code false}.
     */
    public static void apply(ChatState state, Data d) {
        if (d == null) return;
        state.enabled          = d.enabled;
        state.showTimestamps   = d.showTimestamps;
        if (d.timestampFormat != null) state.timestampFormat = d.timestampFormat;
        state.pingEnabled       = d.pingEnabled;
        state.pingUsePlayerName = d.pingUsePlayerName;
        applyKeywords(state, d);
        if (d.pingSound   != null) state.pingSound   = d.pingSound;
        if (d.pingVolume  > 0)     state.pingVolume  = d.pingVolume;
        state.smoothAppear      = d.smoothAppear;
        state.copyEnabled       = d.copyEnabled;
        state.stackMessages     = d.stackMessages;
        if (d.copyModifierKey != 0) state.copyModifierKey = d.copyModifierKey;
        state.excludeFilteredFromAll = d.excludeFilteredFromAll;

        List<ChatWindow> windows = state.getWindows();
        windows.clear();
        if (d.windows != null) {
            for (ChatWindow w : d.windows) {
                if (w == null) continue;   // битый элемент не должен ронять загрузку
                w.initRuntime();
                windows.add(w);
            }
        }
    }

    /** Список ключевых слов; старый одиночный {@code pingKeyword} переносится в него при чтении. */
    private static void applyKeywords(ChatState state, Data d) {
        state.pingKeywords.clear();
        if (d.pingKeywords != null) {
            for (String keyword : d.pingKeywords) {
                if (keyword != null && !keyword.isBlank()) state.pingKeywords.add(keyword.trim());
            }
        } else if (d.pingKeyword != null && !d.pingKeyword.isBlank()) {
            state.pingKeywords.add(d.pingKeyword.trim());
        }
    }

    /** Атомарная запись: обрыв на полпути не оставит полузаписанный конфиг. */
    public static void write(Path target, ChatState state) throws IOException {
        JsonFiles.writeAtomic(target, GSON.toJson(snapshot(state)));
    }

    /** Строка JSON без записи на диск — для тестов и отладки. */
    public static String toJson(ChatState state) {
        return GSON.toJson(snapshot(state));
    }

    /**
     * Читает и применяет конфиг.
     *
     * @return false, если файла нет или он пуст (тогда состояние остаётся дефолтным)
     * @throws com.google.gson.JsonSyntaxException если JSON повреждён — решает вызвавший слой
     */
    public static boolean readInto(Path source, ChatState state) throws IOException {
        String raw = JsonFiles.readOrNull(source);
        if (raw == null || raw.isBlank()) return false;
        apply(state, GSON.fromJson(raw, Data.class));
        return true;
    }

    /** Только разбор, без применения — нужно версионному слою для своих миграций. */
    public static Data read(Path source) throws IOException {
        String raw = JsonFiles.readOrNull(source);
        if (raw == null || raw.isBlank()) return null;
        return GSON.fromJson(raw, Data.class);
    }
}
