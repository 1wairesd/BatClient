package com.wairesd.batmine.batclient.core.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wairesd.batmine.batclient.core.update.UpdateModels.UpdateArtifact;
import com.wairesd.batmine.batclient.core.update.UpdateModels.UpdateRelease;
import com.wairesd.batmine.batclient.core.update.UpdatePresentation.Line;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class UpdatePresentationTest {

    private static UpdateSnapshot snapshot(UpdateStatus status, UpdateRelease release, boolean installedNewer,
                                           UpdateFailure failure, long retryAfterMs) {
        return new UpdateSnapshot(status, release, release == null ? null : release.artifacts().get(0),
                UpdateMirror.GLOBAL_ORIGIN, 1L, 1L, false, installedNewer, failure, null, retryAfterMs);
    }

    @Test
    void lineKeepsKeyAndCopiesArgsDefensively() {
        String[] args = { "1.1.0" };
        Line line = UpdatePresentation.line("batclient.update.status.update_available", args);
        args[0] = "changed";
        assertEquals("batclient.update.status.update_available", line.key());
        assertEquals(List.of("1.1.0"), line.args());
        assertThrows(UnsupportedOperationException.class, () -> line.args().add("x"));
        assertThrows(IllegalArgumentException.class, () -> new Line(null, List.of()));
        assertEquals(List.of(), UpdatePresentation.line("key").args());
        assertEquals(List.of(), UpdatePresentation.line("key", (String[]) null).args());
    }

    @Test
    void statusMapsEveryStateWithoutMergingErrors() {
        assertEquals("batclient.update.status.not_checked",
                UpdatePresentation.status(null).key());
        assertEquals("batclient.update.status.not_checked",
                UpdatePresentation.status(UpdateSnapshot.initial(0L)).key());
        assertEquals("batclient.update.status.checking",
                UpdatePresentation.status(snapshot(UpdateStatus.CHECKING, null, false, UpdateFailure.NONE, 0L)).key());
        assertEquals("batclient.update.status.up_to_date",
                UpdatePresentation.status(snapshot(UpdateStatus.UP_TO_DATE, null, false, UpdateFailure.NONE, 0L)).key());
        assertEquals("batclient.update.status.installed_newer",
                UpdatePresentation.status(snapshot(UpdateStatus.UP_TO_DATE, null, true, UpdateFailure.NONE, 0L)).key());
        assertEquals("batclient.update.status.no_compatible",
                UpdatePresentation.status(snapshot(UpdateStatus.NO_COMPATIBLE_RELEASE, null, false, UpdateFailure.NONE, 0L)).key());
        assertEquals("batclient.update.status.service_unavailable",
                UpdatePresentation.status(snapshot(UpdateStatus.SERVICE_UNAVAILABLE, null, false, UpdateFailure.NETWORK, 0L)).key());
        assertEquals("batclient.update.status.auto_disabled",
                UpdatePresentation.status(snapshot(UpdateStatus.AUTO_CHECK_DISABLED, null, false, UpdateFailure.NONE, 0L)).key());

        Line available = UpdatePresentation.status(
                snapshot(UpdateStatus.UPDATE_AVAILABLE, UpdateTestSupport.release("1.1.0"), false, UpdateFailure.NONE, 0L));
        assertEquals("batclient.update.status.update_available", available.key());
        assertEquals(List.of("1.1.0"), available.args());
        assertEquals(List.of(""), UpdatePresentation.status(
                snapshot(UpdateStatus.UPDATE_AVAILABLE, null, false, UpdateFailure.NONE, 0L)).args());
    }

    @Test
    void failureDetailOnlyForServiceUnavailable() {
        assertNull(UpdatePresentation.failureDetail(null));
        assertNull(UpdatePresentation.failureDetail(UpdateSnapshot.initial(0L)));
        assertNull(UpdatePresentation.failureDetail(
                snapshot(UpdateStatus.UP_TO_DATE, null, false, UpdateFailure.NETWORK, 0L)));
        assertNull(UpdatePresentation.failureDetail(
                snapshot(UpdateStatus.SERVICE_UNAVAILABLE, null, false, UpdateFailure.NONE, 0L)));
        assertNull(UpdatePresentation.failureDetail(new UpdateSnapshot(UpdateStatus.SERVICE_UNAVAILABLE,
                null, null, null, 0L, 0L, false, false, null, null, 0L)));

        assertEquals("batclient.update.failure.network", failure(UpdateFailure.NETWORK, 0L).key());
        assertEquals("batclient.update.failure.timeout", failure(UpdateFailure.TIMEOUT, 0L).key());
        assertEquals("batclient.update.failure.server_error", failure(UpdateFailure.SERVER_ERROR, 0L).key());
        assertEquals("batclient.update.failure.invalid_response", failure(UpdateFailure.INVALID_RESPONSE, 0L).key());
        assertEquals("batclient.update.failure.redirect_blocked", failure(UpdateFailure.REDIRECT_BLOCKED, 0L).key());
        assertEquals("batclient.update.failure.body_too_large", failure(UpdateFailure.BODY_TOO_LARGE, 0L).key());
        assertEquals("batclient.update.failure.cancelled", failure(UpdateFailure.CANCELLED, 0L).key());
    }

    @Test
    void rateLimitDetailRoundsMinutesUp() {
        assertEquals("batclient.update.failure.rate_limited", failure(UpdateFailure.RATE_LIMITED, 0L).key());
        assertEquals("batclient.update.failure.rate_limited", failure(UpdateFailure.RATE_LIMITED, -5L).key());

        Line oneMinute = failure(UpdateFailure.RATE_LIMITED, 1L);
        assertEquals("batclient.update.failure.rate_limited_retry", oneMinute.key());
        assertEquals(List.of("1"), oneMinute.args());

        assertEquals(List.of("2"), failure(UpdateFailure.RATE_LIMITED, 60_001L).args());
        assertEquals(List.of("5"), failure(UpdateFailure.RATE_LIMITED, 4 * 60_000L + 1L).args());
        assertEquals(List.of("10"), failure(UpdateFailure.RATE_LIMITED, 10 * 60_000L).args());
    }

    @Test
    void channelClassification() {
        assertEquals("batclient.update.value.unknown", UpdatePresentation.channel(null).key());
        assertEquals("batclient.update.value.unknown", UpdatePresentation.channel("  ").key());
        assertEquals("batclient.update.channel.stable", UpdatePresentation.channel("stable").key());
        assertEquals("batclient.update.channel.stable", UpdatePresentation.channel(" STABLE ").key());
        assertEquals("batclient.update.channel.prerelease", UpdatePresentation.channel("prerelease").key());
        Line other = UpdatePresentation.channel("beta");
        assertEquals("batclient.update.channel.other", other.key());
        assertEquals(List.of("beta"), other.args());
        assertTrue(UpdatePresentation.isStableChannel("stable"));
        assertFalse(UpdatePresentation.isStableChannel("prerelease"));
        assertFalse(UpdatePresentation.isStableChannel(null));
    }

    @Test
    void serverLabels() {
        assertEquals("batclient.update.server.auto", UpdatePresentation.server(null).key());
        assertEquals("batclient.update.server.auto", UpdatePresentation.server(UpdateMirror.AUTO).key());
        assertEquals("batclient.update.server.global", UpdatePresentation.server(UpdateMirror.GLOBAL).key());
        assertEquals("batclient.update.server.ru", UpdatePresentation.server(UpdateMirror.RU).key());
    }

    @Test
    void notificationTexts() {
        Line title = UpdatePresentation.notificationTitle("1.1.0");
        assertEquals("batclient.update.notification.title", title.key());
        assertEquals(List.of("1.1.0"), title.args());
        assertEquals(List.of(""), UpdatePresentation.notificationTitle(null).args());
        Line action = UpdatePresentation.notificationAction();
        assertEquals("batclient.update.notification.action", action.key());
        assertEquals(List.of(), action.args());
    }

    @Test
    void lastCheckFormatsInRequestedZone() {
        assertEquals("batclient.update.last_check.never", UpdatePresentation.lastCheck(0L, ZoneOffset.UTC).key());
        assertEquals("batclient.update.last_check.never", UpdatePresentation.lastCheck(-1L, ZoneOffset.UTC).key());

        // 2026-12-11T17:49:53Z
        long epochMs = Instant.parse("2026-12-11T17:49:53Z").toEpochMilli();
        Line utc = UpdatePresentation.lastCheck(epochMs, ZoneOffset.UTC);
        assertEquals("batclient.update.last_check.at", utc.key());
        assertEquals(List.of("11.12.2026 17:49"), utc.args());

        Line moscow = UpdatePresentation.lastCheck(epochMs, ZoneId.of("Europe/Moscow"));
        assertEquals(List.of("11.12.2026 20:49"), moscow.args());
        Line nullZone = UpdatePresentation.lastCheck(epochMs, null);
        assertEquals(List.of("11.12.2026 17:49"), nullZone.args());
    }

    @Test
    void sizeFormatsBytesKilobytesAndMegabytes() {
        assertEquals("batclient.update.size.unknown", UpdatePresentation.size(0L).key());
        assertEquals("batclient.update.size.unknown", UpdatePresentation.size(-10L).key());
        Line bytes = UpdatePresentation.size(512L);
        assertEquals("batclient.update.size.bytes", bytes.key());
        assertEquals(List.of("512"), bytes.args());

        Line kb = UpdatePresentation.size(1536L);
        assertEquals("batclient.update.size.kb", kb.key());
        assertEquals(List.of("1.5"), kb.args());

        Line mb = UpdatePresentation.size(3L * 1024L * 1024L + 512L * 1024L);
        assertEquals("batclient.update.size.mb", mb.key());
        assertEquals(List.of("3.5"), mb.args());
    }

    @Test
    void requirementsAndMinecraftList() {
        assertEquals("batclient.update.value.unknown", UpdatePresentation.requirements(null).key());
        assertEquals("", UpdatePresentation.minecraftList(null));

        UpdateArtifact withLoader = new UpdateArtifact("a.jar", List.of("1.21.11", "26.3"), "fabric",
                " 0.19.2 ", 21, Map.of(), Map.of(), 10L, "/api/client/download/1/a.jar", UpdateTestSupport.SHA256);
        Line req = UpdatePresentation.requirements(withLoader);
        assertEquals("batclient.update.screen.requirements", req.key());
        assertEquals(List.of("21", "0.19.2"), req.args());
        assertEquals("1.21.11, 26.3", UpdatePresentation.minecraftList(withLoader));

        UpdateArtifact noLoader = new UpdateArtifact("b.jar", List.of(), "fabric",
                null, 25, Map.of(), Map.of(), 10L, "/api/client/download/1/b.jar", UpdateTestSupport.SHA256);
        Line javaOnly = UpdatePresentation.requirements(noLoader);
        assertEquals("batclient.update.screen.requirements_java", javaOnly.key());
        assertEquals(List.of("25"), javaOnly.args());
        assertEquals("", UpdatePresentation.minecraftList(noLoader));
        assertEquals("batclient.update.screen.requirements_java",
                UpdatePresentation.requirements(new UpdateArtifact("c.jar", List.of("26.3"), "fabric",
                        "   ", 25, Map.of(), Map.of(), 10L, "/x", UpdateTestSupport.SHA256)).key());
    }

    @Test
    void downloadTextsFollowState() {
        assertEquals("batclient.update.screen.download", UpdatePresentation.downloadButton(null).key());
        assertEquals("batclient.update.screen.download",
                UpdatePresentation.downloadButton(UpdateDownloadState.idle()).key());
        assertEquals("batclient.update.download.downloading",
                UpdatePresentation.downloadButton(UpdateDownloadState.downloading("1.1.0", "a.jar", 10L)).key());
        assertEquals("batclient.update.download.open_folder", UpdatePresentation.downloadButton(
                UpdateDownloadState.done("1.1.0", "a.jar", java.nio.file.Path.of("a.jar"), 10L)).key());
        assertEquals("batclient.update.screen.download", UpdatePresentation.downloadButton(
                UpdateDownloadState.failed("1.1.0", "a.jar", 10L, UpdateDownloadState.Failure.NETWORK)).key());

        assertNull(UpdatePresentation.downloadDetail(null));
        assertNull(UpdatePresentation.downloadDetail(UpdateDownloadState.idle()));
        assertEquals("batclient.update.download.status.downloading",
                UpdatePresentation.downloadDetail(UpdateDownloadState.downloading("1.1.0", "a.jar", 10L)).key());
        assertEquals("batclient.update.download.status.done", UpdatePresentation.downloadDetail(
                UpdateDownloadState.done("1.1.0", "a.jar", java.nio.file.Path.of("a.jar"), 10L)).key());
        assertEquals("batclient.update.download.failure.checksum_mismatch", UpdatePresentation.downloadDetail(
                UpdateDownloadState.failed("1.1.0", "a.jar", 10L,
                        UpdateDownloadState.Failure.CHECKSUM_MISMATCH)).key());

        assertNull(UpdatePresentation.downloadPath(null));
        assertNull(UpdatePresentation.downloadPath(UpdateDownloadState.idle()));
        Line path = UpdatePresentation.downloadPath(
                UpdateDownloadState.done("1.1.0", "a.jar", java.nio.file.Path.of("updates", "a.jar"), 10L));
        assertNotNull(path);
        assertEquals("batclient.update.download.saved", path.key());
        assertEquals(List.of(java.nio.file.Path.of("updates", "a.jar").toString()), path.args());

        assertNull(UpdatePresentation.downloadHint(null));
        assertNull(UpdatePresentation.downloadHint(UpdateDownloadState.idle()));
        assertNull(UpdatePresentation.downloadHint(UpdateDownloadState.downloading("1.1.0", "a.jar", 10L)));
        assertEquals("batclient.update.download.hint", UpdatePresentation.downloadHint(
                UpdateDownloadState.done("1.1.0", "a.jar", java.nio.file.Path.of("a.jar"), 10L)).key());
        assertEquals("batclient.update.download.retry", UpdatePresentation.downloadHint(
                UpdateDownloadState.failed("1.1.0", "a.jar", 10L,
                        UpdateDownloadState.Failure.IO_ERROR)).key());

        assertNull(UpdatePresentation.downloadFailure(null));
        assertNull(UpdatePresentation.downloadFailure(UpdateDownloadState.Failure.NONE));
        for (UpdateDownloadState.Failure failure : UpdateDownloadState.Failure.values()) {
            if (failure == UpdateDownloadState.Failure.NONE) continue;
            Line line = UpdatePresentation.downloadFailure(failure);
            assertNotNull(line);
            assertTrue(line.key().startsWith("batclient.update.download.failure."), failure.name());
        }
    }

    @Test
    void versionBadgePrefixesInstalledVersionAndSkipsUnknown() {
        assertEquals("v1.0.6", UpdatePresentation.versionBadge("1.0.6"));
        assertEquals("v1.0.6", UpdatePresentation.versionBadge(" 1.0.6 "));
        assertEquals("", UpdatePresentation.versionBadge(null));
        assertEquals("", UpdatePresentation.versionBadge(""));
        assertEquals("", UpdatePresentation.versionBadge("   "));
    }

    @Test
    void dateFormattingIsStableAndNullSafe() {
        assertEquals("", UpdatePresentation.formatDate(null));
        assertEquals("05.03.2024", UpdatePresentation.formatDate(Instant.parse("2024-03-05T10:15:30Z")));
        assertEquals("", UpdatePresentation.formatDateTime(0L, ZoneOffset.UTC));
        assertEquals("", UpdatePresentation.formatDateTime(-10L, ZoneOffset.UTC));
        assertEquals("05.03.2024 10:05",
                UpdatePresentation.formatDateTime(Instant.parse("2024-03-05T10:05:59Z").toEpochMilli(), ZoneOffset.UTC));
        Line last = UpdatePresentation.lastCheck(10L, ZoneOffset.UTC);
        assertNotNull(last.args().get(0));
    }

    private static Line failure(UpdateFailure failure, long retryAfterMs) {
        return UpdatePresentation.failureDetail(
                snapshot(UpdateStatus.SERVICE_UNAVAILABLE, null, false, failure, retryAfterMs));
    }
}
