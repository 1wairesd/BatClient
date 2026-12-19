package com.wairesd.batmine.batclient.core.update;

import java.nio.file.Path;

/**
 * Состояние скачивания JAR обновления. Иммутабельная запись: UI читает её
 * через менеджер обновлений и перерисовывается по уведомлению слушателя.
 */
public record UpdateDownloadState(
        Status status,
        String version,
        String fileName,
        Path file,
        long totalBytes,
        Failure failure) {

    public enum Status { IDLE, DOWNLOADING, DONE, FAILED }

    public enum Failure {
        NONE,
        NETWORK,
        TIMEOUT,
        RATE_LIMITED,
        SERVER_ERROR,
        NOT_FOUND,
        INVALID_RESPONSE,
        REDIRECT_BLOCKED,
        TOO_LARGE,
        SIZE_MISMATCH,
        CHECKSUM_MISMATCH,
        IO_ERROR,
        CANCELLED
    }

    public UpdateDownloadState {
        status = status == null ? Status.IDLE : status;
        failure = failure == null ? Failure.NONE : failure;
        totalBytes = Math.max(0L, totalBytes);
        if (status == Status.FAILED && failure == Failure.NONE) failure = Failure.NETWORK;
    }

    public static UpdateDownloadState idle() {
        return new UpdateDownloadState(Status.IDLE, null, null, null, 0L, Failure.NONE);
    }

    public static UpdateDownloadState downloading(String version, String fileName, long totalBytes) {
        return new UpdateDownloadState(Status.DOWNLOADING, version, fileName, null, totalBytes, Failure.NONE);
    }

    public static UpdateDownloadState done(String version, String fileName, Path file, long totalBytes) {
        return new UpdateDownloadState(Status.DONE, version, fileName, file, totalBytes, Failure.NONE);
    }

    public static UpdateDownloadState failed(String version, String fileName, long totalBytes, Failure failure) {
        Failure reason = failure == null || failure == Failure.NONE ? Failure.NETWORK : failure;
        return new UpdateDownloadState(Status.FAILED, version, fileName, null, totalBytes, reason);
    }

    /** Состояние относится к указанной версии релиза. */
    public boolean matches(String otherVersion) {
        return otherVersion != null && otherVersion.equals(version);
    }
}
