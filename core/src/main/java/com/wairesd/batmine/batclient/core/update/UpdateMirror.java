package com.wairesd.batmine.batclient.core.update;

import java.util.List;

/**
 * Выбор зеркала обновлений. Официальные домены — единственные разрешённые
 * источники; режим AUTO лишь переключается между ними.
 */
public enum UpdateMirror {
    AUTO(null, "AUTO"),
    GLOBAL("https://batmine.org", "GLOBAL"),
    RU("https://ru.batmine.org", "RU");

    public static final String GLOBAL_ORIGIN = "https://batmine.org";
    public static final String RU_ORIGIN = "https://ru.batmine.org";
    /** Строгий список официальных origin без пути и завершающего слэша. */
    public static final List<String> OFFICIAL_ORIGINS = List.of(GLOBAL_ORIGIN, RU_ORIGIN);

    private final String origin;
    private final String settingName;

    UpdateMirror(String origin, String settingName) {
        this.origin = origin;
        this.settingName = settingName;
    }

    /** Origin конкретного зеркала; у AUTO его нет. */
    public String origin() {
        return origin;
    }

    public String settingName() {
        return settingName;
    }

    /** Разбор значения настройки; null и незнакомые значения дают AUTO. */
    public static UpdateMirror fromSetting(String raw) {
        if (raw == null) return AUTO;
        String value = raw.trim();
        for (UpdateMirror mirror : values()) {
            if (mirror.settingName.equalsIgnoreCase(value)) return mirror;
        }
        return AUTO;
    }

    /** Конкретное зеркало по точному origin или {@code null}. */
    public static UpdateMirror forOrigin(String origin) {
        if (origin == null) return null;
        for (UpdateMirror mirror : List.of(GLOBAL, RU)) {
            if (mirror.origin.equals(origin)) return mirror;
        }
        return null;
    }

    public static boolean isOfficialOrigin(String origin) {
        return origin != null && OFFICIAL_ORIGINS.contains(origin);
    }

    /** True, если значение — сохранённое конкретное зеркало (не AUTO и не мусор). */
    public static boolean isConcreteSetting(String raw) {
        UpdateMirror mirror = fromSetting(raw);
        return mirror != AUTO && mirror.settingName.equalsIgnoreCase(raw == null ? "" : raw.trim());
    }
}
