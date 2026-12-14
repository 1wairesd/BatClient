package com.wairesd.batmine.batclient.core.update;

/** Явная модель состояния проверки обновлений. */
public enum UpdateStatus {
    NOT_CHECKED,
    CHECKING,
    UP_TO_DATE,
    UPDATE_AVAILABLE,
    NO_COMPATIBLE_RELEASE,
    SERVICE_UNAVAILABLE,
    AUTO_CHECK_DISABLED
}
