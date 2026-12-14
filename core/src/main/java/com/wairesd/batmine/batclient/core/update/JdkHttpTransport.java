package com.wairesd.batmine.batclient.core.update;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;

/**
 * JDK {@link HttpClient} с запретом редиректов, ограничением времени и размера
 * тела. Тело читается через собственный подписчик и обрывается при превышении
 * лимита, чтобы вредоносный сервер не мог занять память.
 */
public final class JdkHttpTransport implements UpdateTransport {

    private static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(5);

    private final HttpClient client;
    private final int maxBodyBytes;
    private final boolean allowInsecureForTests;

    public JdkHttpTransport() {
        this(DEFAULT_CONNECT_TIMEOUT, UpdateJsonParser.MAX_BODY_BYTES, false);
    }

    /** Конструктор для локальных тестов: разрешает http только на loopback. */
    JdkHttpTransport(Duration connectTimeout, int maxBodyBytes, boolean allowInsecureForTests) {
        this.client = HttpClient.newBuilder()
                .connectTimeout(connectTimeout)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        this.maxBodyBytes = Math.max(1, maxBodyBytes);
        this.allowInsecureForTests = allowInsecureForTests;
    }

    @Override
    public CompletableFuture<Response> get(URI uri, Duration timeout) {
        if (uri == null) return CompletableFuture.failedFuture(new IllegalArgumentException("URI не задан"));
        boolean https = "https".equalsIgnoreCase(uri.getScheme());
        if (!https) {
            boolean localTest = allowInsecureForTests
                    && "http".equalsIgnoreCase(uri.getScheme())
                    && ("127.0.0.1".equals(uri.getHost()) || "localhost".equalsIgnoreCase(uri.getHost()));
            if (!localTest) {
                return CompletableFuture.failedFuture(new IllegalArgumentException("Разрешён только HTTPS"));
            }
        }
        HttpRequest request;
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                    .GET()
                    .timeout(timeout == null ? Duration.ofSeconds(8) : timeout)
                    .header("Accept", "application/json")
                    .header("User-Agent", "BatClient-UpdateChecker");
            request = builder.build();
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
        try {
            CompletableFuture<HttpResponse<byte[]>> raw =
                    client.sendAsync(request, info -> new BoundedBodySubscriber(maxBodyBytes));
            return raw.thenApply(resp -> {
                Map<String, String> headers = new LinkedHashMap<>();
                for (Map.Entry<String, List<String>> entry : resp.headers().map().entrySet()) {
                    if (entry.getKey() == null || entry.getValue() == null || entry.getValue().isEmpty()) continue;
                    headers.put(entry.getKey().toLowerCase(Locale.ROOT), entry.getValue().get(0));
                }
                return new Response(resp.statusCode(), resp.uri(), headers, resp.body());
            });
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    @Override
    public void close() {
        client.close();
    }

    /** Тело ответа превысило лимит; запрос отменяется. */
    public static final class BodyTooLargeException extends IOException {
        public BodyTooLargeException(String message) {
            super(message);
        }
    }

    /** Подписчик, копящий байты до лимита и отменяющий поток при превышении. */
    private static final class BoundedBodySubscriber implements HttpResponse.BodySubscriber<byte[]> {
        private final int limit;
        private final CompletableFuture<byte[]> result = new CompletableFuture<>();
        private final List<ByteBuffer> buffers = new ArrayList<>();
        private Flow.Subscription subscription;
        private int total;

        BoundedBodySubscriber(int limit) {
            this.limit = limit;
        }

        @Override
        public CompletionStage<byte[]> getBody() {
            return result;
        }

        @Override
        public void onSubscribe(Flow.Subscription subscription) {
            if (this.subscription != null) {
                subscription.cancel();
                return;
            }
            this.subscription = subscription;
            subscription.request(Long.MAX_VALUE);
        }

        @Override
        public void onNext(List<ByteBuffer> items) {
            if (result.isDone()) return;
            for (ByteBuffer item : items) {
                int size = item.remaining();
                if (total + size > limit) {
                    if (subscription != null) subscription.cancel();
                    result.completeExceptionally(new BodyTooLargeException("Ответ превысил лимит " + limit + " байт"));
                    buffers.clear();
                    return;
                }
                ByteBuffer copy = ByteBuffer.allocate(size);
                copy.put(item);
                copy.flip();
                buffers.add(copy);
                total += size;
            }
        }

        @Override
        public void onError(Throwable throwable) {
            result.completeExceptionally(throwable);
        }

        @Override
        public void onComplete() {
            if (result.isDone()) return;
            byte[] all = new byte[total];
            int offset = 0;
            for (ByteBuffer buffer : buffers) {
                int len = buffer.remaining();
                buffer.get(all, offset, len);
                offset += len;
            }
            buffers.clear();
            result.complete(all);
        }
    }
}
