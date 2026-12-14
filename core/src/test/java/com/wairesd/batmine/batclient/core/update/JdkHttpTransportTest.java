package com.wairesd.batmine.batclient.core.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import com.wairesd.batmine.batclient.core.update.UpdateTransport.Response;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class JdkHttpTransportTest {

    private HttpServer server;
    private ExecutorService executor;

    @AfterEach
    void tearDown() {
        if (server != null) server.stop(0);
        if (executor != null) executor.shutdownNow();
    }

    private int start(HttpHandler handler) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        executor = Executors.newCachedThreadPool(runnable -> {
            Thread thread = new Thread(runnable, "batclient-http-test");
            thread.setDaemon(true);
            return thread;
        });
        server.setExecutor(executor);
        server.createContext("/", handler);
        server.start();
        return server.getAddress().getPort();
    }

    private static void respond(HttpExchange exchange, int status, String body, String contentType)
            throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        if (contentType != null) exchange.getResponseHeaders().add("Content-Type", contentType);
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length > 0) {
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        }
        exchange.close();
    }

    private static boolean chainContains(Throwable error, Class<? extends Throwable> type) {
        Throwable cursor = error;
        int depth = 0;
        while (cursor != null && depth++ < 10) {
            if (type.isInstance(cursor)) return true;
            cursor = cursor.getCause();
        }
        return false;
    }

    @Test
    void returnsStatusHeadersBodyAndFinalUriOverLocalHttpForTests() throws Exception {
        AtomicReference<String> method = new AtomicReference<>();
        AtomicReference<String> path = new AtomicReference<>();
        AtomicReference<String> query = new AtomicReference<>();
        AtomicReference<String> accept = new AtomicReference<>();
        AtomicReference<String> userAgent = new AtomicReference<>();
        int port = start(exchange -> {
            method.set(exchange.getRequestMethod());
            path.set(exchange.getRequestURI().getPath());
            query.set(exchange.getRequestURI().getQuery());
            accept.set(exchange.getRequestHeaders().getFirst("Accept"));
            userAgent.set(exchange.getRequestHeaders().getFirst("User-Agent"));
            exchange.getResponseHeaders().add("X-Test", "Value");
            respond(exchange, 200, "{\"ok\":true}", "application/json");
        });
        try (JdkHttpTransport transport = new JdkHttpTransport(Duration.ofSeconds(2), 1024, true)) {
            URI uri = URI.create("http://127.0.0.1:" + port + "/api/client/latest?minecraft=1.21.11&channel=stable");
            Response response = transport.get(uri, Duration.ofSeconds(2)).get(3, TimeUnit.SECONDS);
            assertEquals(200, response.statusCode());
            assertEquals(uri, response.finalUri());
            assertEquals("{\"ok\":true}", new String(response.body(), StandardCharsets.UTF_8));
            assertEquals("Value", response.header("X-Test"));
            assertEquals("Value", response.header("x-test"));
            assertEquals("application/json", response.header("content-type"));
            assertEquals("GET", method.get());
            assertEquals("/api/client/latest", path.get());
            assertEquals("minecraft=1.21.11&channel=stable", query.get());
            assertEquals("application/json", accept.get());
            assertEquals("BatClient-UpdateChecker", userAgent.get());
        }
    }

    private final AtomicReference<Integer> portHolder = new AtomicReference<>(0);

    @Test
    void doesNotFollowRedirects() throws Exception {
        List<String> paths = new CopyOnWriteArrayList<>();
        int port = start(exchange -> {
            paths.add(exchange.getRequestURI().getPath());
            if ("/redirect".equals(exchange.getRequestURI().getPath())) {
                exchange.getResponseHeaders().add("Location", "http://127.0.0.1:" + portHolder.get() + "/ok");
                exchange.sendResponseHeaders(302, -1);
                exchange.close();
            } else {
                respond(exchange, 200, "ok", "text/plain");
            }
        });
        portHolder.set(port);
        try (JdkHttpTransport transport = new JdkHttpTransport(Duration.ofSeconds(2), 1024, true)) {
            Response response = transport.get(URI.create("http://127.0.0.1:" + port + "/redirect"),
                    Duration.ofSeconds(2)).get(3, TimeUnit.SECONDS);
            assertEquals(302, response.statusCode());
            assertEquals("/redirect", response.finalUri().getPath());
            assertEquals(List.of("/redirect"), paths);
            assertEquals(0, response.body().length);
        }
    }

    @Test
    void abortsOversizedResponseBody() throws Exception {
        int port = start(exchange -> {
            try {
                respond(exchange, 200, "x".repeat(4096), "application/json");
            } catch (IOException ignored) {
            }
        });
        try (JdkHttpTransport transport = new JdkHttpTransport(Duration.ofSeconds(2), 64, true)) {
            CompletableFuture<Response> future = transport.get(
                    URI.create("http://127.0.0.1:" + port + "/large"), Duration.ofSeconds(2));
            ExecutionException error = assertThrows(ExecutionException.class,
                    () -> future.get(3, TimeUnit.SECONDS));
            assertTrue(chainContains(error, JdkHttpTransport.BodyTooLargeException.class),
                    "cause chain: " + error);
        }
    }

    @Test
    void timesOutSlowServer() throws Exception {
        int port = start(exchange -> {
            try {
                Thread.sleep(1500);
                respond(exchange, 200, "late", "text/plain");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (IOException ignored) {
            }
        });
        try (JdkHttpTransport transport = new JdkHttpTransport(Duration.ofSeconds(2), 1024, true)) {
            CompletableFuture<Response> future = transport.get(
                    URI.create("http://127.0.0.1:" + port + "/slow"), Duration.ofMillis(150));
            ExecutionException error = assertThrows(ExecutionException.class,
                    () -> future.get(3, TimeUnit.SECONDS));
            assertTrue(chainContains(error, HttpTimeoutException.class), "cause chain: " + error);
        }
    }

    @Test
    void rejectsPlainHttpAndInvalidUrisOutsideTestMode() throws Exception {
        try (JdkHttpTransport production = new JdkHttpTransport()) {
            ExecutionException httpError = assertThrows(ExecutionException.class,
                    () -> production.get(URI.create("http://127.0.0.1:1/api"), Duration.ofSeconds(1))
                            .get(1, TimeUnit.SECONDS));
            assertTrue(chainContains(httpError, IllegalArgumentException.class));

            ExecutionException ftpError = assertThrows(ExecutionException.class,
                    () -> production.get(URI.create("ftp://batmine.org/x"), Duration.ofSeconds(1))
                            .get(1, TimeUnit.SECONDS));
            assertTrue(chainContains(ftpError, IllegalArgumentException.class));

            ExecutionException nullError = assertThrows(ExecutionException.class,
                    () -> production.get(null, Duration.ofSeconds(1)).get(1, TimeUnit.SECONDS));
            assertTrue(chainContains(nullError, IllegalArgumentException.class));
        }
        try (JdkHttpTransport strictLocal = new JdkHttpTransport(Duration.ofSeconds(1), 128, false)) {
            ExecutionException localError = assertThrows(ExecutionException.class,
                    () -> strictLocal.get(URI.create("http://127.0.0.1:1/api"), Duration.ofSeconds(1))
                            .get(1, TimeUnit.SECONDS));
            assertTrue(chainContains(localError, IllegalArgumentException.class));
        }
        try (JdkHttpTransport insecure = new JdkHttpTransport(Duration.ofSeconds(1), 128, true)) {
            ExecutionException remoteError = assertThrows(ExecutionException.class,
                    () -> insecure.get(URI.create("http://example.invalid/api"), Duration.ofSeconds(1))
                            .get(1, TimeUnit.SECONDS));
            assertTrue(chainContains(remoteError, IllegalArgumentException.class));
        }
    }

    @Test
    void closeIsSafeAndCancellationWorks() throws Exception {
        int port = start(exchange -> {
            try {
                Thread.sleep(1000);
                respond(exchange, 200, "late", "text/plain");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (IOException ignored) {
            }
        });
        JdkHttpTransport transport = new JdkHttpTransport(Duration.ofSeconds(2), 1024, true);
        CompletableFuture<Response> future = transport.get(
                URI.create("http://127.0.0.1:" + port + "/cancel"), Duration.ofSeconds(2));
        assertTrue(future.cancel(true));
        transport.close();
        transport.close();
    }
}
