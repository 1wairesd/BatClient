package com.wairesd.batmine.batclient.core.update;

/** Сохраняемое состояние уведомлений: пропуск версии, snooze, последняя удачная проверка, зеркало. */
public record UpdatePersistentState(
        String skippedVersion,
        long snoozeUntilMs,
        long lastSuccessfulCheckMs,
        String rememberedMirror) {

    public UpdatePersistentState {
        if (skippedVersion != null) {
            SemVer parsed = SemVer.tryParse(skippedVersion);
            skippedVersion = parsed == null ? null : skippedVersion.trim();
        }
        if (snoozeUntilMs < 0L) snoozeUntilMs = 0L;
        if (lastSuccessfulCheckMs < 0L) lastSuccessfulCheckMs = 0L;
        if (rememberedMirror != null && !UpdateMirror.isConcreteSetting(rememberedMirror)) {
            rememberedMirror = null;
        } else if (rememberedMirror != null) {
            rememberedMirror = UpdateMirror.fromSetting(rememberedMirror).settingName();
        }
    }

    public static UpdatePersistentState empty() {
        return new UpdatePersistentState(null, 0L, 0L, null);
    }

    public UpdatePersistentState withSkippedVersion(String version) {
        return new UpdatePersistentState(version, snoozeUntilMs, lastSuccessfulCheckMs, rememberedMirror);
    }

    public UpdatePersistentState withSnoozeUntil(long untilMs) {
        return new UpdatePersistentState(skippedVersion, untilMs, lastSuccessfulCheckMs, rememberedMirror);
    }

    public UpdatePersistentState withSuccessfulCheck(long atMs, String mirror) {
        return new UpdatePersistentState(skippedVersion, snoozeUntilMs, atMs, mirror);
    }
}
