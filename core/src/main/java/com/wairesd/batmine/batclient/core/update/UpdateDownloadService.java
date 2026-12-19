package com.wairesd.batmine.batclient.core.update;

import com.wairesd.batmine.batclient.core.update.UpdateDownloadState.Failure;
import com.wairesd.batmine.batclient.core.update.UpdateModels.UpdateArtifact;
import com.wairesd.batmine.batclient.core.update.UpdateTransport.Response;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

/**
 * Скачивание JAR обновления с официального зеркала: проверка относительной
 * ссылки, ограничение размера на уровне транспорта, сверка размера и SHA-256,
 * атомарная запись в папку загрузок.
 *
 * <p>Сетевые операции идут вне потока рендера; слушатели получают состояния
 * через переданный {@link Executor}, который версионный слой направляет в
 * игровой поток. Одновременно выполняется только одна загрузка: повторный
 * старт той же версии игнорируется, старт другой версии отменяет прежнюю.</p>
 */
public final class UpdateDownloadService {

    public static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(60);
    private static final int MAX_CAUSE_DEPTH = 8;

    private final UpdateTransport transport;
    private final Path destinationDir;
    private final Duration requestTimeout;
    private final Executor mainExecutor;
    private final List<Consumer<UpdateDownloadState>> listeners = new CopyOnWriteArrayList<>();
    private final Object lock = new Object();

    private volatile UpdateDownloadState state = UpdateDownloadState.idle();
    private volatile boolean stopped;
    private long activeId;
    private long nextId;
    private CompletableFuture<Response> activeFuture;

    public UpdateDownloadService(UpdateTransport transport, Path destinationDir, Executor mainExecutor) {
        this(transport, destinationDir, mainExecutor, DEFAULT_TIMEOUT);
    }

    public UpdateDownloadService(UpdateTransport transport, Path destinationDir, Executor mainExecutor, Duration requestTimeout) {
        this.transport = Objects.requireNonNull(transport, "transport");
        this.destinationDir = Objects.requireNonNull(destinationDir, "destinationDir");
        this.requestTimeout = requestTimeout == null || requestTimeout.isNegative() || requestTimeout.isZero()
                ? DEFAULT_TIMEOUT : requestTimeout;
        this.mainExecutor = mainExecutor == null ? Runnable::run : mainExecutor;
    }

    public void addListener(Consumer<UpdateDownloadState> listener) {
        if (listener != null) listeners.add(listener);
    }

    public void removeListener(Consumer<UpdateDownloadState> listener) {
        if (listener != null) listeners.remove(listener);
    }

    public UpdateDownloadState state() {
        return state;
    }

    /** Текущее состояние, если оно относится к этой версии релиза; иначе IDLE. */
    public UpdateDownloadState stateFor(String version) {
        UpdateDownloadState current = state;
        return current.matches(version) ? current : UpdateDownloadState.idle();
    }

    public Path destinationDir() {
        return destinationDir;
    }

    /**
     * Запускает загрузку. Возвращает false, если входные данные не прошли
     * проверку, сервис остановлен или эта же версия уже скачивается.
     */
    public boolean start(String version, UpdateArtifact artifact, String origin) {
        if (version == null || version.isBlank() || artifact == null) return false;
        if (artifact.fileName() == null || !UpdateJsonParser.isSafeFileName(artifact.fileName())) return false;
        if (!UpdateMirror.isOfficialOrigin(origin)) return false;
        URI uri;
        try {
            uri = UpdateUrls.artifactDownload(origin, artifact.downloadUrl());
        } catch (RuntimeException e) {
            return false;
        }
        if (stopped) return false;

        long id;
        CompletableFuture<Response> previous;
        synchronized (lock) {
            if (stopped) return false;
            UpdateDownloadState current = state;
            if (current.status() == UpdateDownloadState.Status.DOWNLOADING && current.matches(version)) {
                return false;
            }
            id = ++nextId;
            activeId = id;
            previous = activeFuture;
            activeFuture = null;
            state = UpdateDownloadState.downloading(version, artifact.fileName(), artifact.size());
        }
        if (previous != null) previous.cancel(true);
        notifyListeners();

        CompletableFuture<Response> future;
        try {
            future = transport.get(uri, requestTimeout);
        } catch (RuntimeException e) {
            fail(id, version, artifact, Failure.NETWORK);
            return true;
        }
        if (future == null) {
            fail(id, version, artifact, Failure.INVALID_RESPONSE);
            return true;
        }
        synchronized (lock) {
            if (stopped || id != activeId) {
                future.cancel(true);
                return false;
            }
            activeFuture = future;
        }
        future.whenComplete((response, error) ->
                onResponse(id, version, artifact, origin, uri, response, error));
        return true;
    }

    private void onResponse(long id,
                            String version,
                            UpdateArtifact artifact,
                            String origin,
                            URI requestUri,
                            Response response,
                            Throwable error) {
        if (!isActive(id)) return;
        if (error != null || response == null) {
            fail(id, version, artifact, error == null ? Failure.INVALID_RESPONSE : mapThrowable(error));
            return;
        }
        Failure failure = process(id, version, artifact, origin, requestUri, response);
        if (failure != null) fail(id, version, artifact, failure);
    }

    /** Разбирает ответ; возвращает причину отказа или null, если состояние уже обновлено. */
    private Failure process(long id,
                            String version,
                            UpdateArtifact artifact,
                            String origin,
                            URI requestUri,
                            Response response) {
        int status = response.statusCode();
        if (status >= 300 && status < 400) return Failure.REDIRECT_BLOCKED;
        URI finalUri = response.finalUri();
        if (finalUri == null || !sameOfficialEndpoint(finalUri, origin, requestUri)) {
            return Failure.REDIRECT_BLOCKED;
        }
        if (status == 429) return Failure.RATE_LIMITED;
        if (status == 408 || status == 504) return Failure.TIMEOUT;
        if (status == 404) return Failure.NOT_FOUND;
        if (status != 200) return status >= 500 ? Failure.SERVER_ERROR : Failure.INVALID_RESPONSE;
        if (!isActive(id)) return null;

        byte[] body = response.body();
        if (body.length != artifact.size()) return Failure.SIZE_MISMATCH;
        if (!checksumMatches(body, artifact.sha256())) return Failure.CHECKSUM_MISMATCH;
        try {
            Path saved = writeAtomically(destinationDir, artifact.fileName(), body);
            finish(id, UpdateDownloadState.done(version, artifact.fileName(), saved, body.length));
            return null;
        } catch (IOException | RuntimeException e) {
            return Failure.IO_ERROR;
        }
    }

    private static boolean sameOfficialEndpoint(URI finalUri, String origin, URI requestUri) {
        if (finalUri == null || requestUri == null) return false;
        if (!"https".equalsIgnoreCase(finalUri.getScheme())) return false;
        if (finalUri.getUserInfo() != null) return false;
        int port = finalUri.getPort();
        if (port != -1 && port != 443) return false;
        try {
            URI official = URI.create(origin);
            if (!finalUri.getHost().equalsIgnoreCase(official.getHost())) return false;
        } catch (RuntimeException e) {
            return false;
        }
        String finalPath = finalUri.getRawPath();
        String requestPath = requestUri.getRawPath();
        if (!Objects.equals(finalPath, requestPath)) return false;
        String finalQuery = finalUri.getRawQuery();
        String requestQuery = requestUri.getRawQuery();
        return Objects.equals(finalQuery, requestQuery);
    }

    private static boolean checksumMatches(byte[] body, String expectedSha256) {
        if (expectedSha256 == null) return false;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String actual = HexFormat.of().formatHex(digest.digest(body));
            return MessageDigest.isEqual(
                    actual.getBytes(StandardCharsets.US_ASCII),
                    expectedSha256.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException e) {
            return false;
        }
    }

    private static Path writeAtomically(Path dir, String fileName, byte[] data) throws IOException {
        Path base = dir.toAbsolutePath().normalize();
        Files.createDirectories(base);
        Path target = base.resolve(fileName).normalize();
        if (!base.equals(target.getParent())) {
            throw new IOException("Недопустимый путь сохранения");
        }
        Path temp = Files.createTempFile(base, ".batclient-", ".part");
        try {
            Files.write(temp, data);
            try {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            return target;
        } catch (IOException | RuntimeException e) {
            try {
                Files.deleteIfExists(temp);
            } catch (IOException ignored) {
            }
            throw e;
        }
    }

    private boolean isActive(long id) {
        synchronized (lock) {
            return !stopped && id == activeId;
        }
    }

    private void fail(long id, String version, UpdateArtifact artifact, Failure failure) {
        finish(id, UpdateDownloadState.failed(version, artifact.fileName(), artifact.size(), failure));
    }

    private void finish(long id, UpdateDownloadState next) {
        synchronized (lock) {
            if (stopped || id != activeId) return;
            activeFuture = null;
            state = next;
        }
        notifyListeners();
    }

    private static Failure mapThrowable(Throwable error) {
        Throwable current = error;
        for (int i = 0; i < MAX_CAUSE_DEPTH && current != null; i++) {
            if (current instanceof CancellationException) return Failure.CANCELLED;
            if (current instanceof JdkHttpTransport.BodyTooLargeException) return Failure.TOO_LARGE;
            if (current instanceof HttpTimeoutException || current instanceof TimeoutException) return Failure.TIMEOUT;
            if (current instanceof IllegalArgumentException) return Failure.INVALID_RESPONSE;
            if (current instanceof CompletionException || current instanceof ExecutionException) {
                current = current.getCause();
                continue;
            }
            current = current.getCause();
        }
        return Failure.NETWORK;
    }

    private void notifyListeners() {
        if (stopped || listeners.isEmpty()) return;
        try {
            mainExecutor.execute(() -> {
                if (stopped) return;
                UpdateDownloadState current = state;
                for (Consumer<UpdateDownloadState> listener : listeners) {
                    try {
                        listener.accept(current);
                    } catch (RuntimeException ignored) {
                    }
                }
            });
        } catch (RuntimeException ignored) {
        }
    }

    /** Отменяет активную загрузку и закрывает транспорт. Идемпотентно. */
    public void shutdown() {
        CompletableFuture<Response> toCancel;
        synchronized (lock) {
            if (stopped) return;
            stopped = true;
            activeId = 0;
            toCancel = activeFuture;
            activeFuture = null;
        }
        if (toCancel != null) toCancel.cancel(true);
        try {
            transport.close();
        } catch (RuntimeException ignored) {
        }
    }
}
