package com.wairesd.batmine.batclient.core.update;

/** Настройки проверки, прочитанные из конфигурации версионным слоем. */
public record UpdatePreferences(boolean autoCheck, boolean notifications, UpdateMirror mirror) {

    public UpdatePreferences {
        if (mirror == null) mirror = UpdateMirror.AUTO;
    }

    public static UpdatePreferences defaults() {
        return new UpdatePreferences(true, true, UpdateMirror.AUTO);
    }

    /** Собирает настройки из полей конфигурации; неизвестный сервер даёт AUTO. */
    public static UpdatePreferences of(boolean autoCheck, boolean notifications, String serverSetting) {
        return new UpdatePreferences(autoCheck, notifications, UpdateMirror.fromSetting(serverSetting));
    }
}
