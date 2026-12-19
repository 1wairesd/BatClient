package com.wairesd.batmine.batclient.core.update;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.wairesd.batmine.batclient.core.update.UpdateModels.UpdateArtifact;
import com.wairesd.batmine.batclient.core.update.UpdateModels.UpdateEnvironment;
import com.wairesd.batmine.batclient.core.update.UpdateModels.UpdateRelease;
import com.wairesd.batmine.batclient.core.update.UpdateTransport.Response;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

/** Общие фикстуры тестов пакета update; производственные запросы не выполняются. */
final class UpdateTestSupport {

    static final String GLOBAL = UpdateMirror.GLOBAL_ORIGIN;
    static final String RU = UpdateMirror.RU_ORIGIN;
    static final String SHA256 = "5c606049af82c22074bc366158efe525cba3c91786e720a036db3c3ea1c1ddc7";
    static final URI BASE_URI = URI.create(GLOBAL + "/api/client/latest?minecraft=1.21.11&channel=stable");

    private UpdateTestSupport() {}

    static UpdateArtifact artifact(String fileName, String minecraft, String minLoader, int java, Map<String, String> deps) {
        return new UpdateArtifact(fileName, List.of(minecraft), "fabric", minLoader, java,
                deps, Map.of("fabric-api", "0.141.3+1.21.11"), 337082L,
                "/api/client/download/1.0.1/" + fileName.replace("+", "%2B"), SHA256);
    }

    static UpdateArtifact defaultArtifact() {
        return artifact("batclient-1.0.1+mc1.21.11.jar", "1.21.11", "0.19.2", 21, Map.of("fabric-api", "*"));
    }

    static UpdateRelease release(String version, String channel, UpdateArtifact... artifacts) {
        List<UpdateArtifact> list = artifacts.length == 0 ? List.of(defaultArtifact()) : List.of(artifacts);
        return new UpdateRelease(version, "BatClient v" + version, "Изменения " + version,
                Instant.parse("2026-12-11T17:49:53Z"), channel, list);
    }

    static UpdateRelease release(String version) {
        return release(version, "stable", defaultArtifact());
    }

    static UpdateEnvironment env(String installedVersion) {
        Map<String, String> mods = new LinkedHashMap<>();
        mods.put("minecraft", "1.21.11");
        mods.put("fabricloader", "0.19.2");
        mods.put("fabric-api", "0.141.3+1.21.11");
        mods.put("fabric", "0.19.2");
        return new UpdateEnvironment(installedVersion, "1.21.11", "0.19.2", 21, mods);
    }

    static JsonObject artifactJson(String version) {
        JsonObject a = new JsonObject();
        a.addProperty("fileName", "batclient-" + version + "+mc1.21.11.jar");
        JsonArray mcs = new JsonArray();
        mcs.add("1.21.11");
        a.add("minecraftVersions", mcs);
        a.addProperty("loader", "fabric");
        a.addProperty("minimumLoaderVersion", "0.19.2");
        a.addProperty("javaMajor", 21);
        JsonObject deps = new JsonObject();
        deps.addProperty("fabric-api", "*");
        a.add("dependencies", deps);
        JsonObject buildDeps = new JsonObject();
        buildDeps.addProperty("fabric-api", "0.141.3+1.21.11");
        a.add("buildDependencyVersions", buildDeps);
        a.add("testedDependencyVersions", new JsonObject());
        a.addProperty("size", 337082);
        a.addProperty("sha256", "5c606049af82c22074bc366158efe525cba3c91786e720a036db3c3ea1c1ddc7");
        a.addProperty("downloadUrl", "/api/client/download/" + version
                + "/batclient-" + version + "%2Bmc1.21.11.jar");
        return a;
    }

    static JsonObject releaseJson(String version) {
        JsonObject r = new JsonObject();
        r.addProperty("version", version);
        r.addProperty("title", "BatClient v" + version);
        r.addProperty("changelog", "Новая версия " + version);
        r.addProperty("publishedAt", "2026-12-11T17:49:53.000Z");
        r.addProperty("channel", "stable");
        JsonArray artifacts = new JsonArray();
        artifacts.add(artifactJson(version));
        r.add("artifacts", artifacts);
        JsonObject links = new JsonObject();
        links.addProperty("release", "https://github.com/example/release");
        links.addProperty("source", "https://github.com/example/source");
        r.add("links", links);
        return r;
    }

    static String latestBody(String version) {
        JsonObject root = new JsonObject();
        root.addProperty("success", true);
        JsonObject data = new JsonObject();
        data.add("release", releaseJson(version));
        root.add("data", data);
        return new Gson().toJson(root);
    }

    static String errorBody(String code, String message) {
        JsonObject root = new JsonObject();
        root.addProperty("success", false);
        root.addProperty("error", message);
        root.addProperty("code", code);
        return new Gson().toJson(root);
    }

    static Response ok(URI uri, String body) {
        return new Response(200, uri, Map.of("content-type", "application/json"),
                body.getBytes(StandardCharsets.UTF_8));
    }

    static Response status(URI uri, int status, String body, Map<String, String> headers) {
        return new Response(status, uri, headers, body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8));
    }

    static Response releaseResponse(URI uri, String version) {
        return ok(uri, latestBody(version));
    }

    static final class MutableClock extends Clock {
        private volatile long millis;

        MutableClock(long initialMillis) {
            this.millis = initialMillis;
        }

        void advance(long deltaMs) {
            millis += deltaMs;
        }

        void set(long newMillis) {
            millis = newMillis;
        }

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public long millis() { return millis; }
        @Override public Instant instant() { return Instant.ofEpochMilli(millis); }
    }

    static final class FakeTransport implements UpdateTransport {
        final List<URI> requests = new CopyOnWriteArrayList<>();
        final List<Duration> timeouts = new CopyOnWriteArrayList<>();
        final AtomicInteger closes = new AtomicInteger();
        volatile Function<URI, CompletableFuture<Response>> handler =
                uri -> CompletableFuture.completedFuture(ok(uri, latestBody("1.1.0")));

        @Override
        public CompletableFuture<Response> get(URI uri, Duration timeout) {
            requests.add(uri);
            timeouts.add(timeout);
            try {
                return handler.apply(uri);
            } catch (RuntimeException e) {
                return CompletableFuture.failedFuture(e);
            }
        }

        @Override
        public void close() {
            closes.incrementAndGet();
        }

        List<String> hosts() {
            List<String> out = new ArrayList<>();
            for (URI uri : requests) out.add(uri.getScheme() + "://" + uri.getHost());
            return out;
        }
    }

    static UpdateApiClient apiClient(UpdateTransport transport, Clock clock) {
        return new UpdateApiClient(transport, UpdateMirror.OFFICIAL_ORIGINS, Duration.ofSeconds(4),
                clock, UpdateJsonParser.MAX_BODY_BYTES, 60_000L, 86_400_000L);
    }
}
