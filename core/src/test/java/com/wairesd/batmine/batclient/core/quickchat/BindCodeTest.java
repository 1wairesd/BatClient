package com.wairesd.batmine.batclient.core.quickchat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Диапазоны кодов биндов: границы обязаны совпадать с прежним {@code BindCodec}
 * обеих версий — на них держатся сохранённые конфиги (§8: обратная совместимость).
 */
class BindCodeTest {

    @Test
    void constantsArePinned() {
        assertEquals(-1, BindCode.UNSET);
        assertEquals(2000, BindCode.MOUSE_BASE);
        assertEquals(3000, BindCode.MOUSE_TOP);
        assertEquals(3001, BindCode.SCROLL_UP);
        assertEquals(3002, BindCode.SCROLL_DOWN);
        assertEquals(9, BindCode.MOUSE_SLOTS);
        assertEquals(LegacyQuickChatBaseline.LEGACY_MOUSE_BASE, BindCode.MOUSE_BASE);
        assertEquals(LegacyQuickChatBaseline.LEGACY_SCROLL_UP, BindCode.SCROLL_UP);
        assertEquals(LegacyQuickChatBaseline.LEGACY_SCROLL_DOWN, BindCode.SCROLL_DOWN);
    }

    @Test
    void predicatesMatchLegacyAcrossTheWholeRange() {
        for (int code = -8; code <= 3600; code++) {
            String at = "код " + code;
            assertEquals(LegacyQuickChatBaseline.legacyIsUnset(code), BindCode.isUnset(code), at);
            assertEquals(LegacyQuickChatBaseline.legacyIsKey(code), BindCode.isKey(code), at);
            assertEquals(LegacyQuickChatBaseline.legacyIsMouse(code), BindCode.isMouse(code), at);
            assertEquals(LegacyQuickChatBaseline.legacyIsScroll(code), BindCode.isScroll(code), at);
            // группы не пересекаются, кроме «ни клавиша, ни мышь, ни колесо» (3000, 3003…)
            int groups = (BindCode.isKey(code) ? 1 : 0) + (BindCode.isMouse(code) ? 1 : 0)
                    + (BindCode.isScroll(code) ? 1 : 0) + (BindCode.isUnset(code) ? 1 : 0);
            assertTrue(groups <= 1, at + " попадает в несколько групп");
        }
    }

    @Test
    void boundaryCodesBehaveExactlyAsBefore() {
        assertTrue(BindCode.isUnset(-1));
        assertTrue(BindCode.isKey(0), "нулевой код — клавиша, не «не назначено»");
        assertTrue(BindCode.isKey(1999));
        assertTrue(BindCode.isMouse(2000));
        assertTrue(BindCode.isMouse(2999));
        // 3000 не мышь и не колесо: прежний код опрашивал его как клавиатуру
        assertTrue(!BindCode.isMouse(3000) && !BindCode.isKey(3000) && !BindCode.isScroll(3000));
        assertTrue(BindCode.isScroll(3001) && BindCode.isScroll(3002));
        assertTrue(!BindCode.isScroll(3000) && !BindCode.isScroll(3003));
    }

    @Test
    void mouseEncodingRoundTrips() {
        for (int button = 0; button < BindCode.MOUSE_SLOTS; button++) {
            int code = BindCode.encodeMouse(button);
            assertEquals(LegacyQuickChatBaseline.legacyEncodeMouse(button), code, "кнопка " + button);
            assertEquals(button, BindCode.mouseButton(code));
            assertEquals(LegacyQuickChatBaseline.legacyMouseButton(code), BindCode.mouseButton(code));
            assertTrue(BindCode.isMouse(code));
        }
        // за пределами трекера код остаётся корректным — проверка границ делает трекер 26.x
        assertEquals(2008, BindCode.encodeMouse(8));
        assertEquals(2009, BindCode.encodeMouse(9));
    }

    @Test
    void scrollCodeFollowsDirection() {
        assertEquals(BindCode.SCROLL_UP, BindCode.scrollCode(1.0));
        assertEquals(BindCode.SCROLL_UP, BindCode.scrollCode(0.00390625));
        assertEquals(BindCode.SCROLL_DOWN, BindCode.scrollCode(-1.0));
        assertEquals(BindCode.UNSET, BindCode.scrollCode(0.0));
        assertEquals(BindCode.SCROLL_DOWN, BindCode.scrollCode(Double.NaN), "как в прежней else-ветке");
    }

    @Test
    void versionIndependentNamesAreSingleSourced() {
        assertEquals("—", BindCode.platformIndependentName(-1));
        assertEquals("—", BindCode.platformIndependentName(-42));
        assertEquals("КОЛЕСО ↑", BindCode.platformIndependentName(BindCode.SCROLL_UP));
        assertEquals("КОЛЕСО ↓", BindCode.platformIndependentName(BindCode.SCROLL_DOWN));
        assertNull(BindCode.platformIndependentName(0));
        assertNull(BindCode.platformIndependentName(2001));
        assertSame(BindCode.UNSET_NAME, BindCode.platformIndependentName(BindCode.UNSET));
    }
}
