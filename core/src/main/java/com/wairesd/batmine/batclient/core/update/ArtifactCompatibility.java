package com.wairesd.batmine.batclient.core.update;

import com.wairesd.batmine.batclient.core.update.UpdateModels.UpdateArtifact;
import com.wairesd.batmine.batclient.core.update.UpdateModels.UpdateEnvironment;
import com.wairesd.batmine.batclient.core.update.UpdateModels.UpdateRelease;
import java.util.Locale;

/**
 * Совместимость артефакта с реальным окружением: Minecraft, загрузчик, Java,
 * обязательные зависимости. Неизвестная версия никогда не считается совместимой.
 */
public final class ArtifactCompatibility {

    private ArtifactCompatibility() {}

    public static boolean isCompatible(UpdateArtifact artifact, UpdateEnvironment env) {
        if (artifact == null || env == null) return false;
        if (env.minecraftVersion() == null || env.minecraftVersion().isBlank()) return false;
        if (!artifact.supportsMinecraft(env.minecraftVersion().trim())) return false;
        if (artifact.loader() == null || !artifact.loader().trim().equalsIgnoreCase("fabric")) return false;
        if (artifact.javaMajor() <= 0 || artifact.javaMajor() > env.javaMajor()) return false;

        SemVer minLoader = SemVer.tryParse(artifact.minimumLoaderVersion());
        SemVer installedLoader = SemVer.tryParse(env.fabricLoaderVersion());
        if (minLoader == null || installedLoader == null || installedLoader.compareTo(minLoader) < 0) {
            return false;
        }

        for (var dep : artifact.dependencies().entrySet()) {
            String modId = dep.getKey();
            String requirementRaw = dep.getValue();
            String installed;
            String id = modId == null ? "" : modId.trim().toLowerCase(Locale.ROOT);
            switch (id) {
                case "minecraft" -> installed = env.minecraftVersion();
                case "fabricloader", "fabric-loader" -> installed = env.fabricLoaderVersion();
                default -> installed = env.modVersion(modId);
            }
            if (installed == null) return false;
            VersionRequirement requirement = VersionRequirement.parse(requirementRaw);
            if (!requirement.matches(installed)) return false;
        }
        return true;
    }

    /** Первый совместимый артефакт в порядке объявления; {@code null}, если такого нет. */
    public static UpdateArtifact selectCompatible(UpdateRelease release, UpdateEnvironment env) {
        if (release == null || env == null) return null;
        for (UpdateArtifact artifact : release.artifacts()) {
            if (isCompatible(artifact, env)) return artifact;
        }
        return null;
    }
}
