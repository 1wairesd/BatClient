package com.wairesd.batmine.batclient.core.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wairesd.batmine.batclient.core.update.UpdateModels.UpdateArtifact;
import com.wairesd.batmine.batclient.core.update.UpdateModels.UpdateRelease;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class UpdateStoreTest {

    @TempDir
    Path tempDir;

    @Test
    void persistentStateNormalizesUntrustedValues() {
        UpdatePersistentState state = new UpdatePersistentState("not-a-version", -5L, -10L, "garbage");
        assertNull(state.skippedVersion());
        assertEquals(0L, state.snoozeUntilMs());
        assertEquals(0L, state.lastSuccessfulCheckMs());
        assertNull(state.rememberedMirror());

        assertEquals("RU", new UpdatePersistentState("1.1.0", 0L, 0L, "ru").rememberedMirror());
        assertEquals("GLOBAL", new UpdatePersistentState("1.1.0", 0L, 0L, " global ").rememberedMirror());
        assertNull(new UpdatePersistentState(" 1.1.0 ", 0L, 0L, "AUTO").rememberedMirror());
        assertEquals("1.1.0", new UpdatePersistentState(" 1.1.0 ", 0L, 0L, null).skippedVersion());
    }

    @Test
    void persistentStateWithersKeepOtherFields() {
        UpdatePersistentState base = UpdatePersistentState.empty();
        UpdatePersistentState skipped = base.withSkippedVersion("1.1.0");
        UpdatePersistentState snoozed = skipped.withSnoozeUntil(500L);
        UpdatePersistentState checked = snoozed.withSuccessfulCheck(900L, "RU");
        assertEquals("1.1.0", checked.skippedVersion());
        assertEquals(500L, checked.snoozeUntilMs());
        assertEquals(900L, checked.lastSuccessfulCheckMs());
        assertEquals("RU", checked.rememberedMirror());
    }

    @Test
    void roundTripThroughAtomicFile() {
        Path file = tempDir.resolve("nested").resolve("batclient-updates.json");
        UpdateStore store = new UpdateStore(file);
        UpdatePersistentState state = new UpdatePersistentState("1.2.0", 1_700_000_000_000L, 1_600_000_000_000L, "RU");
        assertTrue(store.save(state));
        assertTrue(Files.exists(file));

        UpdateStore fresh = new UpdateStore(file);
        assertEquals(state, fresh.load());
    }

    @Test
    void emptyAndCorruptFilesFallBackSafely() throws Exception {
        Path file = tempDir.resolve("batclient-updates.json");
        UpdateStore store = new UpdateStore(file);
        assertEquals(UpdatePersistentState.empty(), store.load());

        Files.writeString(file, "{ not json");
        assertEquals(UpdatePersistentState.empty(), store.load());

        Files.writeString(file, "[]");
        assertEquals(UpdatePersistentState.empty(), store.load());

        Files.writeString(file, "{\"skippedVersion\":5,\"snoozeUntilMs\":\"x\",\"lastSuccessfulCheckMs\":-4,\"rememberedMirror\":42}");
        assertEquals(UpdatePersistentState.empty(), store.load());

        Files.writeString(file, "{\"skippedVersion\":\"1.1.0\",\"snoozeUntilMs\":10.5,\"lastSuccessfulCheckMs\":42,\"rememberedMirror\":\"RU\",\"unknown\":true}");
        UpdatePersistentState parsed = store.load();
        assertEquals("1.1.0", parsed.skippedVersion());
        assertEquals(0L, parsed.snoozeUntilMs());
        assertEquals(42L, parsed.lastSuccessfulCheckMs());
        assertEquals("RU", parsed.rememberedMirror());
    }

    @Test
    void saveNullAndUnwritableTargetReturnFalse() throws Exception {
        UpdateStore store = new UpdateStore(tempDir.resolve("state.json"));
        assertFalse(store.save(null));

        Path blocker = tempDir.resolve("not-a-directory");
        Files.writeString(blocker, "file");
        UpdateStore broken = new UpdateStore(blocker.resolve("state.json"));
        assertFalse(broken.save(UpdatePersistentState.empty()));
    }

    @Test
    void constructorRejectsNullPath() {
        assertThrows(IllegalArgumentException.class, () -> new UpdateStore(null));
    }

    @Test
    void snapshotAndResultFactoriesNormalizeDefaults() {
        UpdateSnapshot initial = UpdateSnapshot.initial(-3L);
        assertEquals(UpdateStatus.NOT_CHECKED, initial.status());
        assertEquals(0L, initial.lastSuccessfulCheckMs());
        assertFalse(initial.hasAvailableUpdate());
        assertFalse(initial.isChecking());
        assertEquals(UpdateFailure.NONE, initial.failure());

        UpdateRelease release = UpdateTestSupport.release("1.1.0");
        UpdateArtifact artifact = release.artifacts().get(0);
        UpdateSnapshot available = new UpdateSnapshot(UpdateStatus.UPDATE_AVAILABLE, release, artifact,
                "https://batmine.org", 10L, 10L, false, false, null, null, -5L);
        assertTrue(available.hasAvailableUpdate());
        assertEquals(UpdateFailure.NONE, available.failure());

        UpdateSnapshot missingArtifact = new UpdateSnapshot(UpdateStatus.UPDATE_AVAILABLE, release, null,
                "https://batmine.org", 10L, 10L, false, false, UpdateFailure.NONE, null, 0L);
        assertFalse(missingArtifact.hasAvailableUpdate());

        UpdateSnapshot nullStatus = new UpdateSnapshot(null, null, null, null, 0L, 0L, false, false, null, null, 0L);
        assertEquals(UpdateStatus.NOT_CHECKED, nullStatus.status());

        UpdateCheckResult failure = UpdateCheckResult.failure(null, "x", -9L);
        assertEquals(UpdateCheckResult.Kind.FAILURE, failure.kind());
        assertEquals(UpdateFailure.INVALID_RESPONSE, failure.failure());
        assertEquals(0L, failure.retryAfterMs());

        UpdateCheckResult releaseResult = UpdateCheckResult.release(release);
        assertEquals(UpdateCheckResult.Kind.RELEASE, releaseResult.kind());
        assertEquals(UpdateFailure.NONE, releaseResult.failure());
        assertEquals("1.1.0", releaseResult.release().version());

        UpdateCheckResult noRelease = UpdateCheckResult.noCompatibleRelease("ERR_1309_CLIENT_NO_COMPATIBLE_RELEASE");
        assertEquals(UpdateCheckResult.Kind.NO_COMPATIBLE_RELEASE, noRelease.kind());
        assertEquals(UpdateFailure.NONE, noRelease.failure());
        assertNotEquals(UpdateCheckResult.Kind.RELEASE, noRelease.kind());

        UpdateRelease copied = new UpdateRelease("1.1.0", "t", "c", Instant.EPOCH, "stable", List.of(artifact));
        assertNotNull(copied.artifacts());
        assertEquals(Map.of("fabric-api", "*"), artifact.dependencies());
    }
}
