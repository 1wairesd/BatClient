package com.wairesd.batmine.batclient.core.update;

/** Временные параметры проверки; вынесены для тестируемости и предсказуемости. */
public record UpdateTiming(
        long initialDelayMs,
        long autoIntervalMs,
        long autoJitterMs,
        long manualCooldownMs,
        long snoozeMs,
        long retryAfterFallbackMs,
        long retryAfterMaxMs) {

    public UpdateTiming {
        if (initialDelayMs < 0 || autoIntervalMs <= 0 || autoJitterMs < 0
                || manualCooldownMs < 0 || snoozeMs <= 0
                || retryAfterFallbackMs < 0 || retryAfterMaxMs < 0) {
            throw new IllegalArgumentException("Некорректные интервалы проверки обновлений");
        }
    }

    /** Повтор не чаще раза в 6 часов, snooze — 24 часа, jitter до 5 минут. */
    public static UpdateTiming defaults() {
        return new UpdateTiming(
                3_000L,
                6L * 60L * 60L * 1_000L,
                5L * 60L * 1_000L,
                3_000L,
                24L * 60L * 60L * 1_000L,
                60_000L,
                24L * 60L * 60L * 1_000L);
    }
}
