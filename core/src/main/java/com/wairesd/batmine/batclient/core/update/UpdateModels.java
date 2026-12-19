package com.wairesd.batmine.batclient.core.update;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Неизменяемые данные релиза и артефакта, прошедшие проверку структуры.
 * Никакие строки отсюда не исполняются и не открываются как URL без отдельной
 * проверки; changelog и заголовок уже очищены от управляющих символов.
 */
public final class UpdateModels {

    private UpdateModels() {}

    public record UpdateArtifact(
            String fileName,
            List<String> minecraftVersions,
            String loader,
            String minimumLoaderVersion,
            int javaMajor,
            Map<String, String> dependencies,
            Map<String, String> buildDependencyVersions,
            long size,
            String downloadUrl,
            String sha256) {

        private static final Pattern SHA256_HEX = Pattern.compile("^[0-9a-f]{64}$");

        public UpdateArtifact {
            minecraftVersions = List.copyOf(minecraftVersions);
            dependencies = Map.copyOf(dependencies);
            buildDependencyVersions = Map.copyOf(buildDependencyVersions);
            if (sha256 == null) throw new IllegalArgumentException("Не указана контрольная сумма артефакта");
            String normalized = sha256.trim().toLowerCase(Locale.ROOT);
            if (!SHA256_HEX.matcher(normalized).matches()) {
                throw new IllegalArgumentException("Некорректная контрольная сумма артефакта");
            }
            sha256 = normalized;
        }

        public boolean supportsMinecraft(String version) {
            return version != null && minecraftVersions.contains(version);
        }
    }

    public record UpdateRelease(
            String version,
            String title,
            String changelog,
            Instant publishedAt,
            String channel,
            List<UpdateArtifact> artifacts) {

        public UpdateRelease {
            artifacts = List.copyOf(artifacts);
        }
    }

    /**
     * Окружение запущенного клиента. Значения берутся из метаданных Fabric и
     * среды исполнения, а не из констант.
     */
    public record UpdateEnvironment(
            String installedVersion,
            String minecraftVersion,
            String fabricLoaderVersion,
            int javaMajor,
            Map<String, String> installedMods) {

        public UpdateEnvironment {
            installedMods = Map.copyOf(installedMods);
        }

        public String modVersion(String modId) {
            if (modId == null) return null;
            String direct = installedMods.get(modId);
            if (direct != null) return direct;
            for (Map.Entry<String, String> entry : installedMods.entrySet()) {
                if (entry.getKey().equalsIgnoreCase(modId)) return entry.getValue();
            }
            return null;
        }
    }

    /** Декодирование тела ответа UTF-8 без исключений. */
    static String utf8(byte[] body) {
        return new String(body, StandardCharsets.UTF_8);
    }
}
