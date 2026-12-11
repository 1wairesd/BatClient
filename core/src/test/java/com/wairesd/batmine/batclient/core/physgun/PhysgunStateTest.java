package com.wairesd.batmine.batclient.core.physgun;

import com.wairesd.batmine.batclient.core.config.ClientSettings;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Состояние физгана против прежних копий: реестр лучей, руки, кэш воды, колесо мыши.
 *
 * <p>Здесь важна не столько арифметика, сколько порядок проверок: тот же ли луч
 * считается протухшим, когда пересчитывается вода и в какой момент колесо
 * перестаёт быть занятым.</p>
 */
class PhysgunStateTest {

    @Test
    @DisplayName("add обновляет тот же луч и маскирует цвет, как прежний computeIfAbsent")
    void addMatchesLegacyRegistry() {
        Map<Integer, LegacyBeamBaseline.LegacyBeam> old = new HashMap<>();
        BeamTable table = new BeamTable();
        long now = 1_000_000L;
        int[] holders = {1, 42, Integer.MAX_VALUE, Integer.MIN_VALUE};
        int[] targets = {7, 0, -1, 99};
        int[] rgbs = {0x123456, 0xFFFFFF, 0x000000, 0xABCDEF00};
        for (int i = 0; i < holders.length; i++) {
            LegacyBeamBaseline.legacyAdd(old, holders[i], targets[i], rgbs[i], now + i);
            table.add(holders[i], targets[i], rgbs[i], now + i);
        }
        // второй вызов для того же держателя не создаёт новый луч, а правит существующий
        LegacyBeamBaseline.legacyAdd(old, 42, 100, 0x00FF00, now + 100);
        table.add(42, 100, 0x00FF00, now + 100);
        assertEquals(old.size(), table.size(), "число держателей");
        for (Map.Entry<Integer, LegacyBeamBaseline.LegacyBeam> en : old.entrySet()) {
            assertTrue(table.contains(en.getKey()), "держатель " + en.getKey());
            BeamTable.Beam b = table.get(en.getKey());
            assertNotNull(b, "луч найден в таблице ядра");
            assertEquals(en.getValue().target, b.target, "цель");
            assertEquals(en.getValue().rgb, b.rgb, "цвет: старший байт отрезается");
            assertEquals(en.getValue().seen, b.seen, "метка времени");
            assertEquals(LegacyBeamBaseline.EXPIRE_NANOS, BeamMath.EXPIRE_NANOS, "порог протухания");
        }
        assertEquals(4, table.size(), "повторный add не добавил держателя");
    }

    @Test
    @DisplayName("remove уносит и луч, и дуло; pruneExpired трогает только лучи")
    void removeAndPruneMatchLegacy() {
        Map<Integer, LegacyBeamBaseline.LegacyBeam> oldBeams = new HashMap<>();
        Map<Integer, LegacyBeamBaseline.LegacyHand> oldHands = new HashMap<>();
        BeamTable table = new BeamTable();
        long base = 10_000L;
        for (int holder = 0; holder < 6; holder++) {
            LegacyBeamBaseline.legacyAdd(oldBeams, holder, holder + 1, 0x336699, base + holder * 1_000_000_000L);
            LegacyBeamBaseline.legacySetHand(oldHands, holder, holder, holder + 0.5, holder + 0.25, base + holder);
            table.add(holder, holder + 1, 0x336699, base + holder * 1_000_000_000L);
            table.setHand(holder, holder, holder + 0.5, holder + 0.25, base + holder);
        }
        LegacyBeamBaseline.legacyRemove(oldBeams, oldHands, 2);
        table.remove(2);
        assertFalse(table.contains(2));
        assertNull(table.hand(2), "дуло удалено вместе с лучом");
        assertFalse(oldHands.containsKey(2), "как прежде: remove чистит обе таблицы");

        // now так выбран, что протухают ровно три самых старых луча
        long now = base + 3 * 1_000_000_000L + LegacyBeamBaseline.EXPIRE_NANOS + 1;
        int oldRemoved = LegacyBeamBaseline.legacyPrune(oldBeams, now);
        int removed = table.pruneExpired(now);
        assertEquals(oldRemoved, removed, "сколько лучей ушло");
        assertEquals(oldBeams.size(), table.size(), "сколько лучей осталось");
        for (Integer holder : oldBeams.keySet()) {
            assertTrue(table.contains(holder), "живой держатель " + holder);
        }
        assertEquals(5, sizeOfHands(table), "дула пережили протухание лучей — кроме удалённого вручную");
        assertEquals(oldHands.size(), sizeOfHands(table));
    }

    private static int sizeOfHands(BeamTable table) {
        int n = 0;
        for (int holder = 0; holder < 8; holder++) {
            if (table.hand(holder) != null) {
                n++;
            }
        }
        return n;
    }

    @Test
    @DisplayName("raisesArms и tracks — та же таблица истинности, что и прежняя формула")
    void armsAndTrackingTruthTable() {
        ClientSettings cfg = new ClientSettings();
        BeamTable table = new BeamTable();
        Map<Integer, LegacyBeamBaseline.LegacyBeam> old = new HashMap<>();
        for (int i = 0; i < 8; i++) {
            cfg.physgunBeam = (i & 1) != 0;
            cfg.physgunRaiseArms = (i & 2) != 0;
            boolean hasBeam = (i & 4) != 0;
            if (hasBeam) {
                table.add(9, 10, 0xFF0000, 1L);
                LegacyBeamBaseline.legacyAdd(old, 9, 10, 0xFF0000, 1L);
            } else {
                table.clear();
                old.clear();
            }
            assertEquals(cfg.physgunBeam && cfg.physgunRaiseArms && old.containsKey(9),
                    table.raisesArms(9, cfg),
                    "raisesArms при beam=" + cfg.physgunBeam + " arms=" + cfg.physgunRaiseArms + " луч=" + hasBeam);
            assertEquals(old.containsKey(9) && cfg.physgunBeam, table.tracks(9, cfg),
                    "tracks при beam=" + cfg.physgunBeam + " луч=" + hasBeam);
        }
    }

    @Test
    @DisplayName("Кэш воды: тот же момент пересчёта и тот же размер массива")
    void wetCacheRulesMatchLegacy() {
        LegacyBeamBaseline.LegacyBeam old = new LegacyBeamBaseline.LegacyBeam();
        BeamTable.Beam b = new BeamTable.Beam();
        long tick = 100L;
        int n = 40;
        assertTrue(LegacyBeamBaseline.legacyNeedsWater(old, n, tick), "первый кадр всегда пересчитывает");
        assertTrue(b.wetStale(tick, n), "ядро: первый кадр тоже пересчитывает");
        assertArrayEquals(old.wet, b.wet, "массив воды выделен одинаково");
        assertEquals(LegacyBeamBaseline.CAP, BeamMath.CAP, "запас сегментов тот же");
        assertEquals(LegacyBeamBaseline.CAP, b.wet.length, "размер — весь запас сегментов, а не текущий n");
        // отмечаем пересчёт выполненным и повторяем тот же кадр
        old.wetTick = tick;
        old.wetN = n;
        b.wetRefreshed(tick, n, true);
        assertFalse(LegacyBeamBaseline.legacyNeedsWater(old, n, tick), "тот же тик и та же длина — не пересчитываем");
        assertFalse(b.wetStale(tick, n));
        assertTrue(LegacyBeamBaseline.legacyNeedsWater(old, n, tick + 1), "новый тик — пересчёт");
        assertTrue(b.wetStale(tick + 1, n));
        assertFalse(LegacyBeamBaseline.legacyNeedsWater(old, n, tick));
        assertFalse(b.wetStale(tick, n));
        assertTrue(LegacyBeamBaseline.legacyNeedsWater(old, n - 1, tick), "луч стал короче — всё равно пересчёт");
        assertTrue(b.wetStale(tick, n - 1));
        assertTrue(LegacyBeamBaseline.legacyNeedsWater(old, n + 1, tick), "луч стал длиннее — пересчёт");
        assertTrue(b.wetStale(tick, n + 1));
        // массив короче нужного: прежний код выделял новый и сбрасывал метку тика
        shortArrayCase();
    }

    private static void shortArrayCase() {
        LegacyBeamBaseline.LegacyBeam old = new LegacyBeamBaseline.LegacyBeam();
        old.wet = new boolean[8];
        old.wetTick = 5L;
        old.wetN = 20;
        BeamTable.Beam b = new BeamTable.Beam();
        b.wet = new boolean[8];
        b.wetTick = 5L;
        b.wetN = 20;
        boolean[] before = b.wet;
        assertTrue(LegacyBeamBaseline.legacyNeedsWater(old, 12, 5L));
        assertTrue(b.wetStale(5L, 12), "короткий массив — всё равно пересчёт");
        assertNotSame(before, b.wet, "короткий массив заменён, а не дополнен");
        assertEquals(LegacyBeamBaseline.CAP, old.wet.length, "старый массив заменён на полный запас");
        assertEquals(LegacyBeamBaseline.CAP, b.wet.length);
        assertEquals(Long.MIN_VALUE, old.wetTick, "метка тика сброшена — кадр пересчитается заново");
        assertEquals(Long.MIN_VALUE, b.wetTick);
        // массив уже весь запас сегментов: дальше он не перевыделяется, иначе пул воды не имеет смысла
        b.wetTick = 5L;
        b.wetN = 20;
        boolean[] full = b.wet;
        assertTrue(b.wetStale(5L, 12), "мокрая длина не совпала — пересчёт нужен");
        assertSame(full, b.wet, "полный массив не выбрасывается ради короткого луча");
    }

    @Test
    @DisplayName("Блокировка колеса: протухание ровно через 5 с и таблица решений onScroll")
    void scrollLockMatchesLegacy() {
        LegacyBeamBaseline.LegacyScroll old = new LegacyBeamBaseline.LegacyScroll();
        ScrollLock lock = new ScrollLock();
        long t0 = 1_000L;
        LegacyBeamBaseline.legacyHolding(old, true, t0);
        lock.update(true, t0);
        assertEquals(ScrollLock.HOLDING_TIMEOUT_NANOS, 5_000_000_000L, "порог как в прежнем const");
        for (long dt : new long[]{0L, 1L, 4_999_999_999L, 5_000_000_000L, 5_000_000_001L, 60_000_000_000L}) {
            for (double vertical : new double[]{-1.0, 0.0, 2.5}) {
                for (boolean cfg : new boolean[]{true, false}) {
                    // копия состояния: legacy-функция правит свои поля, ядро — свои
                    LegacyBeamBaseline.LegacyScroll oldCopy = new LegacyBeamBaseline.LegacyScroll();
                    oldCopy.holding = old.holding;
                    oldCopy.seen = old.seen;
                    ScrollLock copy = new ScrollLock();
                    copy.update(old.holding, old.seen);
                    boolean expected = LegacyBeamBaseline.legacyTakesScroll(oldCopy, t0 + dt, vertical, cfg);
                    assertEquals(expected, copy.takesScroll(t0 + dt, vertical, cfg),
                            "dt=" + dt + " vertical=" + vertical + " lock=" + cfg);
                    // состояние после проверки совпадает: протухание должно быть однократным
                    assertEquals(oldCopy.holding, copy.holding(t0 + dt), "флаг holding после проверки, dt=" + dt);
                }
            }
        }
        // сервер сказал «отпустил» — блокировка снимается сразу, без ожидания таймаута
        lock.update(false, t0 + 10L);
        assertFalse(lock.holding(t0 + 10L));
        assertFalse(lock.takesScroll(t0 + 10L, 1, true));
        // вход на другой сервер через прокси: clear() без нового пакета
        lock.update(true, t0);
        lock.clear();
        assertFalse(lock.holding(t0 + 1L), "после clear колесо свободно");
    }

    @Test
    @DisplayName("Свежесть дула: те же значения и тот же переиспользуемый объект")
    void handFreshness() {
        Map<Integer, LegacyBeamBaseline.LegacyHand> hands = new HashMap<>();
        BeamTable table = new BeamTable();
        LegacyBeamBaseline.legacySetHand(hands, 5, 1.5, 2.5, -3.5, 777L);
        table.setHand(5, 1.5, 2.5, -3.5, 777L);
        LegacyBeamBaseline.LegacyHand old = hands.get(5);
        BeamTable.Hand h = table.hand(5);
        assertEquals(old.x, h.x, 0.0);
        assertEquals(old.y, h.y, 0.0);
        assertEquals(old.z, h.z, 0.0);
        assertEquals(old.at, h.at);
        assertEquals(LegacyBeamBaseline.HAND_FRESH_NANOS, BeamMath.HAND_FRESH_NANOS);
        // повторная запись в то же дуло не создаёт новый объект — прежний computeIfAbsent
        table.setHand(5, 0, 0, 0, 778L);
        assertSame(h, table.hand(5), "рука переиспользуется");
        assertNull(table.hand(6), "у игрока без дула запис нет");
    }

    @Test
    @DisplayName("clear опустошает обе таблицы")
    void clearEmptiesEverything() {
        BeamTable table = new BeamTable();
        table.add(1, 2, 0xFF0000, 10L);
        table.setHand(1, 1, 2, 3, 10L);
        assertFalse(table.isEmpty());
        table.clear();
        assertTrue(table.isEmpty());
        assertEquals(0, table.size());
        assertNull(table.hand(1));
        assertFalse(table.contains(1));
    }

    /**
     * Перенос арифметики из миксина в ядро. Сверка побитовая
     * ({@code doubleToLongBits}), потому что прежний код считал {@code k}/{@code mx}/
     * {@code my}/{@code mz} в float: переписывание на double дало бы другой луч
     * на дальних дистанциях, и заметить это глазами невозможно.
     */
    @Test
    @DisplayName("Дуло «модель → мир» совпадает с прежним миксином бит-в-бит")
    void muzzleToWorldMatchesLegacyMixin() {
        float[] xs = {0f, 0.0625f, -0.0625f, 1.5f, -2.25f, 8f, -8f, 0.9375f};
        float[] ys = {0f, 1.501f, -0.5f, 2.75f};
        float[] zs = {0f, -0.0625f, 0.5f, 3.25f};
        float[] scales = {1f, 0.9375f, 0.5f, 0f, -1f, 2.5f};
        float[] yaws = {0f, 90f, -90f, 180f, 45.5f, -360f, 360f};
        BeamTable table = new BeamTable();
        int checks = 0;
        for (float vx : xs) {
            for (float vy : ys) {
                for (float vz : zs) {
                    for (float scale : scales) {
                        for (float yaw : yaws) {
                            double[] want = LegacyBeamBaseline.legacyMuzzle(vx, vy, vz, scale, yaw);
                            table.clear();
                            MuzzleTransform.apply(table, 9, vx, vy, vz, scale, yaw);
                            BeamTable.Hand h = table.hand(9);
                            assertNotNull(h, "дуло записано в реестр");
                            String at = " (" + vx + "," + vy + "," + vz + "," + scale + "," + yaw + ")";
                            assertEquals(Double.doubleToLongBits(want[0]), Double.doubleToLongBits(h.x), "x" + at);
                            assertEquals(Double.doubleToLongBits(want[1]), Double.doubleToLongBits(h.y), "y" + at);
                            assertEquals(Double.doubleToLongBits(want[2]), Double.doubleToLongBits(h.z), "z" + at);
                            checks++;
                        }
                    }
                }
            }
        }
        assertEquals(xs.length * ys.length * zs.length * scales.length * yaws.length, checks);
        assertEquals(0.9375f, MuzzleTransform.PLAYER_SCALE, 0.0f);
        assertEquals(1.501f, MuzzleTransform.RENDERER_DROP, 0.0f);
        assertEquals(180.0, MuzzleTransform.RENDERER_TURN, 0.0);
        assertEquals(16.0f, MuzzleTransform.PIXELS_PER_BLOCK, 0.0f);
    }
}
