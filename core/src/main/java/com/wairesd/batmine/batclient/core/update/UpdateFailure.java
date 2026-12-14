package com.wairesd.batmine.batclient.core.update;

/** Причина неудачной проверки; сетевые ошибки никогда не маскируются под «обновлений нет». */
public enum UpdateFailure {
    NONE,
    NETWORK,
    TIMEOUT,
    RATE_LIMITED,
    SERVER_ERROR,
    INVALID_RESPONSE,
    REDIRECT_BLOCKED,
    BODY_TOO_LARGE,
    CANCELLED
}
