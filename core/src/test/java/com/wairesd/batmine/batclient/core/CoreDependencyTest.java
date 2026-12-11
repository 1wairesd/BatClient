package com.wairesd.batmine.batclient.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Механический страж архитектурной границы.
 *
 * <p>{@code core} — платформо-независимое ядро: оно должно компилироваться и
 * тестироваться без Minecraft. Единственный способ это гарантировать при
 * общей исходной директории — проверять импорты, потому что Gradle не может
 * дать {@code core} отдельный classpath без изменения контракта релизного JAR.
 */
class CoreDependencyTest {

    /** Префиксы, появление которых в {@code core} ломает платформо-независимость. */
    private static final List<String> FORBIDDEN = List.of(
            "net.minecraft.",
            "net.fabricmc.",
            "org.lwjgl.",
            "org.spongepowered.asm.",
            "com.mojang.",
            "it.unimi.dsi."
    );

    @Test
    @DisplayName("core не импортирует Minecraft, Fabric, LWJGL и Mixin")
    void coreHasNoPlatformImports() throws IOException {
        Path src = coreSourceDir();
        List<String> violations = new ArrayList<>();

        try (Stream<Path> files = Files.walk(src)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    String trimmed = line.trim();
                    if (!trimmed.startsWith("import")) continue;
                    String imported = trimmed
                            .replace("import", "")
                            .replace("static", "")
                            .trim();
                    if (imported.endsWith(";")) {
                        imported = imported.substring(0, imported.length() - 1).trim();
                    }
                    for (String forbidden : FORBIDDEN) {
                        if (imported.startsWith(forbidden)) {
                            violations.add(src.relativize(file) + " -> " + imported);
                        }
                    }
                }
            }
        }

        assertTrue(violations.isEmpty(),
                "core нарушает платформо-независимость:" + System.lineSeparator()
                        + String.join(System.lineSeparator(), violations));
    }

    @Test
    @DisplayName("gradle-проводка core указывает на существующую директорию")
    void coreSourceDirectoryIsWired() {
        assertTrue(Files.isDirectory(coreSourceDir()),
                "Системное свойство batclient.core.srcDir должно указывать на исходники core; "
                        + "проверьте srcDir в build.gradle");
    }

    @Test
    @DisplayName("в ядре есть хотя бы один исходник (защита от пустого гейта)")
    void coreIsNotEmpty() throws IOException {
        Path src = coreSourceDir();
        try (Stream<Path> files = Files.walk(src)) {
            assertFalse(files.filter(p -> p.toString().endsWith(".java")).findAny().isEmpty(),
                    "core/src/main/java пуст — граница нечем проверять");
        }
    }

    private static Path coreSourceDir() {
        String value = System.getProperty("batclient.core.srcDir");
        assertTrue(value != null && !value.isBlank(),
                "batclient.core.srcDir не задан — потеряна проводка общего ядра в build.gradle");
        return Path.of(value);
    }
}
