package com.wairesd.batmine.batclient.core.update;

import com.wairesd.batmine.batclient.core.update.UpdateModels.UpdateArtifact;
import com.wairesd.batmine.batclient.core.update.UpdateModels.UpdateRelease;

/**
 * Снимок результата проверки. Неизменяем и потокобезопасен; состояние
 * {@code CHECKING} не несёт старых данных как подтверждения доступности релиза.
 */
public record UpdateSnapshot(
        UpdateStatus status,
        UpdateRelease release,
        UpdateArtifact artifact,
        String origin,
        long checkedAtMs,
        long lastSuccessfulCheckMs,
        boolean manual,
        boolean installedNewer,
        UpdateFailure failure,
        String errorCode,
        long retryAfterMs) {

    public UpdateSnapshot {
        if (status == null) status = UpdateStatus.NOT_CHECKED;
        if (failure == null) failure = UpdateFailure.NONE;
    }

    public static UpdateSnapshot initial(long lastSuccessfulCheckMs) {
        return new UpdateSnapshot(UpdateStatus.NOT_CHECKED, null, null, null, 0L,
                Math.max(0L, lastSuccessfulCheckMs), false, false, UpdateFailure.NONE, null, 0L);
    }

    public boolean hasAvailableUpdate() {
        return status == UpdateStatus.UPDATE_AVAILABLE && release != null && artifact != null;
    }

    public boolean isChecking() {
        return status == UpdateStatus.CHECKING;
    }
}
