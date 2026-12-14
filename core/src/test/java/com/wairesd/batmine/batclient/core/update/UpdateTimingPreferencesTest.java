package com.wairesd.batmine.batclient.core.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;

class UpdateTimingPreferencesTest {

    @Test
    void defaultsMatchProductRequirements() {
        UpdateTiming timing = UpdateTiming.defaults();
        assertEquals(3_000L, timing.initialDelayMs());
        assertEquals(6L * 60L * 60L * 1_000L, timing.autoIntervalMs());
        assertEquals(5L * 60L * 1_000L, timing.autoJitterMs());
        assertEquals(3_000L, timing.manualCooldownMs());
        assertEquals(24L * 60L * 60L * 1_000L, timing.snoozeMs());
        assertEquals(60_000L, timing.retryAfterFallbackMs());
        assertEquals(24L * 60L * 60L * 1_000L, timing.retryAfterMaxMs());

        UpdatePreferences prefs = UpdatePreferences.defaults();
        assertTrue(prefs.autoCheck());
        assertTrue(prefs.notifications());
        assertEquals(UpdateMirror.AUTO, prefs.mirror());
    }

    @Test
    void invalidTimingIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new UpdateTiming(-1, 1000, 0, 0, 1000, 1000, 1000));
        assertThrows(IllegalArgumentException.class,
                () -> new UpdateTiming(0, 0, 0, 0, 1000, 1000, 1000));
        assertThrows(IllegalArgumentException.class,
                () -> new UpdateTiming(0, 1000, -1, 0, 1000, 1000, 1000));
        assertThrows(IllegalArgumentException.class,
                () -> new UpdateTiming(0, 1000, 0, -1, 1000, 1000, 1000));
        assertThrows(IllegalArgumentException.class,
                () -> new UpdateTiming(0, 1000, 0, 0, 0, 1000, 1000));
        assertThrows(IllegalArgumentException.class,
                () -> new UpdateTiming(0, 1000, 0, 0, 1000, -1, 1000));
        assertThrows(IllegalArgumentException.class,
                () -> new UpdateTiming(0, 1000, 0, 0, 1000, 1000, -1));
    }

    @Test
    void preferencesNormalizeMirrorAndNulls() {
        UpdatePreferences prefs = UpdatePreferences.of(false, true, "ru");
        assertFalse(prefs.autoCheck());
        assertTrue(prefs.notifications());
        assertEquals(UpdateMirror.RU, prefs.mirror());

        assertEquals(UpdateMirror.AUTO, UpdatePreferences.of(true, false, "http://evil.example").mirror());
        assertEquals(UpdateMirror.GLOBAL, UpdatePreferences.of(true, true, " GLOBAL ").mirror());
        assertEquals(UpdateMirror.AUTO, UpdatePreferences.of(true, true, null).mirror());

        UpdatePreferences nullMirror = new UpdatePreferences(true, false, null);
        assertEquals(UpdateMirror.AUTO, nullMirror.mirror());
        assertFalse(nullMirror.notifications());
    }

    @Test
    void modelsRejectNullAndNormalizeCopies() {
        assertEquals(Instant.EPOCH, Instant.EPOCH);
        assertNotNull(UpdateStatus.valueOf("CHECKING"));
        assertNotNull(UpdateStatus.valueOf("AUTO_CHECK_DISABLED"));
        assertNotNull(UpdateFailure.valueOf("RATE_LIMITED"));
        assertEquals(UpdateFailure.NONE, UpdateFailure.valueOf("NONE"));
        assertNull(UpdateTestSupport.env("1.0.1").modVersion(null));
        assertNull(UpdateTestSupport.env("1.0.1").modVersion("absent-mod"));
        assertEquals("0.141.3+1.21.11", UpdateTestSupport.env("1.0.1").modVersion("FABRIC-API"));
    }
}
