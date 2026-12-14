package com.wairesd.batmine.batclient.core.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wairesd.batmine.batclient.core.update.UpdateTransport.Response;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class UpdateApiClientTest {

    private static final long BASE_MS = Instant.parse("2026-12-14T10:00:00Z").toEpochMilli();

    private static UpdateCheckResult get(UpdateApiClient client, String origin) throws Exception {
        return client.checkLatest(origin, "1.21.11").get(2, TimeUnit.SECONDS);
    }

    private static void respondWithStatus(UpdateTestSupport.FakeTransport transport, int status, String body,
                                          Map<String, String> headers) {
        transport.handler = uri -> CompletableFuture.completedFuture(
                UpdateTestSupport.status(uri, status, body, headers));
    }

    @Test
    void buildsOfficialRequestWithTimeoutAndParsesRelease() throws Exception {
        UpdateTestSupport.FakeTransport transport = new UpdateTestSupport.FakeTransport();
        UpdateTestSupport.MutableClock clock = new UpdateTestSupport.MutableClock(BASE_MS);
        UpdateApiClient client = UpdateTestSupport.apiClient(transport, clock);

        UpdateCheckResult result = get(client, UpdateTestSupport.GLOBAL);
        assertEquals(UpdateCheckResult.Kind.RELEASE, result.kind());
        assertNotNull(result.release());
        assertEquals("1.1.0", result.release().version());
        assertEquals("stable", result.release().channel());
        assertEquals(1, transport.requests.size());
        URI uri = transport.requests.get(0);
        assertEquals("https", uri.getScheme());
        assertEquals("batmine.org", uri.getHost());
        assertEquals("/api/client/latest", uri.getPath());
        assertEquals("minecraft=1.21.11&channel=stable", uri.getQuery());
        assertEquals(List.of(Duration.ofSeconds(4)), transport.timeouts);
        assertEquals(List.of("https://batmine.org"), transport.hosts());
        assertEquals(0, transport.closes.get());

        UpdateCheckResult ru = get(client, UpdateTestSupport.RU);
        assertEquals(UpdateCheckResult.Kind.RELEASE, ru.kind());
        assertEquals("ru.batmine.org", transport.requests.get(1).getHost());
    }

    @Test
    void rejectsUnknownOriginsAndUnsafeMinecraftVersionsWithoutRequest() throws Exception {
        UpdateTestSupport.FakeTransport transport = new UpdateTestSupport.FakeTransport();
        UpdateApiClient client = UpdateTestSupport.apiClient(transport, new UpdateTestSupport.MutableClock(BASE_MS));

        UpdateCheckResult evil = get(client, "https://evil.example");
        assertEquals(UpdateCheckResult.Kind.FAILURE, evil.kind());
        assertEquals(UpdateFailure.INVALID_RESPONSE, evil.failure());
        assertEquals("ORIGIN_NOT_ALLOWED", evil.errorCode());

        UpdateCheckResult trailing = get(client, "https://batmine.org/");
        assertEquals("ORIGIN_NOT_ALLOWED", trailing.errorCode());

        UpdateCheckResult nullOrigin = get(client, null);
        assertEquals("ORIGIN_NOT_ALLOWED", nullOrigin.errorCode());

        UpdateCheckResult badMc = client.checkLatest(UpdateTestSupport.GLOBAL, "../1.21.11")
                .get(2, TimeUnit.SECONDS);
        assertEquals(UpdateCheckResult.Kind.FAILURE, badMc.kind());
        assertEquals("MINECRAFT_INVALID", badMc.errorCode());

        UpdateCheckResult nullMc = client.checkLatest(UpdateTestSupport.GLOBAL, null).get(2, TimeUnit.SECONDS);
        assertEquals("MINECRAFT_INVALID", nullMc.errorCode());
        assertTrue(transport.requests.isEmpty());
    }

    @Test
    void constructorValidatesDependenciesAndAllowlist() {
        UpdateTestSupport.FakeTransport transport = new UpdateTestSupport.FakeTransport();
        Duration timeout = Duration.ofSeconds(2);
        UpdateTestSupport.MutableClock clock = new UpdateTestSupport.MutableClock(BASE_MS);
        assertThrows(IllegalArgumentException.class,
                () -> new UpdateApiClient(null, UpdateMirror.OFFICIAL_ORIGINS, timeout, clock, 1000, 1, 2));
        assertThrows(IllegalArgumentException.class,
                () -> new UpdateApiClient(transport, List.of(), timeout, clock, 1000, 1, 2));
        assertThrows(IllegalArgumentException.class,
                () -> new UpdateApiClient(transport, null, timeout, clock, 1000, 1, 2));
        assertThrows(IllegalArgumentException.class,
                () -> new UpdateApiClient(transport, List.of("https://evil.example"), timeout, clock, 1000, 1, 2));
        assertThrows(IllegalArgumentException.class,
                () -> new UpdateApiClient(transport, List.of("http://batmine.org"), timeout, clock, 1000, 1, 2));
    }

    @Test
    void mapsBusinessNotFoundCodesAndMalformedSuccess() throws Exception {
        UpdateTestSupport.FakeTransport transport = new UpdateTestSupport.FakeTransport();
        UpdateApiClient client = UpdateTestSupport.apiClient(transport, new UpdateTestSupport.MutableClock(BASE_MS));

        for (String code : List.of("ERR_1309_CLIENT_NO_COMPATIBLE_RELEASE",
                "ERR_1307_CLIENT_RELEASE_NOT_FOUND", "ERR_1308_CLIENT_ARTIFACT_NOT_FOUND")) {
            respondWithStatus(transport, 404, UpdateTestSupport.errorBody(code, "нет релиза"), Map.of());
            UpdateCheckResult result = get(client, UpdateTestSupport.GLOBAL);
            assertEquals(UpdateCheckResult.Kind.NO_COMPATIBLE_RELEASE, result.kind(), code);
            assertEquals(code, result.errorCode());
            assertEquals(UpdateFailure.NONE, result.failure());
            assertNull(result.release());
        }

        respondWithStatus(transport, 404, UpdateTestSupport.errorBody("ERR_9999_OTHER", "другая"), Map.of());
        UpdateCheckResult other404 = get(client, UpdateTestSupport.GLOBAL);
        assertEquals(UpdateCheckResult.Kind.FAILURE, other404.kind());
        assertEquals(UpdateFailure.INVALID_RESPONSE, other404.failure());
        assertEquals("ERR_9999_OTHER", other404.errorCode());

        respondWithStatus(transport, 404, "not json", Map.of());
        UpdateCheckResult garbage404 = get(client, UpdateTestSupport.GLOBAL);
        assertEquals(UpdateCheckResult.Kind.FAILURE, garbage404.kind());
        assertEquals(UpdateFailure.INVALID_RESPONSE, garbage404.failure());
        assertNull(garbage404.errorCode());

        respondWithStatus(transport, 200, "{broken", Map.of());
        UpdateCheckResult broken200 = get(client, UpdateTestSupport.GLOBAL);
        assertEquals(UpdateCheckResult.Kind.FAILURE, broken200.kind());
        assertEquals(UpdateFailure.INVALID_RESPONSE, broken200.failure());

        respondWithStatus(transport, 200, UpdateTestSupport.latestBody("not-semver"), Map.of());
        UpdateCheckResult badRelease = get(client, UpdateTestSupport.GLOBAL);
        assertEquals(UpdateCheckResult.Kind.FAILURE, badRelease.kind());
        assertEquals(UpdateFailure.INVALID_RESPONSE, badRelease.failure());
    }

    @Test
    void mapsRateLimitRetryAfterSecondsAndCaps() throws Exception {
        UpdateTestSupport.FakeTransport transport = new UpdateTestSupport.FakeTransport();
        UpdateTestSupport.MutableClock clock = new UpdateTestSupport.MutableClock(BASE_MS);
        UpdateApiClient client = UpdateTestSupport.apiClient(transport, clock);

        respondWithStatus(transport, 429,
                UpdateTestSupport.errorBody("ERR_2004_RATE_LIMITED", "часто"),
                Map.of("Retry-After", "120"));
        UpdateCheckResult result = get(client, UpdateTestSupport.GLOBAL);
        assertEquals(UpdateCheckResult.Kind.FAILURE, result.kind());
        assertEquals(UpdateFailure.RATE_LIMITED, result.failure());
        assertEquals("ERR_2004_RATE_LIMITED", result.errorCode());
        assertEquals(120_000L, result.retryAfterMs());

        assertEquals(86_400_000L, client.parseRetryAfter("999999999999999999999"));
        assertEquals(86_400_000L, client.parseRetryAfter("9999999999"));
        assertEquals(60_000L, client.parseRetryAfter(null));
        assertEquals(60_000L, client.parseRetryAfter(""));
        assertEquals(60_000L, client.parseRetryAfter("not-a-date"));
        assertEquals(0L, client.parseRetryAfter("0"));
    }

    @Test
    void parsesHttpDateRetryAfterAgainstInjectedClock() throws Exception {
        UpdateTestSupport.FakeTransport transport = new UpdateTestSupport.FakeTransport();
        UpdateTestSupport.MutableClock clock = new UpdateTestSupport.MutableClock(BASE_MS);
        UpdateApiClient client = UpdateTestSupport.apiClient(transport, clock);

        assertEquals(30_000L, client.parseRetryAfter("Mon, 14 Dec 2026 10:00:30 GMT"));
        assertEquals(86_400_000L, client.parseRetryAfter("Tue, 15 Dec 2026 12:00:00 GMT"));
        assertEquals(0L, client.parseRetryAfter("Mon, 14 Dec 2026 09:59:00 GMT"));
        assertEquals(60_000L, client.parseRetryAfter("Mon, 14 Dec 99:99:99 GMT"));
    }

    @Test
    void mapsServerClientAndTimeoutStatuses() throws Exception {
        UpdateTestSupport.FakeTransport transport = new UpdateTestSupport.FakeTransport();
        UpdateApiClient client = UpdateTestSupport.apiClient(transport, new UpdateTestSupport.MutableClock(BASE_MS));

        respondWithStatus(transport, 400, UpdateTestSupport.errorBody("ERR_1200_VALIDATION_ERROR", "плохо"), Map.of());
        UpdateCheckResult badRequest = get(client, UpdateTestSupport.GLOBAL);
        assertEquals(UpdateFailure.INVALID_RESPONSE, badRequest.failure());
        assertEquals("ERR_1200_VALIDATION_ERROR", badRequest.errorCode());

        respondWithStatus(transport, 400, "", Map.of());
        UpdateCheckResult emptyBadRequest = get(client, UpdateTestSupport.GLOBAL);
        assertEquals(UpdateFailure.INVALID_RESPONSE, emptyBadRequest.failure());
        assertEquals("HTTP_400", emptyBadRequest.errorCode());

        for (int status : new int[] { 408, 504 }) {
            respondWithStatus(transport, status, "", Map.of());
            UpdateCheckResult timeout = get(client, UpdateTestSupport.GLOBAL);
            assertEquals(UpdateFailure.TIMEOUT, timeout.failure(), "status " + status);
            assertEquals("HTTP_" + status, timeout.errorCode());
        }

        for (int status : new int[] { 500, 502, 503 }) {
            respondWithStatus(transport, status, UpdateTestSupport.errorBody("ERR_2102_SERVICE_UNAVAILABLE", "нет"), Map.of());
            UpdateCheckResult server = get(client, UpdateTestSupport.GLOBAL);
            assertEquals(UpdateFailure.SERVER_ERROR, server.failure(), "status " + status);
            assertEquals("ERR_2102_SERVICE_UNAVAILABLE", server.errorCode());
        }

        respondWithStatus(transport, 503, "", Map.of());
        UpdateCheckResult noBody503 = get(client, UpdateTestSupport.GLOBAL);
        assertEquals(UpdateFailure.SERVER_ERROR, noBody503.failure());
        assertEquals("HTTP_503", noBody503.errorCode());
    }

    @Test
    void blocksRedirectsAndUnexpectedFinalUris() throws Exception {
        UpdateTestSupport.FakeTransport transport = new UpdateTestSupport.FakeTransport();
        UpdateApiClient client = UpdateTestSupport.apiClient(transport, new UpdateTestSupport.MutableClock(BASE_MS));

        for (int status : new int[] { 301, 302, 307, 308 }) {
            respondWithStatus(transport, status, "", Map.of("Location", "https://evil.example"));
            UpdateCheckResult result = get(client, UpdateTestSupport.GLOBAL);
            assertEquals(UpdateCheckResult.Kind.FAILURE, result.kind());
            assertEquals(UpdateFailure.REDIRECT_BLOCKED, result.failure());
            assertEquals("HTTP_" + status, result.errorCode());
        }

        String query = "minecraft=1.21.11&channel=stable";
        String[] badFinalUris = {
                "https://evil.example/api/client/latest?" + query,
                "http://batmine.org/api/client/latest?" + query,
                "https://batmine.org:8443/api/client/latest?" + query,
                "https://user@batmine.org/api/client/latest?" + query,
                "https://ru.batmine.org/api/client/latest?" + query,
                "https://batmine.org/api/client/other?" + query,
                "https://batmine.org/api/client/latest?minecraft=26.3&channel=stable",
                "https://batmine.org/api/client/latest"
        };
        for (String bad : badFinalUris) {
            transport.handler = uri -> CompletableFuture.completedFuture(new Response(200, URI.create(bad), Map.of(),
                    UpdateTestSupport.latestBody("1.1.0").getBytes(StandardCharsets.UTF_8)));
            UpdateCheckResult result = get(client, UpdateTestSupport.GLOBAL);
            assertEquals(UpdateFailure.REDIRECT_BLOCKED, result.failure(), bad);
            assertEquals("FINAL_URI_MISMATCH", result.errorCode(), bad);
        }

        transport.handler = uri -> CompletableFuture.completedFuture(
                new Response(200, null, Map.of(), new byte[0]));
        assertEquals(UpdateFailure.REDIRECT_BLOCKED, get(client, UpdateTestSupport.GLOBAL).failure());
    }

    @Test
    void rejectsOversizedResponseBody() throws Exception {
        UpdateTestSupport.FakeTransport transport = new UpdateTestSupport.FakeTransport();
        UpdateApiClient client = new UpdateApiClient(transport, UpdateMirror.OFFICIAL_ORIGINS,
                Duration.ofSeconds(2), new UpdateTestSupport.MutableClock(BASE_MS), 32, 60_000L, 86_400_000L);
        transport.handler = uri -> CompletableFuture.completedFuture(UpdateTestSupport.ok(uri, "x".repeat(100)));
        UpdateCheckResult result = get(client, UpdateTestSupport.GLOBAL);
        assertEquals(UpdateCheckResult.Kind.FAILURE, result.kind());
        assertEquals(UpdateFailure.BODY_TOO_LARGE, result.failure());
    }

    @Test
    void mapsTransportExceptionsAndNullResponses() throws Exception {
        UpdateTestSupport.FakeTransport transport = new UpdateTestSupport.FakeTransport();
        UpdateApiClient client = UpdateTestSupport.apiClient(transport, new UpdateTestSupport.MutableClock(BASE_MS));

        transport.handler = uri -> CompletableFuture.failedFuture(new HttpTimeoutException("timeout"));
        assertEquals(UpdateFailure.TIMEOUT, get(client, UpdateTestSupport.GLOBAL).failure());

        transport.handler = uri -> CompletableFuture.failedFuture(new CompletionException(new IOException("нет сети")));
        assertEquals(UpdateFailure.NETWORK, get(client, UpdateTestSupport.GLOBAL).failure());

        transport.handler = uri -> CompletableFuture.failedFuture(new CancellationException("cancel"));
        assertEquals(UpdateFailure.CANCELLED, get(client, UpdateTestSupport.GLOBAL).failure());

        transport.handler = uri -> CompletableFuture.failedFuture(new IllegalArgumentException("bad"));
        assertEquals(UpdateFailure.INVALID_RESPONSE, get(client, UpdateTestSupport.GLOBAL).failure());

        transport.handler = uri -> CompletableFuture.failedFuture(new JdkHttpTransport.BodyTooLargeException("big"));
        assertEquals(UpdateFailure.BODY_TOO_LARGE, get(client, UpdateTestSupport.GLOBAL).failure());

        transport.handler = uri -> {
            throw new IllegalStateException("sync failure");
        };
        assertEquals(UpdateFailure.NETWORK, get(client, UpdateTestSupport.GLOBAL).failure());

        transport.handler = uri -> null;
        assertEquals(UpdateFailure.INVALID_RESPONSE, get(client, UpdateTestSupport.GLOBAL).failure());

        transport.handler = uri -> CompletableFuture.completedFuture(null);
        assertEquals(UpdateFailure.INVALID_RESPONSE, get(client, UpdateTestSupport.GLOBAL).failure());
    }

    @Test
    void cancellationPropagatesToUnderlyingRequest() {
        UpdateTestSupport.FakeTransport transport = new UpdateTestSupport.FakeTransport();
        UpdateApiClient client = UpdateTestSupport.apiClient(transport, new UpdateTestSupport.MutableClock(BASE_MS));
        CompletableFuture<Response> pending = new CompletableFuture<>();
        transport.handler = uri -> pending;

        CompletableFuture<UpdateCheckResult> result = client.checkLatest(UpdateTestSupport.GLOBAL, "1.21.11");
        assertFalse(result.isDone());
        assertTrue(result.cancel(true));
        assertTrue(pending.isCancelled());
    }

    @Test
    void closeDelegatesToTransportAndOfficialFactoryWorks() throws Exception {
        UpdateTestSupport.FakeTransport transport = new UpdateTestSupport.FakeTransport();
        UpdateApiClient client = UpdateTestSupport.apiClient(transport, new UpdateTestSupport.MutableClock(BASE_MS));
        client.close();
        assertEquals(1, transport.closes.get());

        UpdateTestSupport.FakeTransport transport2 = new UpdateTestSupport.FakeTransport();
        UpdateApiClient official = UpdateApiClient.official(transport2, UpdateTiming.defaults(), Duration.ofSeconds(3));
        try {
            UpdateCheckResult result = official.checkLatest(UpdateTestSupport.GLOBAL, "1.21.11")
                    .get(2, TimeUnit.SECONDS);
            assertEquals(UpdateCheckResult.Kind.RELEASE, result.kind());
            assertEquals(List.of(Duration.ofSeconds(3)), transport2.timeouts);
        } finally {
            official.close();
        }
        assertEquals(1, transport2.closes.get());
    }
}
