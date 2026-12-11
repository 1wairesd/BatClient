package com.wairesd.batmine.batclient.core.physgun;

import com.sun.management.ThreadMXBean;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Пул лент: переиспользование не должно слить два слоя в один буфер, и оно должно
 * давать то, ради чего затевалось, — меньше мусора в кадре (§7).
 */
class StripPoolTest {

    private static boolean inPool(BeamStrip[] pool, BeamStrip candidate) {
        for (BeamStrip s : pool) {
            if (s == candidate) {
                return true;
            }
        }
        return false;
    }

    @Test
    @DisplayName("Слои одного кадра получают разные буферы")
    void stripsWithinFrameAreDistinct() {
        StripPool pool = new StripPool();
        pool.beginFrame();
        BeamStrip[] five = new BeamStrip[5];
        for (int i = 0; i < five.length; i++) {
            five[i] = pool.acquire();
        }
        for (int i = 0; i < five.length; i++) {
            for (int j = i + 1; j < five.length; j++) {
                assertNotSame(five[i], five[j], "два слоя не могут писать в один буфер");
            }
        }
        assertEquals(5, pool.size(), "новые буферы встали в пул");
    }

    @Test
    @DisplayName("Буфер возвращается в оборот не раньше, чем через KEEP_FRAMES кадров")
    void reuseWaitsForKeepFrames() {
        StripPool pool = new StripPool();
        pool.beginFrame();
        BeamStrip first = pool.acquire();
        for (int f = 0; f < StripPool.KEEP_FRAMES - 1; f++) {
            pool.beginFrame();
            assertNotSame(first, pool.acquire(),
                    "кадр " + pool.generation() + ": буфер ещё может рисоваться");
        }
        pool.beginFrame();
        assertSame(first, pool.acquire(), "поколение старше KEEP_FRAMES — буфер снова свободен");
        assertEquals(StripPool.KEEP_FRAMES + 1, pool.generation(), "прошли guard-окно ровно на четвёртом кадре");
        assertEquals(StripPool.KEEP_FRAMES, pool.size(), "занятые буферы не подменялись новыми");
    }

    @Test
    @DisplayName("Стабильная игра: пул перестаёт расти и отдаёт прежние буферы")
    void steadyStateStopsGrowing() {
        StripPool pool = new StripPool();
        int stripsPerFrame = 20;   // четыре луча по пять слоёв
        java.util.Set<BeamStrip> seen = new java.util.HashSet<>();
        for (int frame = 0; frame < 16; frame++) {
            pool.beginFrame();
            BeamStrip[] used = new BeamStrip[stripsPerFrame];
            for (int i = 0; i < stripsPerFrame; i++) {
                BeamStrip s = pool.acquire();
                for (int j = 0; j < i; j++) {
                    assertNotSame(used[j], s, "кадр " + frame + ": слой не делит буфер с соседом");
                }
                used[i] = s;
                if (frame > StripPool.KEEP_FRAMES) {
                    assertTrue(seen.contains(s), "кадр " + frame + ": буфер уже выдавался раньше");
                }
                seen.add(s);
            }
        }
        assertEquals(stripsPerFrame * StripPool.KEEP_FRAMES, pool.size(),
                "пул вырос ровно под четыре кадра запаса");
        assertEquals(pool.size(), seen.size(), "после прогрева новых буферов нет");
    }

    @Test
    @DisplayName("Переполнение: новый буфер выдаётся вне пула и не портит чужие данные")
    void overflowAllocatesOutsidePool() {
        StripPool pool = new StripPool();
        pool.beginFrame();
        BeamStrip[] all = new BeamStrip[StripPool.MAX_STRIPS];
        for (int i = 0; i < all.length; i++) {
            all[i] = pool.acquire();
        }
        assertEquals(StripPool.MAX_STRIPS, pool.size());
        BeamStrip extra = pool.acquire();
        assertNotNull(extra, "временный буфер выдан, а не null");
        assertEquals(StripPool.MAX_STRIPS, pool.size(), "потолок не пробивается");
        for (int f = 0; f < StripPool.KEEP_FRAMES; f++) {
            pool.beginFrame();
        }
        for (int i = 0; i < StripPool.MAX_STRIPS; i++) {
            assertSame(all[i], pool.acquire(), "переиспользование по порядку вставок");
        }
        BeamStrip overflow = pool.acquire();
        assertFalse(inPool(all, overflow), "при полном пуле выдаётся временный буфер");
        assertFalse(inPool(all, extra), "временный буфер в пул не попал");
        assertEquals(StripPool.MAX_STRIPS, pool.size());
    }

    @Test
    @DisplayName("Поколение только растёт, а пустой пул сразу выдаёт буфер")
    void generationIsMonotonic() {
        StripPool pool = new StripPool();
        assertEquals(0, pool.generation());
        assertEquals(0, pool.size());
        assertNotNull(pool.acquire(), "первый вызов даёт новый буфер, а не null");
        assertEquals(1, pool.size());
        long g1 = pool.generation();
        pool.beginFrame();
        assertTrue(pool.generation() > g1, "поколение только растёт");
    }

    /**
     * Сравнение мусора на кадр: прежний путь (новый {@code float[]} под каждый слой)
     * против пула. Считается арифметика одинаковая в обоих случаях, поэтому разницу
     * даёт только аллокация.
     */
    @Test
    @SuppressWarnings("deprecation")
    @DisplayName("Замер аллокаций: пул убирает мусор длинного кадра")
    void allocationPerFrameDrops() {
        ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        Assumptions.assumeTrue(bean.isThreadAllocatedMemorySupported(),
                "JVM не считает аллокации по потокам");
        bean.setThreadAllocatedMemoryEnabled(true);

        int beams = 5;
        int stripsPerBeam = 5;
        int frames = 200;
        long thread = Thread.currentThread().threadId();

        BeamCurve curve = new BeamCurve();
        curve.build(1, 1, 1, 21, 6, 4, 0.9, 0.2, -0.3, 0, 1, 0, 21.0, 3.0);
        int n = curve.n;
        assertTrue(n > 100, "длинный луч: " + n + " сегментов — худший случай по памяти");

        // прогрев: и JIT, и пул должны выйти на рабочий режим до замера
        runLegacy(curve, beams, stripsPerBeam, frames, thread);
        StripPool pool = new StripPool();
        runPooled(curve, pool, beams, stripsPerBeam, frames * 2, thread);

        long legacyBytes = runLegacy(curve, beams, stripsPerBeam, frames, thread);
        long pooledBytes = runPooled(curve, pool, beams, stripsPerBeam, frames, thread);
        double legacyPerFrame = (double) legacyBytes / frames;
        double pooledPerFrame = (double) pooledBytes / frames;
        System.out.println("C5 аллокации Physgun: прежний путь " + Math.round(legacyPerFrame)
                + " Б/кадр, пул " + Math.round(pooledPerFrame) + " Б/кадр (сегментов " + n
                + ", лучей " + beams + ")");

        assertTrue(legacyPerFrame > 20_000, "прежний кадр должен был давать десятки КБ: " + legacyPerFrame);
        assertTrue(pooledPerFrame < legacyPerFrame / 20,
                "пул не сократил мусор: " + pooledPerFrame + " против " + legacyPerFrame);
    }

    /** Прежний путь: под каждый слой выделяется объект с двумя массивами. */
    @SuppressWarnings("deprecation")
    private static long runLegacy(BeamCurve curve, int beams, int stripsPerBeam, int frames, long thread) {
        ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        double camX = 0.5, camY = 1.6, camZ = 0.25, time = 7.5;
        long before = bean.getThreadAllocatedBytes(thread);
        for (int f = 0; f < frames; f++) {
            for (int b = 0; b < beams; b++) {
                for (int s = 0; s < stripsPerBeam; s++) {
                    BeamStrip strip = new BeamStrip();
                    strip.build(curve, camX, camY, camZ, BeamMath.HALO_RADIUS, -0.008, 0.5, s, time,
                            0xFFFFFFFF, null, -1);
                    consume(strip);
                }
            }
        }
        return bean.getThreadAllocatedBytes(thread) - before;
    }

    /** Новый путь: буфер берётся из пула, аллокаций в steady state нет. */
    @SuppressWarnings("deprecation")
    private static long runPooled(BeamCurve curve, StripPool pool, int beams, int stripsPerBeam, int frames,
                                  long thread) {
        ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        double camX = 0.5, camY = 1.6, camZ = 0.25, time = 7.5;
        long before = bean.getThreadAllocatedBytes(thread);
        for (int f = 0; f < frames; f++) {
            pool.beginFrame();
            for (int b = 0; b < beams; b++) {
                for (int s = 0; s < stripsPerBeam; s++) {
                    BeamStrip strip = pool.acquire();
                    strip.build(curve, camX, camY, camZ, BeamMath.HALO_RADIUS, -0.008, 0.5, s, time,
                            0xFFFFFFFF, null, -1);
                    consume(strip);
                }
            }
        }
        return bean.getThreadAllocatedBytes(thread) - before;
    }

    /** Не даём JIT выбросить расчёт: читаем одну вершину. */
    private static void consume(BeamStrip strip) {
        if (strip.lx(0) == 12345.678f) {
            throw new AssertionError("недостижимо");
        }
    }
}
