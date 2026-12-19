package com.wairesd.batmine.batclient.core.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wairesd.batmine.batclient.core.update.UpdateEvaluator.Outcome;
import com.wairesd.batmine.batclient.core.update.UpdateModels.UpdateArtifact;
import com.wairesd.batmine.batclient.core.update.UpdateModels.UpdateEnvironment;
import com.wairesd.batmine.batclient.core.update.UpdateModels.UpdateRelease;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class UpdateEvaluatorTest {

    private static UpdateArtifact art(String mc, String loader, String minLoader, int java, Map<String, String> deps) {
        return new UpdateArtifact("batclient-test+mc" + mc + ".jar", List.of(mc), loader, minLoader, java,
                deps, Map.of(), 1024L, "/api/client/download/1.1.0/file.jar", UpdateTestSupport.SHA256);
    }

    @Test
    void compatibleWhenAllRuntimeRequirementsMatch() {
        UpdateArtifact artifact = UpdateTestSupport.defaultArtifact();
        assertTrue(ArtifactCompatibility.isCompatible(artifact, UpdateTestSupport.env("1.0.1")));
    }

    @Test
    void rejectsWrongMinecraftLoaderJavaAndLoaderVersion() {
        UpdateEnvironment env = UpdateTestSupport.env("1.0.1");
        assertFalse(ArtifactCompatibility.isCompatible(art("26.3", "fabric", "0.19.2", 21, Map.of()), env));
        assertFalse(ArtifactCompatibility.isCompatible(art("1.21.11", "forge", "0.19.2", 21, Map.of()), env));
        assertFalse(ArtifactCompatibility.isCompatible(art("1.21.11", "fabric", "0.19.3", 21, Map.of()), env));
        assertFalse(ArtifactCompatibility.isCompatible(art("1.21.11", "fabric", "0.19.2", 25, Map.of()), env));
        assertTrue(ArtifactCompatibility.isCompatible(art("1.21.11", "Fabric", "0.19.1", 17, Map.of()), env));
        assertTrue(ArtifactCompatibility.isCompatible(art("1.21.11", "fabric", "0.19.2", 21, Map.of()),
                envWith("1.0.1", "1.21.11", "0.19.2", 25, Map.of("fabric-api", "0.141.3+1.21.11"))));
    }

    private static UpdateEnvironment envWith(String installed, String mc, String loader, int java, Map<String, String> mods) {
        return new UpdateEnvironment(installed, mc, loader, java, mods);
    }

    @Test
    void mandatoryDependenciesMustBeInstalledAndMatchRequirement() {
        UpdateEnvironment full = UpdateTestSupport.env("1.0.1");
        assertFalse(ArtifactCompatibility.isCompatible(
                art("1.21.11", "fabric", "0.19.2", 21, Map.of("fabric-api", "*")),
                envWith("1.0.1", "1.21.11", "0.19.2", 21, Map.of("fabricloader", "0.19.2"))));
        assertFalse(ArtifactCompatibility.isCompatible(
                art("1.21.11", "fabric", "0.19.2", 21, Map.of("fabric-api", ">=0.150.0")), full));
        assertTrue(ArtifactCompatibility.isCompatible(
                art("1.21.11", "fabric", "0.19.2", 21, Map.of("fabric-api", ">=0.120.0", "minecraft", "1.21.x")), full));
        assertFalse(ArtifactCompatibility.isCompatible(
                art("1.21.11", "fabric", "0.19.2", 21, Map.of("minecraft", ">=1.22.0")), full));
        assertFalse(ArtifactCompatibility.isCompatible(
                art("1.21.11", "fabric", "0.19.2", 21, Map.of("some-mod", "*")), full));
    }

    @Test
    void selectsFirstCompatibleArtifactAmongSeveral() {
        UpdateArtifact wrongMc = art("26.3", "fabric", "0.19.2", 21, Map.of());
        UpdateArtifact right = UpdateTestSupport.defaultArtifact();
        UpdateRelease release = new UpdateRelease("1.1.0", "t", "c", java.time.Instant.EPOCH, "stable",
                List.of(wrongMc, right));
        UpdateArtifact selected = ArtifactCompatibility.selectCompatible(release, UpdateTestSupport.env("1.0.1"));
        assertNotNull(selected);
        assertEquals(right.fileName(), selected.fileName());
        assertNull(ArtifactCompatibility.selectCompatible(
                new UpdateRelease("1.1.0", "t", "c", java.time.Instant.EPOCH, "stable", List.of(wrongMc)),
                UpdateTestSupport.env("1.0.1")));
    }

    @Test
    void newerStableCompatibleReleaseIsOffered() {
        UpdateEvaluator.Evaluation eval = UpdateEvaluator.evaluate(
                UpdateTestSupport.release("1.1.0"), UpdateTestSupport.env("1.0.1"));
        assertEquals(Outcome.UPDATE_AVAILABLE, eval.outcome());
        assertNotNull(eval.artifact());
        assertFalse(eval.installedNewer());
    }

    @Test
    void equalAndOlderReleasesNeverOfferDowngrade() {
        UpdateEvaluator.Evaluation equal = UpdateEvaluator.evaluate(
                UpdateTestSupport.release("1.0.1"), UpdateTestSupport.env("1.0.1"));
        assertEquals(Outcome.UP_TO_DATE, equal.outcome());
        assertFalse(equal.installedNewer());

        UpdateEvaluator.Evaluation older = UpdateEvaluator.evaluate(
                UpdateTestSupport.release("1.0.0"), UpdateTestSupport.env("1.2.0"));
        assertEquals(Outcome.UP_TO_DATE, older.outcome());
        assertTrue(older.installedNewer());
        assertNull(older.artifact());
    }

    @Test
    void stableReleaseSupersedesPrereleaseAndPrereleaseIsNotOfferedByDefault() {
        assertEquals(Outcome.UPDATE_AVAILABLE, UpdateEvaluator.evaluate(
                UpdateTestSupport.release("1.1.0"), UpdateTestSupport.env("1.1.0-rc.1")).outcome());

        UpdateRelease prerelease = UpdateTestSupport.release("1.2.0-beta.1", "prerelease");
        assertEquals(Outcome.NO_COMPATIBLE_RELEASE, UpdateEvaluator.evaluate(
                prerelease, UpdateTestSupport.env("1.0.1")).outcome());
    }

    @Test
    void rejectsIncompatibleBuildsMalformedInputsAndChannels() {
        UpdateArtifact wrongMc = art("26.3", "fabric", "0.19.2", 21, Map.of());
        UpdateRelease incompatible = UpdateTestSupport.release("1.1.0", "stable", wrongMc);
        assertEquals(Outcome.NO_COMPATIBLE_RELEASE, UpdateEvaluator.evaluate(
                incompatible, UpdateTestSupport.env("1.0.1")).outcome());

        assertEquals(Outcome.NO_COMPATIBLE_RELEASE, UpdateEvaluator.evaluate(
                UpdateTestSupport.release("1.1.0"), UpdateTestSupport.env("dev-build")).outcome());
        assertEquals(Outcome.NO_COMPATIBLE_RELEASE, UpdateEvaluator.evaluate(
                new UpdateRelease("bad", "t", "c", java.time.Instant.EPOCH, "stable",
                        List.of(UpdateTestSupport.defaultArtifact())), UpdateTestSupport.env("1.0.1")).outcome());
        assertEquals(Outcome.NO_COMPATIBLE_RELEASE, UpdateEvaluator.evaluate(null, UpdateTestSupport.env("1.0.1")).outcome());
    }

    @Test
    void matchingModIdsIsCaseInsensitiveThroughEnvironment() {
        Map<String, String> mods = new LinkedHashMap<>();
        mods.put("Fabric-API", "0.141.3+1.21.11");
        mods.put("fabricloader", "0.19.2");
        UpdateArtifact artifact = art("1.21.11", "fabric", "0.19.2", 21, Map.of("fabric-api", "*"));
        assertTrue(ArtifactCompatibility.isCompatible(artifact,
                envWith("1.0.1", "1.21.11", "0.19.2", 21, mods)));
    }
}
