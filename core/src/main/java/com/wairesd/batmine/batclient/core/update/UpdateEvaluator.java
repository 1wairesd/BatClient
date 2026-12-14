package com.wairesd.batmine.batclient.core.update;

import com.wairesd.batmine.batclient.core.update.UpdateModels.UpdateArtifact;
import com.wairesd.batmine.batclient.core.update.UpdateModels.UpdateEnvironment;
import com.wairesd.batmine.batclient.core.update.UpdateModels.UpdateRelease;
import java.util.Locale;

/**
 * Решение по релизу: обновление доступно, уже установлено, установлено новее
 * опубликованного или совместимой сборки нет. Понижение версии не предлагается.
 */
public final class UpdateEvaluator {

    private UpdateEvaluator() {}

    public enum Outcome {
        UP_TO_DATE,
        UPDATE_AVAILABLE,
        NO_COMPATIBLE_RELEASE
    }

    public record Evaluation(Outcome outcome, UpdateArtifact artifact, boolean installedNewer) {}

    public static Evaluation evaluate(UpdateRelease release, UpdateEnvironment env) {
        if (release == null || env == null) {
            return new Evaluation(Outcome.NO_COMPATIBLE_RELEASE, null, false);
        }
        SemVer installed = SemVer.tryParse(env.installedVersion());
        SemVer candidate = SemVer.tryParse(release.version());
        if (installed == null || candidate == null) {
            return new Evaluation(Outcome.NO_COMPATIBLE_RELEASE, null, false);
        }
        int cmp = candidate.compareTo(installed);
        if (cmp <= 0) {
            return new Evaluation(Outcome.UP_TO_DATE, null, cmp < 0);
        }
        // По умолчанию только стабильный канал: prerelease не предлагаем.
        if (release.channel() == null || !release.channel().trim().toLowerCase(Locale.ROOT).equals("stable")) {
            return new Evaluation(Outcome.NO_COMPATIBLE_RELEASE, null, false);
        }
        UpdateArtifact artifact = ArtifactCompatibility.selectCompatible(release, env);
        if (artifact == null) {
            return new Evaluation(Outcome.NO_COMPATIBLE_RELEASE, null, false);
        }
        return new Evaluation(Outcome.UPDATE_AVAILABLE, artifact, false);
    }
}
