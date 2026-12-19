package com.wairesd.batmine.batclient.core.update;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wairesd.batmine.batclient.core.update.UpdateDownloadState.Failure;
import com.wairesd.batmine.batclient.core.update.UpdateDownloadState.Status;
import com.wairesd.batmine.batclient.core.update.UpdateModels.UpdateArtifact;
import com.wairesd.batmine.batclient.core.update.UpdateTestSupport.FakeTransport;
import com.wairesd.batmine.batclient.core.update.UpdateTransport.Response;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class UpdateDownloadServiceTest {

    private static final String VERSION = "1.1.0";
    private static final String FILE = "batclient-1.1.0+mc1.21.11.jar";
    private static final byte[] DATA = "fake jar payload".getBytes(StandardCharsets.UTF_8);

    @TempDir
    Path tempDir;

    private static String sha(byte[] data) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
    }

    private static UpdateArtifact artifact(String fileName, byte[] data, String sha256) {
        return new UpdateArtifact(fileName, List.of("1.21.11"), "fabric", "0.19.2", 21,
                Map.of("fabric-api", "*"), Map.of(), data.length,
                "/api/client/download/1.1.0/" + fileName.replace("+", "%2B"), sha256);
    }

    private static UpdateArtifact validArtifact() throws Exception {
        return artifact(FILE, DATA, sha(DATA));
    }

    private static Response jarResponse(URI uri, byte[] data) {
        return new Response(200, uri, Map.of("content-type", "application/java-archive"), data);
    }

    @Test
    void successfulDownloadVerifiesAndSavesFile() throws Exception {
        FakeTransport transport = new FakeTransport();
        transport.handler = uri -> CompletableFuture.completedFuture(jarResponse(uri, DATA));
        Path downloadDir = tempDir.resolve("batclient-updates");
        UpdateDownloadService service = new UpdateDownloadService(transport, downloadDir, Runnable::run);
        List<Status> seen = new ArrayList<>();
        service.addListener(state -> seen.add(state.status()));

        UpdateArtifact artifact = validArtifact();
        assertTrue(service.start(VERSION, artifact, UpdateTestSupport.GLOBAL));

        UpdateDownloadState state = service.state();
        assertEquals(Status.DONE, state.status());
        assertEquals(VERSION, state.version());
        assertEquals(FILE, state.fileName());
        assertEquals(DATA.length, state.totalBytes());
        Path expected = downloadDir.toAbsolutePath().normalize().resolve(FILE);
        assertEquals(expected, state.file());
        assertArrayEquals(DATA, Files.readAllBytes(expected));
        assertEquals(Status.DONE, service.stateFor(VERSION).status());
        assertEquals(Status.IDLE, service.stateFor("9.9.9").status());
        assertEquals(downloadDir, service.destinationDir());

        assertEquals(List.of(Status.DOWNLOADING, Status.DONE), seen);
        assertEquals(1, transport.requests.size());
        URI expectedUri = URI.create("https://batmine.org/api/client/download/1.1.0/batclient-1.1.0%2Bmc1.21.11.jar");
        assertEquals(expectedUri, transport.requests.get(0));
        assertEquals(UpdateDownloadService.DEFAULT_TIMEOUT, transport.timeouts.get(0));

        List<String> leftovers = new ArrayList<>();
        try (var stream = Files.list(downloadDir)) {
            stream.forEach(p -> leftovers.add(p.getFileName().toString()));
        }
        assertEquals(List.of(FILE), leftovers);
        service.shutdown();
    }

    @Test
    void replacesExistingTargetAndLeavesNoPartFiles() throws Exception {
        FakeTransport transport = new FakeTransport();
        transport.handler = uri -> CompletableFuture.completedFuture(jarResponse(uri, DATA));
        Path downloadDir = tempDir.resolve("batclient-updates");
        Files.createDirectories(downloadDir);
        Files.write(downloadDir.resolve(FILE), "old".getBytes(StandardCharsets.UTF_8));
        UpdateDownloadService service = new UpdateDownloadService(transport, downloadDir, Runnable::run);

        assertTrue(service.start(VERSION, validArtifact(), UpdateTestSupport.RU));
        assertArrayEquals(DATA, Files.readAllBytes(downloadDir.resolve(FILE)));
        List<String> names = new ArrayList<>();
        try (var stream = Files.list(downloadDir)) {
            stream.forEach(p -> names.add(p.getFileName().toString()));
        }
        assertEquals(List.of(FILE), names);
        assertEquals("https://ru.batmine.org/api/client/download/1.1.0/batclient-1.1.0%2Bmc1.21.11.jar",
                transport.requests.get(0).toString());
    }

    @Test
    void checksumMismatchFailsWithoutWritingFile() throws Exception {
        FakeTransport transport = new FakeTransport();
        transport.handler = uri -> CompletableFuture.completedFuture(jarResponse(uri, DATA));
        Path downloadDir = tempDir.resolve("batclient-updates");
        UpdateDownloadService service = new UpdateDownloadService(transport, downloadDir, Runnable::run);

        UpdateArtifact artifact = artifact(FILE, DATA, sha("other payload".getBytes(StandardCharsets.UTF_8)));
        assertTrue(service.start(VERSION, artifact, UpdateTestSupport.GLOBAL));
        assertEquals(Status.FAILED, service.state().status());
        assertEquals(Failure.CHECKSUM_MISMATCH, service.state().failure());
        assertFalse(Files.exists(downloadDir.resolve(FILE)));
    }

    @Test
    void sizeMismatchFailsWithoutWritingFile() throws Exception {
        FakeTransport transport = new FakeTransport();
        transport.handler = uri -> CompletableFuture.completedFuture(jarResponse(uri, DATA));
        Path downloadDir = tempDir.resolve("batclient-updates");
        UpdateDownloadService service = new UpdateDownloadService(transport, downloadDir, Runnable::run);

        UpdateArtifact bigger = new UpdateArtifact(FILE, List.of("1.21.11"), "fabric", "0.19.2", 21,
                Map.of("fabric-api", "*"), Map.of(), DATA.length + 5L,
                "/api/client/download/1.1.0/batclient-1.1.0%2Bmc1.21.11.jar", sha(DATA));
        assertTrue(service.start(VERSION, bigger, UpdateTestSupport.GLOBAL));
        assertEquals(Status.FAILED, service.state().status());
        assertEquals(Failure.SIZE_MISMATCH, service.state().failure());
        assertFalse(Files.exists(downloadDir.resolve(FILE)));
    }

    @Test
    void httpStatusesMapToLocalizedFailures() throws Exception {
        Map<Integer, Failure> cases = Map.of(
                429, Failure.RATE_LIMITED,
                404, Failure.NOT_FOUND,
                500, Failure.SERVER_ERROR,
                503, Failure.SERVER_ERROR,
                400, Failure.INVALID_RESPONSE,
                408, Failure.TIMEOUT,
                504, Failure.TIMEOUT,
                302, Failure.REDIRECT_BLOCKED);
        for (Map.Entry<Integer, Failure> entry : cases.entrySet()) {
            FakeTransport transport = new FakeTransport();
            int code = entry.getKey();
            transport.handler = uri -> CompletableFuture.completedFuture(
                    new Response(code, uri, Map.of(), new byte[0]));
            Path downloadDir = tempDir.resolve("status-" + code);
            UpdateDownloadService service = new UpdateDownloadService(transport, downloadDir, Runnable::run);
            assertTrue(service.start(VERSION, validArtifact(), UpdateTestSupport.GLOBAL));
            assertEquals(Status.FAILED, service.state().status(), "status=" + code);
            assertEquals(entry.getValue(), service.state().failure(), "status=" + code);
            assertFalse(Files.exists(downloadDir.resolve(FILE)), "status=" + code);
        }
    }

    @Test
    void responseFromForeignEndpointIsBlocked() throws Exception {
        FakeTransport transport = new FakeTransport();
        URI evil = URI.create("https://evil.example/api/client/download/1.1.0/batclient-1.1.0%2Bmc1.21.11.jar");
        transport.handler = uri -> CompletableFuture.completedFuture(jarResponse(evil, DATA));
        UpdateDownloadService service = new UpdateDownloadService(transport, tempDir.resolve("evil"), Runnable::run);
        assertTrue(service.start(VERSION, validArtifact(), UpdateTestSupport.GLOBAL));
        assertEquals(Status.FAILED, service.state().status());
        assertEquals(Failure.REDIRECT_BLOCKED, service.state().failure());

        FakeTransport insecure = new FakeTransport();
        insecure.handler = uri -> CompletableFuture.completedFuture(jarResponse(
                URI.create(uri.toString().replace("https://", "http://")), DATA));
        UpdateDownloadService insecureService = new UpdateDownloadService(
                insecure, tempDir.resolve("insecure"), Runnable::run);
        assertTrue(insecureService.start(VERSION, validArtifact(), UpdateTestSupport.GLOBAL));
        assertEquals(Status.FAILED, insecureService.state().status());
        assertEquals(Failure.REDIRECT_BLOCKED, insecureService.state().failure());
    }

    @Test
    void transportThrowablesMapToFailures() throws Exception {
        Map<Throwable, Failure> cases = new java.util.LinkedHashMap<>();
        cases.put(new HttpTimeoutException("timeout"), Failure.TIMEOUT);
        cases.put(new IOException("connection reset"), Failure.NETWORK);
        cases.put(new CompletionException(new IOException("wrapped")), Failure.NETWORK);
        cases.put(new JdkHttpTransport.BodyTooLargeException("too big"), Failure.TOO_LARGE);
        cases.put(new CancellationException("cancelled"), Failure.CANCELLED);
        cases.put(new IllegalArgumentException("bad uri"), Failure.INVALID_RESPONSE);
        int index = 0;
        for (Map.Entry<Throwable, Failure> entry : cases.entrySet()) {
            FakeTransport transport = new FakeTransport();
            Throwable throwable = entry.getKey();
            transport.handler = uri -> CompletableFuture.failedFuture(throwable);
            UpdateDownloadService service = new UpdateDownloadService(
                    transport, tempDir.resolve("throw-" + (index++)), Runnable::run);
            assertTrue(service.start(VERSION, validArtifact(), UpdateTestSupport.GLOBAL));
            assertEquals(Status.FAILED, service.state().status(), throwable.toString());
            assertEquals(entry.getValue(), service.state().failure(), throwable.toString());
        }
    }

    @Test
    void synchronousTransportFailureAndNullFutureAreHandled() throws Exception {
        FakeTransport throwing = new FakeTransport();
        throwing.handler = uri -> {
            throw new IllegalStateException("boom");
        };
        UpdateDownloadService service = new UpdateDownloadService(throwing, tempDir.resolve("throw"), Runnable::run);
        assertTrue(service.start(VERSION, validArtifact(), UpdateTestSupport.GLOBAL));
        assertEquals(Status.FAILED, service.state().status());
        assertEquals(Failure.NETWORK, service.state().failure());

        FakeTransport nullFuture = new FakeTransport();
        nullFuture.handler = uri -> null;
        UpdateDownloadService nullService = new UpdateDownloadService(
                nullFuture, tempDir.resolve("null"), Runnable::run);
        assertTrue(nullService.start(VERSION, validArtifact(), UpdateTestSupport.GLOBAL));
        assertEquals(Status.FAILED, nullService.state().status());
        assertEquals(Failure.INVALID_RESPONSE, nullService.state().failure());
    }

    @Test
    void sameVersionInProgressIsIgnoredAndRestartAfterDoneWorks() throws Exception {
        FakeTransport transport = new FakeTransport();
        CompletableFuture<Response> pending = new CompletableFuture<>();
        transport.handler = uri -> pending;
        UpdateDownloadService service = new UpdateDownloadService(
                transport, tempDir.resolve("batclient-updates"), Runnable::run);

        UpdateArtifact artifact = validArtifact();
        assertTrue(service.start(VERSION, artifact, UpdateTestSupport.GLOBAL));
        assertEquals(Status.DOWNLOADING, service.state().status());
        assertFalse(service.start(VERSION, artifact, UpdateTestSupport.GLOBAL));
        assertEquals(1, transport.requests.size());

        pending.complete(jarResponse(transport.requests.get(0), DATA));
        assertEquals(Status.DONE, service.state().status());

        transport.handler = uri -> CompletableFuture.completedFuture(jarResponse(uri, DATA));
        assertTrue(service.start(VERSION, artifact, UpdateTestSupport.GLOBAL));
        assertEquals(Status.DONE, service.state().status());
        assertEquals(2, transport.requests.size());
    }

    @Test
    void newVersionCancelsPreviousDownloadAndIgnoresStaleCompletion() throws Exception {
        FakeTransport transport = new FakeTransport();
        CompletableFuture<Response> first = new CompletableFuture<>();
        transport.handler = uri -> first;
        UpdateDownloadService service = new UpdateDownloadService(
                transport, tempDir.resolve("batclient-updates"), Runnable::run);

        UpdateArtifact artifact = validArtifact();
        assertTrue(service.start("1.1.0", artifact, UpdateTestSupport.GLOBAL));
        UpdateArtifact second = new UpdateArtifact("batclient-1.2.0+mc1.21.11.jar", List.of("1.21.11"),
                "fabric", "0.19.2", 21, Map.of("fabric-api", "*"), Map.of(), DATA.length,
                "/api/client/download/1.1.0/batclient-1.2.0%2Bmc1.21.11.jar", sha(DATA));
        CompletableFuture<Response> secondFuture = new CompletableFuture<>();
        transport.handler = uri -> secondFuture;

        assertTrue(service.start("1.2.0", second, UpdateTestSupport.GLOBAL));
        assertTrue(first.isCancelled());
        assertEquals(Status.DOWNLOADING, service.state().status());
        assertEquals("1.2.0", service.state().version());
        assertEquals(Status.IDLE, service.stateFor("1.1.0").status());
        assertEquals(2, transport.requests.size());

        first.complete(jarResponse(transport.requests.get(0), DATA));
        assertEquals(Status.DOWNLOADING, service.state().status());
        assertEquals(Status.IDLE, service.stateFor("1.1.0").status());

        secondFuture.complete(jarResponse(transport.requests.get(1), DATA));
        assertEquals(Status.DONE, service.state().status());
        assertEquals("1.2.0", service.state().version());
        assertFalse(Files.exists(tempDir.resolve("batclient-updates").resolve(FILE)));
    }

    @Test
    void shutdownCancelsActiveDownloadClosesTransportAndIsIdempotent() throws Exception {
        FakeTransport transport = new FakeTransport();
        CompletableFuture<Response> pending = new CompletableFuture<>();
        transport.handler = uri -> pending;
        UpdateDownloadService service = new UpdateDownloadService(
                transport, tempDir.resolve("batclient-updates"), Runnable::run);

        assertTrue(service.start(VERSION, validArtifact(), UpdateTestSupport.GLOBAL));
        service.shutdown();
        assertTrue(pending.isCancelled());
        assertEquals(1, transport.closes.get());
        assertFalse(service.start(VERSION, validArtifact(), UpdateTestSupport.GLOBAL));

        service.shutdown();
        assertEquals(1, transport.closes.get());
    }

    @Test
    void invalidInputsAreRejectedWithoutTransportRequests() throws Exception {
        FakeTransport transport = new FakeTransport();
        UpdateDownloadService service = new UpdateDownloadService(
                transport, tempDir.resolve("batclient-updates"), Runnable::run);

        UpdateArtifact valid = validArtifact();
        UpdateArtifact badName = artifact("../evil.jar", DATA, sha(DATA));
        UpdateArtifact badUrl = new UpdateArtifact(FILE, List.of("1.21.11"), "fabric", "0.19.2", 21,
                Map.of("fabric-api", "*"), Map.of(), DATA.length, "/api/other/download/1.1.0/a.jar", sha(DATA));

        assertFalse(service.start(VERSION, valid, "https://evil.example"));
        assertFalse(service.start(VERSION, valid, "http://batmine.org"));
        assertFalse(service.start(null, valid, UpdateTestSupport.GLOBAL));
        assertFalse(service.start("  ", valid, UpdateTestSupport.GLOBAL));
        assertFalse(service.start(VERSION, null, UpdateTestSupport.GLOBAL));
        assertFalse(service.start(VERSION, badName, UpdateTestSupport.GLOBAL));
        assertFalse(service.start(VERSION, badUrl, UpdateTestSupport.GLOBAL));
        assertTrue(transport.requests.isEmpty());
        assertEquals(Status.IDLE, service.state().status());
    }

    @Test
    void cannotWriteToDestinationReportsIoError() throws Exception {
        FakeTransport transport = new FakeTransport();
        transport.handler = uri -> CompletableFuture.completedFuture(jarResponse(uri, DATA));
        Path blocked = tempDir.resolve("blocked");
        Files.write(blocked, "file-not-dir".getBytes(StandardCharsets.UTF_8));
        UpdateDownloadService service = new UpdateDownloadService(transport, blocked, Runnable::run);

        assertTrue(service.start(VERSION, validArtifact(), UpdateTestSupport.GLOBAL));
        assertEquals(Status.FAILED, service.state().status());
        assertEquals(Failure.IO_ERROR, service.state().failure());
        assertNotNull(service.stateFor(VERSION).failure());
    }
}
