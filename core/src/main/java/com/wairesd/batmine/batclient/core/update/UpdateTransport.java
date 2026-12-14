package com.wairesd.batmine.batclient.core.update;

import java.net.URI;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** Транспорт HTTP для проверки обновлений; подменяется в тестах. */
public interface UpdateTransport extends AutoCloseable {

    CompletableFuture<Response> get(URI uri, Duration timeout);

    @Override
    default void close() {}

    /** Ограниченный ответ: статус, фактический URI и заголовки (имена в нижнем регистре). */
    record Response(int statusCode, URI finalUri, Map<String, String> headers, byte[] body) {
        public Response {
            if (headers == null || headers.isEmpty()) {
                headers = Map.of();
            } else {
                Map<String, String> normalized = new LinkedHashMap<>();
                for (Map.Entry<String, String> entry : headers.entrySet()) {
                    if (entry.getKey() == null || entry.getValue() == null) continue;
                    normalized.put(entry.getKey().toLowerCase(Locale.ROOT), entry.getValue());
                }
                headers = Map.copyOf(normalized);
            }
            body = body == null ? new byte[0] : body;
        }

        public String header(String name) {
            if (name == null) return null;
            return headers.get(name.toLowerCase(Locale.ROOT));
        }
    }
}
