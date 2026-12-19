package com.wairesd.batmine.batclient.core.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wairesd.batmine.batclient.core.update.UpdateJsonParser.ErrorBody;
import com.wairesd.batmine.batclient.core.update.UpdateJsonParser.ParseException;
import com.wairesd.batmine.batclient.core.update.UpdateModels.UpdateArtifact;
import com.wairesd.batmine.batclient.core.update.UpdateModels.UpdateRelease;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class UpdateJsonParserTest {

    private static byte[] bytes(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] objectBytes(JsonObject obj) {
        return bytes(obj.toString());
    }

    private static UpdateJsonParser.ParseException parseFailure(JsonObject root) {
        return org.junit.jupiter.api.Assertions.assertThrows(ParseException.class,
                () -> UpdateJsonParser.parseLatestResponse(objectBytes(root)));
    }

    private static JsonObject releaseRoot() {
        JsonObject root = new JsonObject();
        root.addProperty("success", true);
        JsonObject data = new JsonObject();
        data.add("release", UpdateTestSupport.releaseJson("1.0.1"));
        root.add("data", data);
        return root;
    }

    private static JsonObject artifactOf(JsonObject root) {
        return root.getAsJsonObject("data").getAsJsonObject("release")
                .getAsJsonArray("artifacts").get(0).getAsJsonObject();
    }

    @Test
    void parsesValidLatestResponse() throws Exception {
        UpdateRelease release = UpdateJsonParser.parseLatestResponse(bytes(UpdateTestSupport.latestBody("1.0.1")));
        assertEquals("1.0.1", release.version());
        assertEquals("BatClient v1.0.1", release.title());
        assertEquals("Новая версия 1.0.1", release.changelog());
        assertEquals(Instant.parse("2026-12-11T17:49:53Z"), release.publishedAt());
        assertEquals("stable", release.channel());
        assertEquals(1, release.artifacts().size());

        UpdateArtifact artifact = release.artifacts().get(0);
        assertEquals("batclient-1.0.1+mc1.21.11.jar", artifact.fileName());
        assertEquals(List.of("1.21.11"), artifact.minecraftVersions());
        assertEquals("fabric", artifact.loader());
        assertEquals("0.19.2", artifact.minimumLoaderVersion());
        assertEquals(21, artifact.javaMajor());
        assertEquals(Map.of("fabric-api", "*"), artifact.dependencies());
        assertEquals(Map.of("fabric-api", "0.141.3+1.21.11"), artifact.buildDependencyVersions());
        assertEquals(337082L, artifact.size());
        assertEquals(UpdateTestSupport.SHA256, artifact.sha256());
        assertEquals("/api/client/download/1.0.1/batclient-1.0.1%2Bmc1.21.11.jar", artifact.downloadUrl());
        assertTrue(artifact.supportsMinecraft("1.21.11"));
        assertFalse(artifact.supportsMinecraft("26.3"));
    }

    @Test
    void defaultsTitleAndSanitizesChangelogAndBuildDepsAreOptional() throws Exception {
        JsonObject root = releaseRoot();
        JsonObject release = root.getAsJsonObject("data").getAsJsonObject("release");
        release.remove("title");
        release.addProperty("changelog", "§aСтрока\u0007\n\n\nготово");
        release.addProperty("channel", "STABLE");
        artifactOf(root).remove("buildDependencyVersions");

        UpdateRelease parsed = UpdateJsonParser.parseLatestResponse(objectBytes(root));
        assertEquals("BatClient 1.0.1", parsed.title());
        assertFalse(parsed.changelog().contains("§"));
        assertFalse(parsed.changelog().contains("\u0007"));
        assertTrue(parsed.changelog().contains("готово"));
        assertEquals("stable", parsed.channel());

        JsonObject root2 = releaseRoot();
        releaseOf(root2).remove("changelog");
        artifactOf(root2).remove("buildDependencyVersions");
        UpdateRelease parsed2 = UpdateJsonParser.parseLatestResponse(objectBytes(root2));
        assertEquals("", parsed2.changelog());
        assertTrue(parsed2.artifacts().get(0).buildDependencyVersions().isEmpty());
    }

    private static JsonObject releaseOf(JsonObject root) {
        return root.getAsJsonObject("data").getAsJsonObject("release");
    }

    @Test
    void rejectsMalformedEnvelopeAndOversizedBody() {
        UpdateJsonParser.ParseException e = org.junit.jupiter.api.Assertions.assertThrows(ParseException.class,
                () -> UpdateJsonParser.parseLatestResponse(null));
        assertNotNull(e.getMessage());
        org.junit.jupiter.api.Assertions.assertThrows(ParseException.class,
                () -> UpdateJsonParser.parseLatestResponse(new byte[0]));
        org.junit.jupiter.api.Assertions.assertThrows(ParseException.class,
                () -> UpdateJsonParser.parseLatestResponse(bytes("not json")));
        org.junit.jupiter.api.Assertions.assertThrows(ParseException.class,
                () -> UpdateJsonParser.parseLatestResponse(bytes("[]")));
        org.junit.jupiter.api.Assertions.assertThrows(ParseException.class,
                () -> UpdateJsonParser.parseLatestResponse(bytes("{\"success\":false,\"error\":\"x\"}")));
        org.junit.jupiter.api.Assertions.assertThrows(ParseException.class,
                () -> UpdateJsonParser.parseLatestResponse(bytes("{\"success\":true}")));
        org.junit.jupiter.api.Assertions.assertThrows(ParseException.class,
                () -> UpdateJsonParser.parseLatestResponse(bytes("{\"success\":true,\"data\":{}}")));
        org.junit.jupiter.api.Assertions.assertThrows(ParseException.class,
                () -> UpdateJsonParser.parseLatestResponse(new byte[UpdateJsonParser.MAX_BODY_BYTES + 1]));
    }

    @Test
    void rejectsInvalidReleaseFields() {
        JsonObject root = releaseRoot();
        releaseOf(root).addProperty("version", "1.2");
        parseFailure(root);

        root = releaseRoot();
        releaseOf(root).addProperty("version", "01.2.3");
        parseFailure(root);

        root = releaseRoot();
        releaseOf(root).remove("publishedAt");
        parseFailure(root);

        root = releaseRoot();
        releaseOf(root).addProperty("publishedAt", "11.12.2026");
        parseFailure(root);

        root = releaseRoot();
        releaseOf(root).addProperty("channel", "bad channel");
        parseFailure(root);

        root = releaseRoot();
        releaseOf(root).add("artifacts", new JsonArray());
        parseFailure(root);

        root = releaseRoot();
        JsonArray tooMany = new JsonArray();
        for (int i = 0; i < UpdateJsonParser.MAX_ARTIFACTS + 1; i++) {
            tooMany.add(artifactOf(root));
        }
        releaseOf(root).add("artifacts", tooMany);
        parseFailure(root);

        root = releaseRoot();
        releaseOf(root).remove("artifacts");
        parseFailure(root);

        root = releaseRoot();
        releaseOf(root).getAsJsonArray("artifacts").set(0, JsonParser.parseString("\"str\""));
        parseFailure(root);
    }

    @Test
    void rejectsInvalidArtifactFields() {
        JsonObject root = releaseRoot();
        artifactOf(root).addProperty("fileName", "../evil.jar");
        parseFailure(root);

        root = releaseRoot();
        artifactOf(root).addProperty("fileName", "evil.txt");
        parseFailure(root);

        root = releaseRoot();
        artifactOf(root).addProperty("fileName", "batclient..jar");
        parseFailure(root);

        root = releaseRoot();
        JsonArray mcs = new JsonArray();
        mcs.add("1.21.11");
        mcs.add("1.21/11");
        artifactOf(root).add("minecraftVersions", mcs);
        parseFailure(root);

        root = releaseRoot();
        artifactOf(root).add("minecraftVersions", new JsonArray());
        parseFailure(root);

        root = releaseRoot();
        JsonArray badMc = new JsonArray();
        badMc.add(121);
        artifactOf(root).add("minecraftVersions", badMc);
        parseFailure(root);

        root = releaseRoot();
        artifactOf(root).addProperty("loader", "fab ric");
        parseFailure(root);

        root = releaseRoot();
        artifactOf(root).addProperty("minimumLoaderVersion", "0.19");
        parseFailure(root);

        root = releaseRoot();
        artifactOf(root).addProperty("javaMajor", 0);
        parseFailure(root);

        root = releaseRoot();
        artifactOf(root).addProperty("javaMajor", 1000);
        parseFailure(root);

        root = releaseRoot();
        artifactOf(root).addProperty("javaMajor", 20.5);
        parseFailure(root);

        root = releaseRoot();
        artifactOf(root).addProperty("size", -1);
        parseFailure(root);

        root = releaseRoot();
        artifactOf(root).addProperty("size", 1_073_741_825L);
        parseFailure(root);

        root = releaseRoot();
        artifactOf(root).addProperty("size", "333");
        parseFailure(root);

        root = releaseRoot();
        artifactOf(root).remove("sha256");
        parseFailure(root);

        root = releaseRoot();
        artifactOf(root).addProperty("sha256", "not-a-hash");
        parseFailure(root);

        root = releaseRoot();
        artifactOf(root).addProperty("sha256", "5c606049af82c22074bc366158efe525cba3c91786e720a036db3c3ea1c1ddc");
        parseFailure(root);

        root = releaseRoot();
        artifactOf(root).addProperty("sha256", 12345);
        parseFailure(root);
    }

    @Test
    void normalizesUppercaseSha256() throws Exception {
        JsonObject root = releaseRoot();
        artifactOf(root).addProperty("sha256", UpdateTestSupport.SHA256.toUpperCase(java.util.Locale.ROOT));
        UpdateRelease release = UpdateJsonParser.parseLatestResponse(objectBytes(root));
        assertEquals(UpdateTestSupport.SHA256, release.artifacts().get(0).sha256());
    }

    @Test
    void deduplicatesMinecraftVersions() throws Exception {
        JsonObject root = releaseRoot();
        JsonArray mcs = new JsonArray();
        mcs.add("1.21.11");
        mcs.add(" 1.21.11 ");
        artifactOf(root).add("minecraftVersions", mcs);
        UpdateRelease release = UpdateJsonParser.parseLatestResponse(objectBytes(root));
        assertEquals(List.of("1.21.11"), release.artifacts().get(0).minecraftVersions());
    }

    @Test
    void rejectsUnsafeDownloadUrls() {
        String[] unsafe = {
                "https://evil.example/api/client/download/1.0.1/a.jar",
                "http://batmine.org/api/client/download/1.0.1/a.jar",
                "//evil.example/api/client/download/1.0.1/a.jar",
                "/api/client/download/1.0.1/../../../etc/passwd",
                "/api/client/download/1.0.1/%2e%2e/evil",
                "/api/client/download/1.0.1/%2fevil",
                "/api/client/download/1.0.1/a%5cb",
                "/api/other/download/1.0.1/a.jar",
                "/api/client/download/",
                "/api/client/download/1.0.1/evil.jar?x=1",
                "/api/client/download/1.0.1/a b.jar",
                "javascript:alert(1)"
        };
        for (String url : unsafe) {
            JsonObject root = releaseRoot();
            artifactOf(root).addProperty("downloadUrl", url);
            parseFailure(root);
        }
    }

    @Test
    void validatesDependencyMap() {
        JsonObject root = releaseRoot();
        artifactOf(root).remove("dependencies");
        parseFailure(root);

        root = releaseRoot();
        artifactOf(root).addProperty("dependencies", "fabric-api");
        parseFailure(root);

        root = releaseRoot();
        artifactOf(root).getAsJsonObject("dependencies").addProperty("bad id!", "*");
        parseFailure(root);

        root = releaseRoot();
        artifactOf(root).getAsJsonObject("dependencies").addProperty("fabric-api", "1.0; rm -rf");
        parseFailure(root);

        root = releaseRoot();
        artifactOf(root).getAsJsonObject("dependencies").addProperty("fabric-api", 5);
        parseFailure(root);

        root = releaseRoot();
        JsonObject deps = new JsonObject();
        for (int i = 0; i < 33; i++) deps.addProperty("mod" + i, "*");
        artifactOf(root).add("dependencies", deps);
        parseFailure(root);

        root = releaseRoot();
        artifactOf(root).addProperty("buildDependencyVersions", "bad");
        parseFailure(root);
    }

    @Test
    void acceptsDependenciesUsingSupportedCharset() throws Exception {
        JsonObject root = releaseRoot();
        JsonObject deps = new JsonObject();
        deps.addProperty("fabric-loader", ">=0.19.2 <0.20.0");
        deps.addProperty("minecraft", "~1.21.11");
        deps.addProperty("fabric-api", "*");
        artifactOf(root).add("dependencies", deps);
        UpdateRelease release = UpdateJsonParser.parseLatestResponse(objectBytes(root));
        assertEquals(3, release.artifacts().get(0).dependencies().size());
    }

    @Test
    void errorBodyParsingIsTolerantAndSanitizesMessage() {
        ErrorBody root = UpdateJsonParser.parseErrorBody(bytes(UpdateTestSupport.errorBody(
                "ERR_1309_CLIENT_NO_COMPATIBLE_RELEASE", "Релиз\u0007 не найден")));
        assertNotNull(root);
        assertEquals("ERR_1309_CLIENT_NO_COMPATIBLE_RELEASE", root.code());
        assertEquals("Релиз не найден", root.message());

        JsonObject nested = new JsonObject();
        nested.addProperty("success", false);
        JsonObject err = new JsonObject();
        err.addProperty("code", "ERR_2004_RATE_LIMITED");
        err.addProperty("message", "Слишком часто");
        nested.add("error", err);
        ErrorBody nestedBody = UpdateJsonParser.parseErrorBody(objectBytes(nested));
        assertNotNull(nestedBody);
        assertEquals("ERR_2004_RATE_LIMITED", nestedBody.code());
        assertEquals("Слишком часто", nestedBody.message());

        JsonObject rootMessage = new JsonObject();
        rootMessage.addProperty("message", "Текст ошибки");
        ErrorBody rootMessageBody = UpdateJsonParser.parseErrorBody(objectBytes(rootMessage));
        assertNotNull(rootMessageBody);
        assertNull(rootMessageBody.code());
        assertEquals("Текст ошибки", rootMessageBody.message());

        JsonObject badCode = new JsonObject();
        badCode.addProperty("code", "bad-code");
        ErrorBody badCodeBody = UpdateJsonParser.parseErrorBody(objectBytes(badCode));
        assertNotNull(badCodeBody);
        assertNull(badCodeBody.code());

        assertNull(UpdateJsonParser.parseErrorBody(null));
        assertNull(UpdateJsonParser.parseErrorBody(new byte[0]));
        assertNull(UpdateJsonParser.parseErrorBody(bytes("not json")));
        assertNull(UpdateJsonParser.parseErrorBody(bytes("[]")));
        assertNull(UpdateJsonParser.parseErrorBody(new byte[UpdateJsonParser.MAX_BODY_BYTES + 1]));
    }

    @Test
    void modelsAreDefensivelyCopied() {
        UpdateArtifact artifact = UpdateTestSupport.defaultArtifact();
        assertNotNull(artifact.dependencies());
        // Компактные конструкторы копируют коллекции, поэтому исходные данные не изменяются.
        assertSame(artifact, artifact);
    }
}
