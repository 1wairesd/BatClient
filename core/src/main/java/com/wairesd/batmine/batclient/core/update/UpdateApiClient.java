package com.wairesd.batmine.batclient.core.update;

import com.wairesd.batmine.batclient.core.update.UpdateJsonParser.ErrorBody;
import com.wairesd.batmine.batclient.core.update.UpdateTransport.Response;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Collection;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;

/**
 * Клиент публичного API проверки обновлений. Ходит только на официальные
 * origin из allowlist, не следует редиректам, проверяет фактический URI ответа,
 * ограничивает тело и различает «нет совместимого релиза» и сетевые сбои.
 */
public final class UpdateApiClient implements AutoCloseable {

    private static final String MINECRAFT_PATTERN = "[0-9A-Za-z][0-9A-Za-z._-]{0,31}";
    private static final String LATEST_PATH = "/api/client/latest";
    private static final String ERR_CLIENT_NO_COMPATIBLE_RELEASE = "ERR_1309_CLIENT_NO_COMPATIBLE_RELEASE";
    private static final String ERR_CLIENT_RELEASE_NOT_FOUND = "ERR_1307_CLIENT_RELEASE_NOT_FOUND";
    private static final String ERR_CLIENT_ARTIFACT_NOT_FOUND = "ERR_1308_CLIENT_ARTIFACT_NOT_FOUND";

    private final UpdateTransport transport;
    private final Set<String> allowedOrigins;
    private final Duration requestTimeout;
    private final Clock clock;
    private final int maxBodyBytes;
    private final long retryAfterFallbackMs;
    private final long retryAfterMaxMs;

    public UpdateApiClient(UpdateTransport transport,
                           Collection<String> allowedOrigins,
                           Duration requestTimeout,
                           Clock clock,
                           int maxBodyBytes,
                           long retryAfterFallbackMs,
                           long retryAfterMaxMs) {
        if (transport == null) throw new IllegalArgumentException("Транспорт не задан");
        if (allowedOrigins == null || allowedOrigins.isEmpty()) {
            throw new IllegalArgumentException("Список разрешённых доменов пуст");
        }
        for (String origin : allowedOrigins) {
            if (!UpdateMirror.isOfficialOrigin(origin)) {
                throw new IllegalArgumentException("Недопустимый домен: " + origin);
            }
        }
        this.transport = transport;
        this.allowedOrigins = Set.copyOf(allowedOrigins);
        this.requestTimeout = requestTimeout == null ? Duration.ofSeconds(8) : requestTimeout;
        this.clock = clock == null ? Clock.systemUTC() : clock;
        this.maxBodyBytes = Math.max(1, maxBodyBytes);
        this.retryAfterFallbackMs = Math.max(0L, retryAfterFallbackMs);
        this.retryAfterMaxMs = Math.max(this.retryAfterFallbackMs, retryAfterMaxMs);
    }

    /** Рабочая конфигурация: только официальные зеркала и стандартные лимиты. */
    public static UpdateApiClient official(UpdateTransport transport, UpdateTiming timing, Duration requestTimeout) {
        UpdateTiming t = timing == null ? UpdateTiming.defaults() : timing;
        return new UpdateApiClient(transport, UpdateMirror.OFFICIAL_ORIGINS, requestTimeout,
                Clock.systemUTC(), UpdateJsonParser.MAX_BODY_BYTES,
                t.retryAfterFallbackMs(), t.retryAfterMaxMs());
    }

    /**
     * Запрашивает последний стабильный релиз для версии Minecraft.
     * Результат никогда не выбрасывает исключения наружу.
     */
    public CompletableFuture<UpdateCheckResult> checkLatest(String origin, String minecraftVersion) {
        if (origin == null || !allowedOrigins.contains(origin) || !UpdateMirror.isOfficialOrigin(origin)) {
            return CompletableFuture.completedFuture(
                    UpdateCheckResult.failure(UpdateFailure.INVALID_RESPONSE, "ORIGIN_NOT_ALLOWED", 0L));
        }
        if (minecraftVersion == null || !minecraftVersion.trim().matches(MINECRAFT_PATTERN)) {
            return CompletableFuture.completedFuture(
                    UpdateCheckResult.failure(UpdateFailure.INVALID_RESPONSE, "MINECRAFT_INVALID", 0L));
        }
        URI uri;
        try {
            String mc = URLEncoder.encode(minecraftVersion.trim(), StandardCharsets.UTF_8);
            uri = URI.create(origin + LATEST_PATH + "?minecraft=" + mc + "&channel=stable");
        } catch (RuntimeException e) {
            return CompletableFuture.completedFuture(
                    UpdateCheckResult.failure(UpdateFailure.INVALID_RESPONSE, "URI_INVALID", 0L));
        }

        CompletableFuture<Response> raw;
        try {
            raw = transport.get(uri, requestTimeout);
        } catch (RuntimeException e) {
            return CompletableFuture.completedFuture(
                    UpdateCheckResult.failure(UpdateFailure.NETWORK, null, 0L));
        }
        if (raw == null) {
            return CompletableFuture.completedFuture(
                    UpdateCheckResult.failure(UpdateFailure.INVALID_RESPONSE, null, 0L));
        }

        CompletableFuture<UpdateCheckResult> result = raw.handle((response, error) -> {
            if (error != null) return fromThrowable(error);
            try {
                return mapResponse(origin, uri, response);
            } catch (RuntimeException e) {
                return UpdateCheckResult.failure(UpdateFailure.INVALID_RESPONSE, null, 0L);
            }
        });
        // Отмена внешнего future должна отменять и HTTP-запрос.
        result.whenComplete((r, e) -> {
            if (result.isCancelled()) raw.cancel(true);
        });
        return result;
    }

    private UpdateCheckResult mapResponse(String origin, URI requestUri, Response response) {
        if (response == null) {
            return UpdateCheckResult.failure(UpdateFailure.INVALID_RESPONSE, null, 0L);
        }
        int status = response.statusCode();
        if (status >= 300 && status < 400) {
            return UpdateCheckResult.failure(UpdateFailure.REDIRECT_BLOCKED, "HTTP_" + status, 0L);
        }
        URI finalUri = response.finalUri();
        if (finalUri == null || !sameOfficialEndpoint(finalUri, origin, requestUri)) {
            return UpdateCheckResult.failure(UpdateFailure.REDIRECT_BLOCKED, "FINAL_URI_MISMATCH", 0L);
        }
        byte[] body = response.body();
        if (body.length > maxBodyBytes) {
            return UpdateCheckResult.failure(UpdateFailure.BODY_TOO_LARGE, null, 0L);
        }

        if (status == 200) {
            try {
                return UpdateCheckResult.release(UpdateJsonParser.parseLatestResponse(body));
            } catch (UpdateJsonParser.ParseException e) {
                ErrorBody errorBody = UpdateJsonParser.parseErrorBody(body);
                return UpdateCheckResult.failure(UpdateFailure.INVALID_RESPONSE,
                        errorBody == null ? null : errorBody.code(), 0L);
            }
        }
        if (status == 404) {
            ErrorBody errorBody = UpdateJsonParser.parseErrorBody(body);
            String code = errorBody == null ? null : errorBody.code();
            if (ERR_CLIENT_NO_COMPATIBLE_RELEASE.equals(code)
                    || ERR_CLIENT_RELEASE_NOT_FOUND.equals(code)
                    || ERR_CLIENT_ARTIFACT_NOT_FOUND.equals(code)) {
                return UpdateCheckResult.noCompatibleRelease(code);
            }
            return UpdateCheckResult.failure(UpdateFailure.INVALID_RESPONSE, code, 0L);
        }
        if (status == 429) {
            ErrorBody errorBody = UpdateJsonParser.parseErrorBody(body);
            long retry = parseRetryAfter(response.header("retry-after"));
            return UpdateCheckResult.failure(UpdateFailure.RATE_LIMITED,
                    errorBody == null ? null : errorBody.code(), retry);
        }
        if (status == 408 || status == 504) {
            return UpdateCheckResult.failure(UpdateFailure.TIMEOUT, "HTTP_" + status, 0L);
        }
        if (status == 400) {
            ErrorBody errorBody = UpdateJsonParser.parseErrorBody(body);
            return UpdateCheckResult.failure(UpdateFailure.INVALID_RESPONSE,
                    errorBody == null ? "HTTP_400" : errorBody.code(), 0L);
        }
        ErrorBody errorBody = UpdateJsonParser.parseErrorBody(body);
        String code = errorBody == null ? "HTTP_" + status : errorBody.code();
        return UpdateCheckResult.failure(UpdateFailure.SERVER_ERROR, code, 0L);
    }

    private boolean sameOfficialEndpoint(URI finalUri, String origin, URI requestUri) {
        if (finalUri == null) return false;
        if (!"https".equalsIgnoreCase(finalUri.getScheme())) return false;
        if (finalUri.getUserInfo() != null) return false;
        if (finalUri.getPort() != -1 && finalUri.getPort() != 443) return false;
        String expectedHost;
        try {
            expectedHost = URI.create(origin).getHost();
        } catch (RuntimeException e) {
            return false;
        }
        if (expectedHost == null || !expectedHost.equalsIgnoreCase(finalUri.getHost())) return false;
        if (!LATEST_PATH.equals(finalUri.getPath())) return false;
        return requestUri.getQuery() == null
                ? finalUri.getQuery() == null
                : requestUri.getQuery().equals(finalUri.getQuery());
    }

    long parseRetryAfter(String header) {
        if (header == null || header.isBlank()) return clampRetry(retryAfterFallbackMs);
        String value = header.trim();
        boolean digits = true;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < '0' || c > '9') { digits = false; break; }
        }
        if (digits) {
            try {
                long seconds = Long.parseLong(value);
                if (seconds < 0) return clampRetry(retryAfterFallbackMs);
                if (seconds > Long.MAX_VALUE / 1000L) return retryAfterMaxMs;
                return clampRetry(seconds * 1000L);
            } catch (NumberFormatException e) {
                return retryAfterMaxMs;
            }
        }
        try {
            ZonedDateTime date = ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME);
            long diff = date.toInstant().toEpochMilli() - clock.millis();
            if (diff <= 0) return 0L;
            return clampRetry(diff);
        } catch (DateTimeParseException e) {
            return clampRetry(retryAfterFallbackMs);
        }
    }

    private long clampRetry(long ms) {
        if (ms <= 0L) return 0L;
        return Math.min(ms, retryAfterMaxMs);
    }

    private static UpdateCheckResult fromThrowable(Throwable error) {
        Throwable t = unwrap(error);
        if (t instanceof CancellationException) {
            return UpdateCheckResult.failure(UpdateFailure.CANCELLED, null, 0L);
        }
        Throwable cursor = t;
        int depth = 0;
        while (cursor != null && depth++ < 8) {
            if (cursor instanceof JdkHttpTransport.BodyTooLargeException) {
                return UpdateCheckResult.failure(UpdateFailure.BODY_TOO_LARGE, null, 0L);
            }
            if (cursor instanceof HttpTimeoutException || cursor instanceof TimeoutException) {
                return UpdateCheckResult.failure(UpdateFailure.TIMEOUT, null, 0L);
            }
            cursor = cursor.getCause();
        }
        if (t instanceof IllegalArgumentException) {
            return UpdateCheckResult.failure(UpdateFailure.INVALID_RESPONSE, null, 0L);
        }
        return UpdateCheckResult.failure(UpdateFailure.NETWORK, null, 0L);
    }

    private static Throwable unwrap(Throwable error) {
        Throwable t = error;
        while ((t instanceof CompletionException || t instanceof ExecutionException) && t.getCause() != null) {
            t = t.getCause();
        }
        return t;
    }

    @Override
    public void close() {
        try {
            transport.close();
        } catch (RuntimeException ignored) {
        }
    }
}
