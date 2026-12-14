package com.wairesd.batmine.batclient.core.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SemVerTest {

    @Test
    void parsesValidVersionsAndKeepsCanonicalForm() {
        SemVer v = SemVer.parse("1.2.3-alpha.1+build.5");
        assertEquals(1, v.major());
        assertEquals(2, v.minor());
        assertEquals(3, v.patch());
        assertTrue(v.isPrerelease());
        assertEquals("1.2.3-alpha.1+build.5", v.canonical());
        assertEquals("1.2.3-alpha.1+build.5", v.toString());

        SemVer stable = SemVer.parse(" 1.0.1 ");
        assertFalse(stable.isPrerelease());
        assertEquals("1.0.1", stable.toString());
    }

    @Test
    void rejectsMalformedVersions() {
        String[] bad = { null, "", " ", "1", "1.2", "v1.0.0", "01.0.0", "1.02.0", "1.0.03",
                "1.0.0-01", "1.0.0-", "1.0.0+", "1.0.0-alpha..1", "1.0.0.0", "-1.0.0", "1.0.0_x" };
        for (String raw : bad) {
            assertThrows(IllegalArgumentException.class, () -> SemVer.parse(raw), "должно падать: " + raw);
            assertNull(SemVer.tryParse(raw), "tryParse должен вернуть null: " + raw);
        }
        assertThrows(IllegalArgumentException.class, () -> SemVer.parse("1.0.0-" + "a".repeat(70)));
    }

    @Test
    void ordersBySpecificationPrecedenceChain() {
        String[] chain = {
                "1.0.0-alpha", "1.0.0-alpha.1", "1.0.0-alpha.beta", "1.0.0-beta",
                "1.0.0-beta.2", "1.0.0-beta.11", "1.0.0-rc.1", "1.0.0"
        };
        for (int i = 0; i < chain.length - 1; i++) {
            SemVer a = SemVer.parse(chain[i]);
            SemVer b = SemVer.parse(chain[i + 1]);
            assertTrue(a.compareTo(b) < 0, chain[i] + " < " + chain[i + 1]);
            assertTrue(b.compareTo(a) > 0, chain[i + 1] + " > " + chain[i]);
        }
    }

    @Test
    void numericPatchAndPreIdentifiersCompareNumericallyNotLexically() {
        assertTrue(SemVer.parse("1.10.0").compareTo(SemVer.parse("1.9.0")) > 0);
        assertTrue(SemVer.parse("2.0.0").compareTo(SemVer.parse("1.99.99")) > 0);
        assertTrue(SemVer.parse("1.0.0-2").compareTo(SemVer.parse("1.0.0-10")) < 0);
        assertTrue(SemVer.parse("1.0.0-1").compareTo(SemVer.parse("1.0.0-alpha")) < 0);
        assertTrue(SemVer.parse("1.0.0-a.1").compareTo(SemVer.parse("1.0.0-a.b")) < 0);
        assertTrue(SemVer.parse("1.0.0-alpha").compareTo(SemVer.parse("1.0.0-alpha.1")) < 0);
    }

    @Test
    void buildMetadataIsIgnoredForPrecedenceAndEquality() {
        SemVer a = SemVer.parse("1.0.0+aaa");
        SemVer b = SemVer.parse("1.0.0+bbb");
        assertEquals(0, a.compareTo(b));
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        assertTrue(SemVer.parse("1.0.0").compareTo(SemVer.parse("1.0.0-rc.1")) > 0);
    }
}
