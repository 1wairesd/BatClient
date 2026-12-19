package com.wairesd.batmine.batclient.core.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.util.List;
import org.junit.jupiter.api.Test;

class UpdateMirrorAndUrlsTest {

    @Test
    void settingParsingIsCaseInsensitiveAndFallsBackToAuto() {
        assertEquals(UpdateMirror.AUTO, UpdateMirror.fromSetting(null));
        assertEquals(UpdateMirror.AUTO, UpdateMirror.fromSetting(""));
        assertEquals(UpdateMirror.AUTO, UpdateMirror.fromSetting("   "));
        assertEquals(UpdateMirror.AUTO, UpdateMirror.fromSetting("GARBAGE"));
        assertEquals(UpdateMirror.AUTO, UpdateMirror.fromSetting("http://evil.example"));
        assertEquals(UpdateMirror.GLOBAL, UpdateMirror.fromSetting("global"));
        assertEquals(UpdateMirror.GLOBAL, UpdateMirror.fromSetting("  GLOBAL  "));
        assertEquals(UpdateMirror.RU, UpdateMirror.fromSetting("Ru"));
        assertEquals(UpdateMirror.RU, UpdateMirror.fromSetting(" RU "));

        assertEquals(UpdateMirror.GLOBAL_ORIGIN, UpdateMirror.GLOBAL.origin());
        assertEquals(UpdateMirror.RU_ORIGIN, UpdateMirror.RU.origin());
        assertNull(UpdateMirror.AUTO.origin());
        assertEquals("AUTO", UpdateMirror.AUTO.settingName());
    }

    @Test
    void officialAllowlistIsStrict() {
        assertEquals(List.of("https://batmine.org", "https://ru.batmine.org"), UpdateMirror.OFFICIAL_ORIGINS);
        assertTrue(UpdateMirror.isOfficialOrigin("https://batmine.org"));
        assertTrue(UpdateMirror.isOfficialOrigin("https://ru.batmine.org"));
        assertFalse(UpdateMirror.isOfficialOrigin("https://batmine.org/"));
        assertFalse(UpdateMirror.isOfficialOrigin("http://batmine.org"));
        assertFalse(UpdateMirror.isOfficialOrigin("https://sub.batmine.org"));
        assertFalse(UpdateMirror.isOfficialOrigin("https://batmine.org.evil.example"));
        assertFalse(UpdateMirror.isOfficialOrigin("https://evil.example"));
        assertFalse(UpdateMirror.isOfficialOrigin(null));
    }

    @Test
    void concreteSettingAndOriginResolvers() {
        assertTrue(UpdateMirror.isConcreteSetting("GLOBAL"));
        assertTrue(UpdateMirror.isConcreteSetting(" ru "));
        assertFalse(UpdateMirror.isConcreteSetting("AUTO"));
        assertFalse(UpdateMirror.isConcreteSetting(null));
        assertFalse(UpdateMirror.isConcreteSetting(""));
        assertFalse(UpdateMirror.isConcreteSetting("garbage"));

        assertEquals(UpdateMirror.GLOBAL, UpdateMirror.forOrigin("https://batmine.org"));
        assertEquals(UpdateMirror.RU, UpdateMirror.forOrigin("https://ru.batmine.org"));
        assertNull(UpdateMirror.forOrigin("https://batmine.org/"));
        assertNull(UpdateMirror.forOrigin("https://evil.example"));
        assertNull(UpdateMirror.forOrigin(null));
    }

    @Test
    void detailsPageBuildsOfficialDeepLink() {
        assertEquals(
                URI.create("https://batmine.org/client/versions?version=1.1.0&minecraft=1.21.11"),
                UpdateUrls.detailsPage("https://batmine.org", "1.1.0", "1.21.11"));
        assertEquals(
                URI.create("https://ru.batmine.org/client/versions?version=1.1.0&minecraft=26.3"),
                UpdateUrls.detailsPage("https://ru.batmine.org", " 1.1.0 ", " 26.3 "));
        assertEquals(
                URI.create("https://batmine.org/client/versions?version=1.1.0%2Bbuild.1&minecraft=1.21.11"),
                UpdateUrls.detailsPage("https://batmine.org", "1.1.0+build.1", "1.21.11"));
        assertEquals(
                URI.create("https://batmine.org/client/versions?version=1.2.0-rc.1&minecraft=1.21.11"),
                UpdateUrls.detailsPage("https://batmine.org", "1.2.0-rc.1", "1.21.11"));
    }

    @Test
    void detailsPageRejectsUntrustedInputs() {
        String[] badOrigins = {
                null, "", "http://batmine.org", "https://batmine.org/", "https://evil.example",
                "https://batmine.org.evil.example", "https://ru.batmine.org/path"
        };
        for (String origin : badOrigins) {
            assertThrows(IllegalArgumentException.class,
                    () -> UpdateUrls.detailsPage(origin, "1.1.0", "1.21.11"), "origin=" + origin);
        }
        String[] badVersions = { null, "", "1.2", "v1.2.3", "01.2.3", "../1.1.0", "1.1.0/../../evil" };
        for (String version : badVersions) {
            assertThrows(IllegalArgumentException.class,
                    () -> UpdateUrls.detailsPage("https://batmine.org", version, "1.21.11"), "version=" + version);
        }
        String[] badMinecraft = { null, "", "  ", "1.21/11", "1.21 11", "../26.3", "x".repeat(40) };
        for (String mc : badMinecraft) {
            assertThrows(IllegalArgumentException.class,
                    () -> UpdateUrls.detailsPage("https://batmine.org", "1.1.0", mc), "mc=" + mc);
        }
    }

    @Test
    void artifactDownloadBuildsDirectJarLinkOnOfficialOrigin() {
        String path = "/api/client/download/1.1.0/batclient-1.1.0%2Bmc1.21.11.jar";
        assertEquals(URI.create("https://batmine.org" + path),
                UpdateUrls.artifactDownload("https://batmine.org", path));
        assertEquals(URI.create("https://ru.batmine.org" + path),
                UpdateUrls.artifactDownload("https://ru.batmine.org", path));

        String[] badOrigins = {
                null, "", "http://batmine.org", "https://batmine.org/", "https://evil.example",
                "https://batmine.org.evil.example", "https://ru.batmine.org/path"
        };
        for (String origin : badOrigins) {
            assertThrows(IllegalArgumentException.class,
                    () -> UpdateUrls.artifactDownload(origin, path), "origin=" + origin);
        }
        String[] badPaths = {
                null, "", "https://evil.example/a.jar", "//evil.example/a.jar", "/api/client/download/1.1.0/../../x",
                "/api/client/download/1.1.0/%2e%2e/x", "/api/client/download/1.1.0/a.jar?x=1",
                "/api/other/download/1.1.0/a.jar", "/api/client/download/"
        };
        for (String bad : badPaths) {
            assertThrows(IllegalArgumentException.class,
                    () -> UpdateUrls.artifactDownload("https://batmine.org", bad), "url=" + bad);
        }
    }
}
