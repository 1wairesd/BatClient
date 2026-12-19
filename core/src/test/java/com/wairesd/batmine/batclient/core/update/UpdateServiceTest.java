package com.wairesd.batmine.batclient.core.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wairesd.batmine.batclient.core.update.UpdateModels.UpdateEnvironment;
import com.wairesd.batmine.batclient.core.update.UpdateTransport.Response;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class UpdateServiceTest {

    private static final long HOUR = 3_600_000L;
    private static final long DAY = 24L * HOUR;
    private static final UpdateTiming MANUAL_ONLY =
            new UpdateTiming(DAY, DAY, 0L, 0L, DAY, 60_000L, DAY);
    private static final UpdateTiming FAST_AUTO =
            new UpdateTiming(10L, 60_000L, 0L, 0L, DAY, 60_000L, DAY);

    @TempDir
    Path tempDir;

    private static final class RecordingExecutor implements Executor {
        final Queue<Runnable> tasks = new ConcurrentLinkedQueue<>();
        volatile String lastRunThread;

        @Override
        public void execute(Runnable command) {
            tasks.add(command);
        }

        int drain() {
            int count = 0;
            Runnable runnable;
            while ((runnable = tasks.poll()) != null) {
                lastRunThread = Thread.currentThread().getName();
                runnable.run();
                count++;
            }
            return count;
        }
    }

    private final class Harness implements AutoCloseable {
        final UpdateTestSupport.FakeTransport transport = new UpdateTestSupport.FakeTransport();
        final UpdateTestSupport.MutableClock clock = new UpdateTestSupport.MutableClock(1_000_000L);
        final RecordingExecutor main = new RecordingExecutor();
        final UpdateStore store;
        final UpdateApiClient api;
        final ScheduledExecutorService scheduler;
        final UpdateService service;
        final List<UpdateSnapshot> events = new CopyOnWriteArrayList<>();
        volatile UpdatePreferences prefs;
        volatile UpdateEnvironment env;
        volatile boolean environmentThrows;

        Harness(Path statePath, UpdateTiming timing, UpdatePreferences prefs) {
            this(statePath, timing, prefs, UpdateTestSupport.env("1.0.1"), null);
        }

        Harness(Path statePath, UpdateTiming timing, UpdatePreferences prefs, UpdateEnvironment env) {
            this(statePath, timing, prefs, env, null);
        }

        Harness(Path statePath, UpdateTiming timing, UpdatePreferences prefs, UpdateEnvironment env,
                ScheduledExecutorService sharedScheduler) {
            this.prefs = prefs;
            this.env = env;
            this.store = new UpdateStore(statePath);
            this.api = UpdateTestSupport.apiClient(transport, clock);
            this.scheduler = sharedScheduler == null ? UpdateService.newScheduler() : sharedScheduler;
            this.service = new UpdateService(() -> this.prefs, () -> {
                if (environmentThrows) throw new IllegalStateException("env failed");
                return this.env;
            }, api, store, clock, timing, main, scheduler);
            this.service.addListener(events::add);
        }

        int drain() {
            return main.drain();
        }

        @Override
        public void close() {
            service.shutdown();
        }
    }

    private static void await(String what, BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) fail("Не дождались состояния: " + what);
            Thread.sleep(5);
        }
    }

    private static String latestBodyWith(String version, String channel, String minecraft) {
        JsonObject root = JsonParser.parseString(UpdateTestSupport.latestBody(version)).getAsJsonObject();
        JsonObject release = root.getAsJsonObject("data").getAsJsonObject("release");
        if (channel != null) release.addProperty("channel", channel);
        if (minecraft != null) {
            JsonArray mcs = new JsonArray();
            mcs.add(minecraft);
            release.getAsJsonArray("artifacts").get(0).getAsJsonObject().add("minecraftVersions", mcs);
        }
        return root.toString();
    }

    private static UpdateEnvironment envWithInstalled(String installed, String minecraft) {
        Map<String, String> mods = new LinkedHashMap<>();
        mods.put("minecraft", minecraft);
        mods.put("fabricloader", "0.19.2");
        mods.put("fabric-api", "0.141.3+" + minecraft);
        return new UpdateEnvironment(installed, minecraft, "0.19.2", 21, mods);
    }

    @Test
    void autoDisabledSendsNoRequestsButManualCheckStillWorks() throws Exception {
        try (Harness h = new Harness(tempDir.resolve("disabled.json"), FAST_AUTO,
                new UpdatePreferences(false, true, UpdateMirror.AUTO))) {
            h.service.start();
            h.drain();
            UpdateSnapshot initial = h.service.snapshot();
            assertEquals(UpdateStatus.AUTO_CHECK_DISABLED, initial.status());
            assertFalse(initial.manual());
            assertFalse(initial.hasAvailableUpdate());
            Thread.sleep(80);
            assertTrue(h.transport.requests.isEmpty());
            assertFalse(h.events.isEmpty());
            assertEquals(UpdateStatus.AUTO_CHECK_DISABLED, h.events.get(h.events.size() - 1).status());

            assertTrue(h.service.checkNow());
            assertEquals(UpdateStatus.UPDATE_AVAILABLE, h.service.snapshot().status());
            assertTrue(h.service.snapshot().manual());
            assertEquals(List.of("https://batmine.org"), h.transport.hosts());
            Thread.sleep(80);
            assertEquals(1, h.transport.requests.size());

            h.service.start();
            assertEquals(1, h.transport.requests.size());
        }
    }

    @Test
    void autoCheckAfterStartFindsUpdateAndPersistsSource() throws Exception {
        Path state = tempDir.resolve("auto.json");
        try (Harness h = new Harness(state, FAST_AUTO, UpdatePreferences.defaults())) {
            h.service.start();
            await("авто-проверка нашла обновление",
                    () -> h.service.snapshot().status() == UpdateStatus.UPDATE_AVAILABLE);
            await("событие авто-проверки доставлено", () -> {
                h.drain();
                return !h.events.isEmpty();
            });

            UpdateSnapshot snapshot = h.service.snapshot();
            assertFalse(snapshot.manual());
            assertEquals(UpdateTestSupport.GLOBAL, snapshot.origin());
            assertEquals("1.1.0", snapshot.release().version());
            assertNotNull(snapshot.artifact());
            assertEquals(List.of("1.21.11"), snapshot.artifact().minecraftVersions());
            assertEquals(h.clock.millis(), snapshot.checkedAtMs());
            assertEquals(h.clock.millis(), snapshot.lastSuccessfulCheckMs());
            assertEquals(UpdateFailure.NONE, snapshot.failure());
            assertEquals(List.of("https://batmine.org"), h.transport.hosts());

            UpdatePersistentState persisted = h.store.load();
            assertEquals("GLOBAL", persisted.rememberedMirror());
            assertEquals(h.clock.millis(), persisted.lastSuccessfulCheckMs());

            assertEquals(UpdateStatus.UPDATE_AVAILABLE, h.events.get(h.events.size() - 1).status());
            Thread.sleep(150);
            assertEquals(1, h.transport.requests.size());
            assertEquals(UpdateStatus.UPDATE_AVAILABLE, h.service.snapshot().status());
        }
    }

    @Test
    void autoCheckRepeatsOnConfiguredIntervalAndNotPerTick() throws Exception {
        UpdateTiming repeating = new UpdateTiming(10L, 70L, 0L, 0L, DAY, 60_000L, DAY);
        try (Harness h = new Harness(tempDir.resolve("repeat.json"), repeating, UpdatePreferences.defaults())) {
            h.service.start();
            await("повторная авто-проверка",
                    () -> h.transport.requests.size() >= 2
                            && h.service.snapshot().status() == UpdateStatus.UPDATE_AVAILABLE);
            assertTrue(h.transport.requests.size() >= 2);
            assertEquals(List.of("https://batmine.org"), h.transport.hosts().stream().distinct().toList());
        }
    }

    @Test
    void manualCheckIsSingleFlightAndHonorsCooldown() throws Exception {
        UpdateTiming timing = new UpdateTiming(DAY, DAY, 0L, 5_000L, DAY, 60_000L, DAY);
        try (Harness h = new Harness(tempDir.resolve("cooldown.json"), timing, UpdatePreferences.defaults())) {
            CompletableFuture<Response> pending = new CompletableFuture<>();
            h.transport.handler = uri -> pending;

            assertTrue(h.service.checkNow());
            UpdateSnapshot checking = h.service.snapshot();
            assertEquals(UpdateStatus.CHECKING, checking.status());
            assertTrue(checking.manual());
            assertNull(checking.release());
            assertFalse(checking.hasAvailableUpdate());
            assertFalse(h.service.checkNow());
            assertEquals(1, h.transport.requests.size());

            pending.complete(UpdateTestSupport.ok(h.transport.requests.get(0),
                    UpdateTestSupport.latestBody("1.1.0")));
            await("результат ручной проверки",
                    () -> h.service.snapshot().status() == UpdateStatus.UPDATE_AVAILABLE);
            assertTrue(h.service.snapshot().manual());

            assertFalse(h.service.checkNow());
            assertEquals(1, h.transport.requests.size());
            h.clock.advance(4_999L);
            assertFalse(h.service.checkNow());
            h.clock.advance(1L);
            assertTrue(h.service.checkNow());
            assertEquals(2, h.transport.requests.size());
            assertTrue(h.service.snapshot().manual());
            assertEquals(UpdateStatus.UPDATE_AVAILABLE, h.service.snapshot().status());
        }
    }

    @Test
    void autoFallbackTriesRuAndRemembersMirrorAcrossRestart() throws Exception {
        Path state = tempDir.resolve("fallback.json");
        try (Harness h = new Harness(state, MANUAL_ONLY, UpdatePreferences.defaults())) {
            h.transport.handler = uri -> {
                if ("batmine.org".equals(uri.getHost())) {
                    return CompletableFuture.failedFuture(new IOException("сеть недоступна"));
                }
                return CompletableFuture.completedFuture(
                        UpdateTestSupport.ok(uri, UpdateTestSupport.latestBody("1.2.0")));
            };
            assertTrue(h.service.checkNow());
            await("fallback на RU",
                    () -> h.service.snapshot().status() == UpdateStatus.UPDATE_AVAILABLE);

            UpdateSnapshot snapshot = h.service.snapshot();
            assertEquals(List.of("https://batmine.org", "https://ru.batmine.org"), h.transport.hosts());
            assertEquals(UpdateTestSupport.RU, snapshot.origin());
            assertEquals("1.2.0", snapshot.release().version());
            assertTrue(snapshot.manual());
            assertEquals(UpdateFailure.NONE, snapshot.failure());
            assertEquals(h.clock.millis(), snapshot.lastSuccessfulCheckMs());
            assertEquals("RU", h.store.load().rememberedMirror());
            assertEquals(h.clock.millis(), h.store.load().lastSuccessfulCheckMs());
            h.drain();
            assertEquals(UpdateStatus.UPDATE_AVAILABLE, h.events.get(h.events.size() - 1).status());
        }

        try (Harness h2 = new Harness(state, MANUAL_ONLY, UpdatePreferences.defaults())) {
            assertEquals(h2.store.load().lastSuccessfulCheckMs(), h2.service.snapshot().lastSuccessfulCheckMs());
            h2.transport.handler = uri -> CompletableFuture.completedFuture(
                    UpdateTestSupport.ok(uri, UpdateTestSupport.latestBody("1.2.0")));
            assertTrue(h2.service.checkNow());
            await("повторный запрос сразу на RU",
                    () -> h2.service.snapshot().status() == UpdateStatus.UPDATE_AVAILABLE);
            assertEquals(List.of("https://ru.batmine.org"), h2.transport.hosts());
            assertEquals(UpdateTestSupport.RU, h2.service.snapshot().origin());
            assertEquals(1, h2.transport.requests.size());
        }
    }

    @Test
    void businessNoCompatibleReleaseDoesNotTriggerFallbackOrError() throws Exception {
        try (Harness h = new Harness(tempDir.resolve("nocompat.json"), MANUAL_ONLY, UpdatePreferences.defaults())) {
            h.transport.handler = uri -> {
                if ("ru.batmine.org".equals(uri.getHost())) {
                    return CompletableFuture.completedFuture(
                            UpdateTestSupport.ok(uri, UpdateTestSupport.latestBody("1.5.0")));
                }
                return CompletableFuture.completedFuture(UpdateTestSupport.status(uri, 404,
                        UpdateTestSupport.errorBody("ERR_1309_CLIENT_NO_COMPATIBLE_RELEASE", "нет сборки"), Map.of()));
            };
            assertTrue(h.service.checkNow());
            await("NO_COMPATIBLE_RELEASE", () -> h.service.snapshot().status() == UpdateStatus.NO_COMPATIBLE_RELEASE);

            UpdateSnapshot snapshot = h.service.snapshot();
            assertEquals(List.of("https://batmine.org"), h.transport.hosts());
            assertEquals(UpdateTestSupport.GLOBAL, snapshot.origin());
            assertEquals("ERR_1309_CLIENT_NO_COMPATIBLE_RELEASE", snapshot.errorCode());
            assertEquals(UpdateFailure.NONE, snapshot.failure());
            assertTrue(snapshot.manual());
            assertNull(snapshot.release());
            assertNull(snapshot.artifact());
            assertFalse(snapshot.hasAvailableUpdate());
            assertEquals(h.clock.millis(), snapshot.checkedAtMs());
            assertEquals(h.clock.millis(), snapshot.lastSuccessfulCheckMs());

            UpdatePersistentState persisted = h.store.load();
            assertEquals("GLOBAL", persisted.rememberedMirror());
            assertEquals(h.clock.millis(), persisted.lastSuccessfulCheckMs());

            assertNull(h.service.claimPendingNotification());
            assertFalse(h.service.isNotificationActive("1.1.0"));
            h.drain();
            assertEquals(UpdateStatus.NO_COMPATIBLE_RELEASE, h.events.get(h.events.size() - 1).status());
        }
    }

    @Test
    void manualMirrorModesNeverSwitchSilently() throws Exception {
        try (Harness h = new Harness(tempDir.resolve("manual-mirror.json"), MANUAL_ONLY,
                new UpdatePreferences(true, true, UpdateMirror.GLOBAL))) {
            h.transport.handler = uri -> CompletableFuture.failedFuture(new IOException("down"));
            assertTrue(h.service.checkNow());
            await("ошибка на GLOBAL", () -> h.service.snapshot().status() == UpdateStatus.SERVICE_UNAVAILABLE);
            assertEquals(List.of("https://batmine.org"), h.transport.hosts());
            UpdateSnapshot failed = h.service.snapshot();
            assertTrue(failed.manual());
            assertEquals(UpdateFailure.NETWORK, failed.failure());
            assertNull(failed.release());
            assertNull(failed.origin());
            assertEquals(0L, failed.lastSuccessfulCheckMs());
            assertEquals(0L, failed.retryAfterMs());
            h.drain();
            assertEquals(UpdateStatus.SERVICE_UNAVAILABLE, h.events.get(h.events.size() - 1).status());
            assertNull(h.service.claimPendingNotification());

            h.prefs = new UpdatePreferences(true, true, UpdateMirror.RU);
            h.transport.handler = uri -> CompletableFuture.completedFuture(
                    UpdateTestSupport.ok(uri, UpdateTestSupport.latestBody("1.1.0")));
            assertTrue(h.service.checkNow());
            await("успех на RU", () -> h.service.snapshot().status() == UpdateStatus.UPDATE_AVAILABLE);
            assertEquals(List.of("https://batmine.org", "https://ru.batmine.org"), h.transport.hosts());
            assertEquals(UpdateTestSupport.RU, h.service.snapshot().origin());
        }
    }

    @Test
    void rateLimitRetryAfterSetsCooldownWithoutExtraRequests() throws Exception {
        Path state = tempDir.resolve("ratelimit.json");
        try (Harness h = new Harness(state, MANUAL_ONLY,
                new UpdatePreferences(true, true, UpdateMirror.GLOBAL))) {
            AtomicInteger calls = new AtomicInteger();
            h.transport.handler = uri -> {
                if (calls.getAndIncrement() == 0) {
                    return CompletableFuture.completedFuture(UpdateTestSupport.status(uri, 429,
                            UpdateTestSupport.errorBody("ERR_2004_RATE_LIMITED", "лимит"),
                            Map.of("Retry-After", "30")));
                }
                return CompletableFuture.completedFuture(
                        UpdateTestSupport.ok(uri, UpdateTestSupport.latestBody("1.1.0")));
            };

            assertTrue(h.service.checkNow());
            await("429", () -> h.service.snapshot().status() == UpdateStatus.SERVICE_UNAVAILABLE);
            UpdateSnapshot limited = h.service.snapshot();
            assertEquals(UpdateFailure.RATE_LIMITED, limited.failure());
            assertEquals("ERR_2004_RATE_LIMITED", limited.errorCode());
            assertEquals(30_000L, limited.retryAfterMs());
            assertEquals(1, h.transport.requests.size());

            assertTrue(h.service.checkNow());
            UpdateSnapshot cooled = h.service.snapshot();
            assertEquals(UpdateFailure.RATE_LIMITED, cooled.failure());
            assertEquals("COOLDOWN", cooled.errorCode());
            assertEquals(30_000L, cooled.retryAfterMs());
            assertEquals(1, h.transport.requests.size());

            h.clock.advance(10_000L);
            assertTrue(h.service.checkNow());
            UpdateSnapshot cooledMore = h.service.snapshot();
            assertEquals("COOLDOWN", cooledMore.errorCode());
            assertEquals(20_000L, cooledMore.retryAfterMs());
            assertEquals(1, h.transport.requests.size());

            h.clock.advance(20_001L);
            assertTrue(h.service.checkNow());
            assertEquals(2, h.transport.requests.size());
            await("успех после cooldown",
                    () -> h.service.snapshot().status() == UpdateStatus.UPDATE_AVAILABLE);
            assertEquals("1.1.0", h.service.snapshot().release().version());
        }
    }

    @Test
    void checkingClearsStaleReleaseAndFailurePreservesLastSuccessfulTime() throws Exception {
        try (Harness h = new Harness(tempDir.resolve("stale.json"), MANUAL_ONLY, UpdatePreferences.defaults())) {
            assertTrue(h.service.checkNow());
            await("первое обновление", () -> h.service.snapshot().status() == UpdateStatus.UPDATE_AVAILABLE);
            long firstSuccess = h.clock.millis();
            assertEquals("1.1.0", h.service.snapshot().release().version());

            h.clock.advance(5_000L);
            CompletableFuture<Response> pending = new CompletableFuture<>();
            h.transport.handler = uri -> pending;
            assertTrue(h.service.checkNow());

            UpdateSnapshot checking = h.service.snapshot();
            assertEquals(UpdateStatus.CHECKING, checking.status());
            assertTrue(checking.manual());
            assertNull(checking.release());
            assertNull(checking.artifact());
            assertFalse(checking.hasAvailableUpdate());
            assertEquals(firstSuccess, checking.lastSuccessfulCheckMs());
            assertEquals(firstSuccess + 5_000L, checking.checkedAtMs());
            assertNull(h.service.claimPendingNotification());
            assertFalse(h.service.isNotificationActive("1.1.0"));

            pending.completeExceptionally(new IOException("обрыв"));
            await("сбой после CHECKING",
                    () -> h.service.snapshot().status() == UpdateStatus.SERVICE_UNAVAILABLE);
            UpdateSnapshot failed = h.service.snapshot();
            assertNotEquals(UpdateStatus.UP_TO_DATE, failed.status());
            assertEquals(UpdateFailure.NETWORK, failed.failure());
            assertTrue(failed.manual());
            assertNull(failed.release());
            assertNull(failed.artifact());
            assertNull(failed.origin());
            assertEquals(firstSuccess, failed.lastSuccessfulCheckMs());
            assertEquals(firstSuccess + 5_000L, failed.checkedAtMs());
            assertTrue(h.transport.hosts().contains("https://ru.batmine.org"));
            assertEquals("GLOBAL", h.store.load().rememberedMirror());
            assertEquals(firstSuccess, h.store.load().lastSuccessfulCheckMs());
            h.drain();
            assertEquals(UpdateStatus.SERVICE_UNAVAILABLE, h.events.get(h.events.size() - 1).status());
        }
    }

    @Test
    void evaluatorOutcomesMapToDistinctSnapshots() throws Exception {
        Path state = tempDir.resolve("outcomes.json");
        try (Harness h = new Harness(state, MANUAL_ONLY, UpdatePreferences.defaults())) {
            h.transport.handler = uri -> CompletableFuture.completedFuture(
                    UpdateTestSupport.ok(uri, UpdateTestSupport.latestBody("1.0.1")));
            assertTrue(h.service.checkNow());
            await("up to date", () -> h.service.snapshot().status() == UpdateStatus.UP_TO_DATE);
            UpdateSnapshot upToDate = h.service.snapshot();
            assertFalse(upToDate.installedNewer());
            assertNull(upToDate.release());
            assertTrue(upToDate.manual());
            assertEquals(h.clock.millis(), upToDate.lastSuccessfulCheckMs());

            h.clock.advance(1_000L);
            h.env = envWithInstalled("1.2.0", "1.21.11");
            h.transport.handler = uri -> CompletableFuture.completedFuture(
                    UpdateTestSupport.ok(uri, UpdateTestSupport.latestBody("1.1.0")));
            assertTrue(h.service.checkNow());
            await("installed newer", () -> h.service.snapshot().status() == UpdateStatus.UP_TO_DATE);
            assertTrue(h.service.snapshot().installedNewer());
            assertNull(h.service.snapshot().release());
            assertEquals(h.clock.millis(), h.service.snapshot().lastSuccessfulCheckMs());

            h.clock.advance(1_000L);
            h.env = UpdateTestSupport.env("1.0.1");
            h.transport.handler = uri -> CompletableFuture.completedFuture(UpdateTestSupport.ok(uri,
                    latestBodyWith("1.3.0", "beta", null)));
            assertTrue(h.service.checkNow());
            await("prerelease не предлагается",
                    () -> h.service.snapshot().status() == UpdateStatus.NO_COMPATIBLE_RELEASE);
            UpdateSnapshot prerelease = h.service.snapshot();
            assertEquals(UpdateFailure.NONE, prerelease.failure());
            assertNull(prerelease.release());
            assertEquals(h.clock.millis(), prerelease.lastSuccessfulCheckMs());

            h.clock.advance(1_000L);
            h.transport.handler = uri -> CompletableFuture.completedFuture(UpdateTestSupport.ok(uri,
                    latestBodyWith("1.4.0", "stable", "26.3")));
            assertTrue(h.service.checkNow());
            await("несовместимый артефакт",
                    () -> h.service.snapshot().status() == UpdateStatus.NO_COMPATIBLE_RELEASE);
            UpdateSnapshot incompatible = h.service.snapshot();
            assertEquals(UpdateFailure.NONE, incompatible.failure());
            assertTrue(incompatible.manual());
            assertNull(incompatible.release());
            assertEquals(h.clock.millis(), incompatible.lastSuccessfulCheckMs());
        }
    }

    @Test
    void autoCheckFailureIsNonIntrusiveAndUsesAutoFlag() throws Exception {
        try (Harness h = new Harness(tempDir.resolve("autofail.json"), FAST_AUTO, UpdatePreferences.defaults())) {
            h.transport.handler = uri -> CompletableFuture.failedFuture(new IOException("нет сети"));
            h.service.start();
            await("авто-сбой", () -> h.service.snapshot().status() == UpdateStatus.SERVICE_UNAVAILABLE);
            UpdateSnapshot snapshot = h.service.snapshot();
            assertFalse(snapshot.manual());
            assertEquals(UpdateFailure.NETWORK, snapshot.failure());
            assertNull(snapshot.release());
            assertEquals(0L, snapshot.lastSuccessfulCheckMs());
            assertEquals(List.of("https://batmine.org", "https://ru.batmine.org"), h.transport.hosts());
            assertNull(h.service.claimPendingNotification());
            h.drain();
            assertEquals(UpdateStatus.SERVICE_UNAVAILABLE, h.events.get(h.events.size() - 1).status());
        }
    }

    @Test
    void snoozePersistsAcrossRestartAndExpiresAfterTwentyFourHours() throws Exception {
        Path state = tempDir.resolve("snooze.json");
        long handoff;
        try (Harness h = new Harness(state, MANUAL_ONLY, UpdatePreferences.defaults())) {
            assertFalse(h.service.snoozeCurrent());
            assertFalse(h.service.skipCurrentVersion());

            assertTrue(h.service.checkNow());
            await("обновление для snooze", () -> h.service.snapshot().status() == UpdateStatus.UPDATE_AVAILABLE);
            assertTrue(h.service.isNotificationActive("1.1.0"));
            UpdateSnapshot claimed = h.service.claimPendingNotification();
            assertNotNull(claimed);
            assertEquals("1.1.0", claimed.release().version());
            assertNull(h.service.claimPendingNotification());

            assertTrue(h.service.snoozeCurrent());
            assertEquals(h.clock.millis() + DAY, h.store.load().snoozeUntilMs());
            assertFalse(h.service.isNotificationActive("1.1.0"));
            assertNull(h.service.claimPendingNotification());

            h.clock.advance(DAY - 1L);
            assertFalse(h.service.isNotificationActive("1.1.0"));
            assertNull(h.service.claimPendingNotification());

            h.clock.advance(1L);
            assertTrue(h.service.isNotificationActive("1.1.0"));
            assertNotNull(h.service.claimPendingNotification());
            assertTrue(h.service.snoozeCurrent());
            handoff = h.clock.millis();
        }

        try (Harness h2 = new Harness(state, MANUAL_ONLY, UpdatePreferences.defaults())) {
            h2.clock.set(handoff);
            assertTrue(h2.service.checkNow());
            await("обновление после перезапуска",
                    () -> h2.service.snapshot().status() == UpdateStatus.UPDATE_AVAILABLE);
            assertNull(h2.service.claimPendingNotification());
            assertFalse(h2.service.isNotificationActive("1.1.0"));
            h2.clock.advance(DAY);
            assertTrue(h2.service.isNotificationActive("1.1.0"));
            assertNotNull(h2.service.claimPendingNotification());
        }
    }

    @Test
    void skippedVersionStaysHiddenUntilNewerCompatibleVersion() throws Exception {
        Path state = tempDir.resolve("skip.json");
        try (Harness h = new Harness(state, MANUAL_ONLY, UpdatePreferences.defaults())) {
            assertTrue(h.service.checkNow());
            await("обновление для пропуска", () -> h.service.snapshot().status() == UpdateStatus.UPDATE_AVAILABLE);
            assertTrue(h.service.skipCurrentVersion());
            assertEquals("1.1.0", h.store.load().skippedVersion());
            assertNull(h.service.claimPendingNotification());
            assertFalse(h.service.isNotificationActive("1.1.0"));
            assertTrue(h.service.snapshot().hasAvailableUpdate());
            assertEquals(UpdateStatus.UPDATE_AVAILABLE, h.service.snapshot().status());
        }

        try (Harness h2 = new Harness(state, MANUAL_ONLY, UpdatePreferences.defaults())) {
            assertTrue(h2.service.checkNow());
            await("та же версия после перезапуска",
                    () -> h2.service.snapshot().status() == UpdateStatus.UPDATE_AVAILABLE);
            assertEquals("1.1.0", h2.service.snapshot().release().version());
            assertNull(h2.service.claimPendingNotification());
            assertFalse(h2.service.isNotificationActive("1.1.0"));

            h2.transport.handler = uri -> CompletableFuture.completedFuture(
                    UpdateTestSupport.ok(uri, UpdateTestSupport.latestBody("1.2.0")));
            assertTrue(h2.service.checkNow());
            await("новая версия после пропуска",
                    () -> h2.service.snapshot().hasAvailableUpdate()
                            && "1.2.0".equals(h2.service.snapshot().release().version()));
            assertTrue(h2.service.isNotificationActive("1.2.0"));
            UpdateSnapshot claimed = h2.service.claimPendingNotification();
            assertNotNull(claimed);
            assertEquals("1.2.0", claimed.release().version());
            assertEquals("1.1.0", h2.store.load().skippedVersion());
        }
    }

    @Test
    void dismissHidesNotificationOnlyForCurrentSession() throws Exception {
        Path state = tempDir.resolve("dismiss.json");
        try (Harness h = new Harness(state, MANUAL_ONLY, UpdatePreferences.defaults())) {
            assertTrue(h.service.checkNow());
            await("обновление для закрытия", () -> h.service.snapshot().status() == UpdateStatus.UPDATE_AVAILABLE);
            assertNotNull(h.service.claimPendingNotification());
            h.service.dismissNotification();
            assertFalse(h.service.isNotificationActive("1.1.0"));
            assertNull(h.service.claimPendingNotification());
            assertEquals(UpdateStatus.UPDATE_AVAILABLE, h.service.snapshot().status());
            assertTrue(h.service.snapshot().hasAvailableUpdate());
        }

        try (Harness h2 = new Harness(state, MANUAL_ONLY, UpdatePreferences.defaults())) {
            assertTrue(h2.service.checkNow());
            await("обновление после нового запуска",
                    () -> h2.service.snapshot().status() == UpdateStatus.UPDATE_AVAILABLE);
            assertTrue(h2.service.isNotificationActive("1.1.0"));
            assertNotNull(h2.service.claimPendingNotification());
        }
    }

    @Test
    void disablingNotificationsKeepsManualResultAndAllowsLaterClaim() throws Exception {
        try (Harness h = new Harness(tempDir.resolve("notifications.json"), MANUAL_ONLY,
                new UpdatePreferences(true, false, UpdateMirror.AUTO))) {
            assertTrue(h.service.checkNow());
            await("обновление без уведомлений",
                    () -> h.service.snapshot().status() == UpdateStatus.UPDATE_AVAILABLE);
            assertTrue(h.service.snapshot().manual());
            assertTrue(h.service.snapshot().hasAvailableUpdate());
            assertNull(h.service.claimPendingNotification());
            assertFalse(h.service.isNotificationActive("1.1.0"));

            h.prefs = new UpdatePreferences(true, true, UpdateMirror.AUTO);
            assertTrue(h.service.isNotificationActive("1.1.0"));
            assertNotNull(h.service.claimPendingNotification());
        }
    }

    @Test
    void updateIndicatorIgnoresSessionDismissalButHonoursSnoozeSkipAndToggle() throws Exception {
        try (Harness h = new Harness(tempDir.resolve("indicator.json"), MANUAL_ONLY, UpdatePreferences.defaults())) {
            assertFalse(h.service.isUpdateIndicatorVisible());
            assertTrue(h.service.checkNow());
            await("обновление для индикатора", () -> h.service.snapshot().status() == UpdateStatus.UPDATE_AVAILABLE);
            assertTrue(h.service.isUpdateIndicatorVisible());

            // Закрытие карточки на сессию не прячет постоянный индикатор.
            assertNotNull(h.service.claimPendingNotification());
            h.service.dismissNotification();
            assertFalse(h.service.isNotificationActive("1.1.0"));
            assertTrue(h.service.isUpdateIndicatorVisible());

            // snooze скрывает индикатор до истечения суток.
            assertTrue(h.service.snoozeCurrent());
            assertFalse(h.service.isUpdateIndicatorVisible());
            h.clock.advance(DAY - 1L);
            assertFalse(h.service.isUpdateIndicatorVisible());
            h.clock.advance(1L);
            assertTrue(h.service.isUpdateIndicatorVisible());

            // Выключенные уведомления прячут индикатор.
            h.prefs = new UpdatePreferences(true, false, UpdateMirror.AUTO);
            assertFalse(h.service.isUpdateIndicatorVisible());
            h.prefs = new UpdatePreferences(true, true, UpdateMirror.AUTO);
            assertTrue(h.service.isUpdateIndicatorVisible());

            // Пропуск версии скрывает индикатор, более новая версия возвращает.
            assertTrue(h.service.skipCurrentVersion());
            assertFalse(h.service.isUpdateIndicatorVisible());
            h.transport.handler = uri -> CompletableFuture.completedFuture(
                    UpdateTestSupport.ok(uri, UpdateTestSupport.latestBody("1.2.0")));
            assertTrue(h.service.checkNow());
            await("новая версия для индикатора",
                    () -> h.service.snapshot().hasAvailableUpdate()
                            && "1.2.0".equals(h.service.snapshot().release().version()));
            assertTrue(h.service.isUpdateIndicatorVisible());
        }
    }

    @Test
    void refreshAutoCheckTogglesSchedulingWithoutExtraRequests() throws Exception {
        UpdateTiming timing = new UpdateTiming(10L, 60_000L, 0L, 0L, DAY, 60_000L, DAY);
        try (Harness h = new Harness(tempDir.resolve("refresh.json"), timing,
                new UpdatePreferences(false, true, UpdateMirror.AUTO))) {
            h.service.start();
            h.drain();
            assertEquals(UpdateStatus.AUTO_CHECK_DISABLED, h.service.snapshot().status());
            Thread.sleep(60);
            assertTrue(h.transport.requests.isEmpty());

            h.prefs = new UpdatePreferences(true, true, UpdateMirror.AUTO);
            h.service.refreshAutoCheck();
            await("авто-проверка после включения",
                    () -> h.service.snapshot().status() == UpdateStatus.UPDATE_AVAILABLE);
            h.drain();
            assertEquals(1, h.transport.requests.size());
            assertEquals(UpdateStatus.UPDATE_AVAILABLE, h.events.get(h.events.size() - 1).status());

            h.prefs = new UpdatePreferences(false, true, UpdateMirror.AUTO);
            h.service.refreshAutoCheck();
            Thread.sleep(80);
            assertEquals(1, h.transport.requests.size());
            assertEquals(UpdateStatus.UPDATE_AVAILABLE, h.service.snapshot().status());
        }

        try (Harness h2 = new Harness(tempDir.resolve("refresh-disable.json"), MANUAL_ONLY,
                new UpdatePreferences(true, true, UpdateMirror.AUTO))) {
            h2.service.start();
            h2.drain();
            assertEquals(UpdateStatus.NOT_CHECKED, h2.service.snapshot().status());
            h2.prefs = new UpdatePreferences(false, true, UpdateMirror.AUTO);
            h2.service.refreshAutoCheck();
            h2.drain();
            assertEquals(UpdateStatus.AUTO_CHECK_DISABLED, h2.service.snapshot().status());
            assertTrue(h2.transport.requests.isEmpty());
            assertEquals(UpdateStatus.AUTO_CHECK_DISABLED, h2.events.get(h2.events.size() - 1).status());

            int eventsBefore = h2.events.size();
            h2.service.refreshAutoCheck();
            h2.drain();
            assertEquals(eventsBefore, h2.events.size());
        }
    }

    @Test
    void shutdownCancelsInFlightRequestClosesTransportAndStopsScheduler() throws Exception {
        Path state = tempDir.resolve("shutdown.json");
        ScheduledExecutorService scheduler = UpdateService.newScheduler();
        Harness h = new Harness(state, MANUAL_ONLY, UpdatePreferences.defaults(),
                UpdateTestSupport.env("1.0.1"), scheduler);
        CompletableFuture<Response> pending = new CompletableFuture<>();
        h.transport.handler = uri -> pending;
        assertTrue(h.service.checkNow());
        h.drain();
        int eventsBefore = h.events.size();
        assertTrue(eventsBefore >= 1);
        assertFalse(pending.isCancelled());

        h.service.shutdown();
        assertTrue(pending.isCancelled());
        assertEquals(1, h.transport.closes.get());
        assertTrue(scheduler.isShutdown());
        assertTrue(scheduler.isTerminated());
        assertFalse(h.service.checkNow());
        assertEquals(UpdateStatus.CHECKING, h.service.snapshot().status());

        pending.complete(UpdateTestSupport.ok(URI.create(UpdateTestSupport.BASE_URI.toString()),
                UpdateTestSupport.latestBody("1.1.0")));
        h.drain();
        assertEquals(eventsBefore, h.events.size());
        assertEquals(UpdateStatus.CHECKING, h.service.snapshot().status());

        h.service.shutdown();
        assertEquals(1, h.transport.closes.get());
        assertTrue(h.transport.requests.size() == 1);
    }

    @Test
    void listenersAreDeliveredThroughMainExecutorAndIsolated() throws Exception {
        try (Harness h = new Harness(tempDir.resolve("listeners.json"), MANUAL_ONLY, UpdatePreferences.defaults())) {
            List<String> threads = new ArrayList<>();
            List<UpdateSnapshot> delivered = new ArrayList<>();
            Consumer<UpdateSnapshot> broken = snapshot -> {
                throw new IllegalStateException("сломанный слушатель");
            };
            Consumer<UpdateSnapshot> recording = snapshot -> {
                threads.add(Thread.currentThread().getName());
                delivered.add(snapshot);
            };
            h.service.addListener(null);
            h.service.addListener(broken);
            h.service.addListener(recording);

            assertTrue(h.service.checkNow());
            assertTrue(delivered.isEmpty());
            assertFalse(h.main.tasks.isEmpty());
            h.main.drain();
            assertFalse(delivered.isEmpty());
            assertEquals(Thread.currentThread().getName(), threads.get(0));
            assertEquals(UpdateStatus.UPDATE_AVAILABLE, delivered.get(delivered.size() - 1).status());

            h.service.removeListener(recording);
            h.service.removeListener(null);
            h.main.tasks.clear();
            int deliveredBefore = delivered.size();
            assertTrue(h.service.checkNow());
            h.main.drain();
            assertEquals(deliveredBefore, delivered.size());
        }
    }

    @Test
    void missingOrBrokenEnvironmentFailsSafelyWithoutRequests() throws Exception {
        try (Harness h = new Harness(tempDir.resolve("noenv.json"), MANUAL_ONLY, UpdatePreferences.defaults(), null)) {
            assertTrue(h.service.checkNow());
            UpdateSnapshot snapshot = h.service.snapshot();
            assertEquals(UpdateStatus.SERVICE_UNAVAILABLE, snapshot.status());
            assertEquals(UpdateFailure.INVALID_RESPONSE, snapshot.failure());
            assertTrue(snapshot.manual());
            assertNull(snapshot.release());
            assertNull(snapshot.origin());
            assertEquals(0L, snapshot.lastSuccessfulCheckMs());
            assertTrue(h.transport.requests.isEmpty());
            assertNull(h.service.claimPendingNotification());

            h.environmentThrows = true;
            assertTrue(h.service.checkNow());
            assertEquals(UpdateStatus.SERVICE_UNAVAILABLE, h.service.snapshot().status());
            assertTrue(h.transport.requests.isEmpty());
        }
    }

    @Test
    void listenerFailureDoesNotBreakServiceAndFactoryCreateWorks() throws Exception {
        UpdateTestSupport.FakeTransport transport = new UpdateTestSupport.FakeTransport();
        UpdateTestSupport.MutableClock clock = new UpdateTestSupport.MutableClock(2_000_000L);
        UpdateStore store = new UpdateStore(tempDir.resolve("factory.json"));
        UpdateService service = UpdateService.create(
                UpdatePreferences::defaults,
                () -> UpdateTestSupport.env("1.0.1"),
                UpdateTestSupport.apiClient(transport, clock),
                store, clock, MANUAL_ONLY, Runnable::run);
        try {
            UpdateSnapshot[] received = new UpdateSnapshot[1];
            service.addListener(snapshot -> {
                throw new RuntimeException("boom");
            });
            service.addListener(snapshot -> received[0] = snapshot);
            assertTrue(service.checkNow());
            assertNotNull(received[0]);
            assertEquals(UpdateStatus.UPDATE_AVAILABLE, received[0].status());
            assertEquals(1, transport.requests.size());
        } finally {
            service.shutdown();
        }
        assertEquals(1, transport.closes.get());
    }

    @Test
    void schedulerThreadIsDaemonAndNamed() throws Exception {
        ScheduledExecutorService scheduler = UpdateService.newScheduler();
        try {
            CompletableFuture<String> name = new CompletableFuture<>();
            CompletableFuture<Boolean> daemon = new CompletableFuture<>();
            scheduler.schedule(() -> {
                name.complete(Thread.currentThread().getName());
                daemon.complete(Thread.currentThread().isDaemon());
            }, 0L, TimeUnit.MILLISECONDS);
            assertEquals("BatClient-Update", name.get(2, TimeUnit.SECONDS));
            assertTrue(daemon.get(2, TimeUnit.SECONDS));
        } finally {
            scheduler.shutdownNow();
            assertTrue(scheduler.awaitTermination(2, TimeUnit.SECONDS));
        }
    }
}
