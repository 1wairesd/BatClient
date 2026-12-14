package com.wairesd.batmine.batclient.core.update;

/** Результат одной попытки запроса к конкретному зеркалу. */
public record UpdateCheckResult(
        Kind kind,
        UpdateModels.UpdateRelease release,
        UpdateFailure failure,
        String errorCode,
        long retryAfterMs) {

    public enum Kind { RELEASE, NO_COMPATIBLE_RELEASE, FAILURE }

    public UpdateCheckResult {
        if (kind == null) kind = Kind.FAILURE;
        if (failure == null) failure = UpdateFailure.NONE;
        retryAfterMs = Math.max(0L, retryAfterMs);
    }

    public static UpdateCheckResult release(UpdateModels.UpdateRelease release) {
        return new UpdateCheckResult(Kind.RELEASE, release, UpdateFailure.NONE, null, 0L);
    }

    public static UpdateCheckResult noCompatibleRelease(String errorCode) {
        return new UpdateCheckResult(Kind.NO_COMPATIBLE_RELEASE, null, UpdateFailure.NONE, errorCode, 0L);
    }

    public static UpdateCheckResult failure(UpdateFailure failure, String errorCode, long retryAfterMs) {
        return new UpdateCheckResult(Kind.FAILURE, null, failure == null ? UpdateFailure.INVALID_RESPONSE : failure,
                errorCode, retryAfterMs);
    }
}
