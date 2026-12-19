package com.wairesd.batmine.batclient.core.quickchat;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntPredicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Занятость клавиши бинда: дубль в списке или назначение в управлении игры
 * подсвечиваются, неназначенный код занятым не бывает никогда.
 */
class QuickChatConflictsTest {

    private static final IntPredicate NEVER = code -> false;

    private static List<QuickChatBind> binds(int... codes) {
        List<QuickChatBind> out = new ArrayList<>();
        for (int code : codes) out.add(new QuickChatBind("/cmd", code, false));
        return out;
    }

    @Test
    void freeKeyIsNotOccupied() {
        List<QuickChatBind> list = binds(16, 17, 2001, BindCode.SCROLL_DOWN);
        for (int slot = 0; slot < list.size(); slot++) {
            assertFalse(QuickChatConflicts.isOccupied(list, slot, NEVER), "слот " + slot);
        }
    }

    @Test
    void duplicateCodeOccupiesEverySlotWithIt() {
        List<QuickChatBind> list = binds(16, 17, 16, 18, 16);
        assertTrue(QuickChatConflicts.isOccupied(list, 0, NEVER));
        assertFalse(QuickChatConflicts.isOccupied(list, 1, NEVER));
        assertTrue(QuickChatConflicts.isOccupied(list, 2, NEVER));
        assertFalse(QuickChatConflicts.isOccupied(list, 3, NEVER));
        assertTrue(QuickChatConflicts.isOccupied(list, 4, NEVER));
    }

    @Test
    void duplicateDetectionCoversMouseAndScrollCodes() {
        List<QuickChatBind> scroll = binds(BindCode.SCROLL_UP, 20, BindCode.SCROLL_UP);
        assertTrue(QuickChatConflicts.isOccupied(scroll, 0, NEVER));
        assertFalse(QuickChatConflicts.isOccupied(scroll, 1, NEVER));
        assertTrue(QuickChatConflicts.isOccupied(scroll, 2, NEVER));

        List<QuickChatBind> mouse = binds(2000, 2001, 2000);
        assertTrue(QuickChatConflicts.isOccupied(mouse, 0, NEVER));
        assertFalse(QuickChatConflicts.isOccupied(mouse, 1, NEVER));
        assertTrue(QuickChatConflicts.isOccupied(mouse, 2, NEVER));
    }

    @Test
    void keyUsedByGameIsOccupied() {
        List<QuickChatBind> list = binds(16, 17);
        // например, код 16 занят ванильным «выбросить предмет»
        IntPredicate game = code -> code == 16;
        assertTrue(QuickChatConflicts.isOccupied(list, 0, game));
        assertFalse(QuickChatConflicts.isOccupied(list, 1, game));
    }

    @Test
    void unsetKeyIsNeverOccupied() {
        IntPredicate alwaysOccupied = code -> {
            throw new AssertionError("предикат игры не должен вызываться для UNSET");
        };
        assertFalse(QuickChatConflicts.isOccupied(binds(BindCode.UNSET, BindCode.UNSET), 0, alwaysOccupied));
        assertFalse(QuickChatConflicts.isOccupied(binds(BindCode.UNSET, 16), 0, alwaysOccupied));
    }

    @Test
    void unsetNeighbourDoesNotOccupyAssignedKey() {
        List<QuickChatBind> list = binds(16, BindCode.UNSET, 17);
        assertFalse(QuickChatConflicts.isOccupied(list, 0, NEVER));
        assertFalse(QuickChatConflicts.isOccupied(list, 2, NEVER));
    }

    @Test
    void predicateReceivesBindCode() {
        AtomicInteger seen = new AtomicInteger(-1);
        QuickChatConflicts.isOccupied(binds(3001), 0, code -> {
            seen.set(code);
            return false;
        });
        assertEquals(3001, seen.get());
    }

    @Test
    void nullPredicateMeansNoGameConflict() {
        assertFalse(QuickChatConflicts.isOccupied(binds(16), 0, null));
    }

    @Test
    void missingSlotOrListIsNotOccupied() {
        List<QuickChatBind> list = binds(16);
        assertFalse(QuickChatConflicts.isOccupied(list, -1, NEVER));
        assertFalse(QuickChatConflicts.isOccupied(list, 1, NEVER));
        assertFalse(QuickChatConflicts.isOccupied(List.of(), 0, NEVER));
        assertFalse(QuickChatConflicts.isOccupied(null, 0, NEVER));
    }
}
