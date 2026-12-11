package com.wairesd.batmine.batclient.core.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JsonFilesTest {

    @TempDir
    Path dir;

    @Test
    void roundTripsUtf8Content() throws IOException {
        Path target = dir.resolve("batclient.json");
        String content = "{ \"pingKeyword\": \"саб\" }";

        JsonFiles.writeAtomic(target, content);

        assertEquals(content, Files.readString(target, StandardCharsets.UTF_8));
    }

    @Test
    void createsMissingParentDirectories() throws IOException {
        Path target = dir.resolve("nested/deeper/batclient-chat.json");

        JsonFiles.writeAtomic(target, "{}");

        assertTrue(Files.isRegularFile(target));
    }

    @Test
    void leavesNoTemporaryFileBehind() throws IOException {
        Path target = dir.resolve("batclient.json");

        JsonFiles.writeAtomic(target, "{\"a\":1}");
        JsonFiles.writeAtomic(target, "{\"a\":2}");

        try (var files = Files.list(dir)) {
            assertTrue(files.noneMatch(p -> p.getFileName().toString().endsWith(".tmp")),
                    "остался временный файл после атомарной записи");
        }
    }

    @Test
    void overwritesExistingFile() throws IOException {
        Path target = dir.resolve("batclient.json");
        JsonFiles.writeAtomic(target, "{\"old\":true}");

        JsonFiles.writeAtomic(target, "{\"new\":true}");

        assertEquals("{\"new\":true}", Files.readString(target));
    }

    @Test
    void missingFileReadsAsNull() throws IOException {
        assertNull(JsonFiles.readOrNull(dir.resolve("absent.json")));
    }

    @Test
    void directoryIsNotTreatedAsFile() throws IOException {
        assertNull(JsonFiles.readOrNull(dir));
    }

    @Test
    void hasContentDistinguishesAbsentAndEmpty() throws IOException {
        Path absent = dir.resolve("absent.json");
        Path empty = dir.resolve("empty.json");
        Path filled = dir.resolve("filled.json");
        Files.writeString(empty, "");
        Files.writeString(filled, "{}");

        assertFalse(JsonFiles.hasContent(absent));
        assertFalse(JsonFiles.hasContent(empty));
        assertTrue(JsonFiles.hasContent(filled));
    }

    @Test
    void writeThroughRegularFileParentFailsLoudly() throws IOException {
        // Файл-родитель вместо каталога: ошибка должна долететь до вызывающего,
        // а не молча привести к потере настроек.
        Path blocker = dir.resolve("blocker");
        Files.writeString(blocker, "x");

        assertThrows(IOException.class, () -> JsonFiles.writeAtomic(blocker.resolve("child.json"), "{}"));
    }
}
