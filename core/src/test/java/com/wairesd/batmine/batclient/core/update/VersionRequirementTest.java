package com.wairesd.batmine.batclient.core.update;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class VersionRequirementTest {

    @Test
    void wildcardAndEmptyAcceptEverythingValid() {
        assertTrue(VersionRequirement.parse("*").isAny());
        assertTrue(VersionRequirement.parse("  ").isAny());
        assertTrue(VersionRequirement.parse(null).isAny());
        assertTrue(VersionRequirement.parse("*").matches("0.141.3+1.21.11"));
        assertTrue(VersionRequirement.parse("*").matches("garbage"));
    }

    @Test
    void exactVersionIgnoresBuildMetadataButNotCore() {
        VersionRequirement exact = VersionRequirement.parse("0.141.3+1.21.11");
        assertTrue(exact.matches("0.141.3+1.21.11"));
        assertTrue(exact.matches("0.141.3"));
        assertFalse(exact.matches("0.141.4"));
        assertFalse(exact.matches("0.141.3-beta.1"));
    }

    @Test
    void comparisonOperatorsAndRanges() {
        VersionRequirement min = VersionRequirement.parse(">=0.19.2");
        assertTrue(min.matches("0.19.2"));
        assertTrue(min.matches("0.20.0"));
        assertTrue(min.matches("1.0.0"));
        assertFalse(min.matches("0.19.1"));
        assertFalse(min.matches("0.19.2-rc.1"));

        VersionRequirement range = VersionRequirement.parse(">=0.19.2 <0.20.0");
        assertTrue(range.matches("0.19.2"));
        assertTrue(range.matches("0.19.99"));
        assertFalse(range.matches("0.20.0"));
        assertFalse(range.matches("0.19.2-alpha"));

        assertTrue(VersionRequirement.parse("<0.20.0").matches("0.19.9"));
        assertFalse(VersionRequirement.parse("<0.20.0").matches("0.20.0"));
        assertTrue(VersionRequirement.parse(">1.0.0").matches("1.0.1"));
        assertFalse(VersionRequirement.parse(">1.0.0").matches("1.0.0"));
        assertTrue(VersionRequirement.parse("<=1.0.0").matches("1.0.0"));
        assertTrue(VersionRequirement.parse("=1.0.0").matches("1.0.0+meta"));
        assertTrue(VersionRequirement.parse("1.0.0, >=1.0.0").matches("1.0.0"));
    }

    @Test
    void tildeAndCaretRanges() {
        VersionRequirement tilde = VersionRequirement.parse("~0.19.2");
        assertTrue(tilde.matches("0.19.2"));
        assertTrue(tilde.matches("0.19.9"));
        assertFalse(tilde.matches("0.20.0"));
        assertFalse(tilde.matches("0.19.1"));

        VersionRequirement caretMajor = VersionRequirement.parse("^1.2.3");
        assertTrue(caretMajor.matches("1.2.3"));
        assertTrue(caretMajor.matches("1.9.9"));
        assertFalse(caretMajor.matches("2.0.0"));
        assertFalse(caretMajor.matches("1.2.2"));

        VersionRequirement caretZeroMinor = VersionRequirement.parse("^0.2.3");
        assertTrue(caretZeroMinor.matches("0.2.9"));
        assertFalse(caretZeroMinor.matches("0.3.0"));

        VersionRequirement caretZeroPatch = VersionRequirement.parse("^0.0.3");
        assertTrue(caretZeroPatch.matches("0.0.3"));
        assertFalse(caretZeroPatch.matches("0.0.4"));
    }

    @Test
    void xWildcardsMatchBySpecifiedDepth() {
        VersionRequirement major = VersionRequirement.parse("1.x");
        assertTrue(major.matches("1.0.0"));
        assertTrue(major.matches("1.9.9"));
        assertFalse(major.matches("2.0.0"));

        VersionRequirement minor = VersionRequirement.parse("0.19.x");
        assertTrue(minor.matches("0.19.5"));
        assertFalse(minor.matches("0.20.0"));
    }

    @Test
    void invalidRequirementsOrVersionsNeverMatch() {
        String[] badRequirements = { "abc", ">=", "1.2", ">= 0.19.2", "1.x.5", "1.2.3*", ">=1.0.0||<2.0.0" };
        for (String raw : badRequirements) {
            assertFalse(VersionRequirement.parse(raw).matches("1.2.3"), "должно не совпасть: " + raw);
        }
        assertFalse(VersionRequirement.parse(">=1.0.0").matches("not-a-version"));
        assertFalse(VersionRequirement.parse(">=1.0.0").matches(null));
    }
}
