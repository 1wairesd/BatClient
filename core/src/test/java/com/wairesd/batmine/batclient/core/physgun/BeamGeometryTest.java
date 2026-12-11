package com.wairesd.batmine.batclient.core.physgun;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Геометрия луча против дословной копии прежнего кода.
 *
 * <p>Сравнение побитовое (допуск 0): перенос формул в ядро не имел изменить ни
 * одного числа, иначе лента сдвинулась бы на долю пикселя и это нельзя увидеть
 * глазами на двух сборках.</p>
 */
class BeamGeometryTest {

    /** Одна проверка: ядро против копии, на тех же входах. */
    private static void assertSameBeam(double sx, double sy, double sz,
                                       double ex, double ey, double ez,
                                       double dirX, double dirY, double dirZ,
                                       double upX, double upY, double upZ,
                                       double camX, double camY, double camZ,
                                       double time, double radius, double lift,
                                       double vScale, double vScroll, int argb) {
        double len = Math.sqrt(sq(ex - sx) + sq(ey - sy) + sq(ez - sz));

        LegacyBeamBaseline old = new LegacyBeamBaseline();
        old.draw(sx, sy, sz, ex, ey, ez, dirX, dirY, dirZ, upX, upY, upZ, len, time);
        float[] oldP = new float[LegacyBeamBaseline.CAP * 6];
        float[] oldV = new float[LegacyBeamBaseline.CAP];
        old.strip(camX, camY, camZ, radius, lift, vScale, vScroll, time, oldP, oldV);

        BeamCurve curve = new BeamCurve();
        curve.build(sx, sy, sz, ex, ey, ez, dirX, dirY, dirZ, upX, upY, upZ, len, time);
        BeamStrip strip = new BeamStrip();
        strip.build(curve, camX, camY, camZ, radius, lift, vScale, vScroll, time, argb, null, -1);

        assertEquals(old.n, curve.n, "число сегментов");
        assertArrayEquals(Arrays.copyOf(old.px, old.n + 1), Arrays.copyOf(curve.px, curve.n + 1), 0.0, "px");
        assertArrayEquals(Arrays.copyOf(old.py, old.n + 1), Arrays.copyOf(curve.py, curve.n + 1), 0.0, "py");
        assertArrayEquals(Arrays.copyOf(old.pz, old.n + 1), Arrays.copyOf(curve.pz, curve.n + 1), 0.0, "pz");
        assertArrayEquals(Arrays.copyOf(old.tx, old.n + 1), Arrays.copyOf(curve.tx, curve.n + 1), 0.0, "касательная x");
        assertArrayEquals(Arrays.copyOf(old.ty, old.n + 1), Arrays.copyOf(curve.ty, curve.n + 1), 0.0, "касательная y");
        assertArrayEquals(Arrays.copyOf(old.tz, old.n + 1), Arrays.copyOf(curve.tz, curve.n + 1), 0.0, "касательная z");
        assertArrayEquals(Arrays.copyOf(old.dist, old.n + 1), Arrays.copyOf(curve.dist, curve.n + 1), 0.0, "пробег");
        assertArrayEquals(Arrays.copyOf(oldP, (old.n + 1) * 6), Arrays.copyOf(strip.p, (strip.n + 1) * 6), 0.0f, "вершины");
        assertArrayEquals(Arrays.copyOf(oldV, old.n + 1), Arrays.copyOf(strip.v, strip.n + 1), 0.0f, "координата v");
        assertEquals(argb, strip.argb);
    }

    private static double sq(double v) {
        return v * v;
    }

    @Test
    @DisplayName("Типичные лучи совпадают с прежним кодом побитово")
    void typicalBeamsMatchBitForBit() {
        // луч от дула к цели в паре блоков: самый частый кадр в игре
        assertSameBeam(1.2, 3.4, 5.6, 8.1, 4.0, 2.3, 0.9, 0.1, -0.4, 0, 1, 0, 0, 0, 0, 12.5,
                BeamMath.CORE_RADIUS, 0.0, 0.0, 0.0, 0xFFFF0000);
        // свечение с прокруткой и сдвигом вдоль луча
        assertSameBeam(1.2, 3.4, 5.6, 8.1, 4.0, 2.3, 0.9, 0.1, -0.4, 0, 1, 0, 0, 0, 0, 12.5,
                BeamMath.STREAK_RADIUS, -0.004, 0.5, 1.7, 0x8C00FF00);
    }

    @Test
    @DisplayName("Камера в стороне и за спиной — лента всё равно смотрит на камеру")
    void cameraOffsetFromOrigin() {
        assertSameBeam(100.5, -64.25, 300.125, 110.5, -60.75, 305.875, 0.7, 0.3, 0.6, 0.2, 0.9, -0.4,
                100.0, -64.0, 300.0, 987.654, BeamMath.HALO_RADIUS, -0.008, 0.0, 0.0, 0x47FF8800);
    }

    @Test
    @DisplayName("Вырожденные кривые: старт=цель, нулевой up, отрицательные координаты")
    void degenerateCurves() {
        // касательная выродилась (dl < 1e-9): держим направление взгляда
        assertSameBeam(4, 4, 4, 4, 4, 4, 0.577, 0.577, 0.577, 0, 1, 0, 0, 0, 0, 5.0,
                BeamMath.CORE_RADIUS, 0.0, 0.5, 1.0, 0xFF0000FF);
        // up = нуль: колебание уходит в горизонтальный перпендикуляр
        assertSameBeam(0, 0, 0, 6, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 3.25,
                BeamMath.STREAK_RADIUS, 0.0, 0.5, 0.7, 0xFFFFFFFF);
        // взгляд строго вверх: первый перпендикуляр тоже вырождается (al < 1e-6)
        assertSameBeam(0, 0, 0, 0, 9, 0, 0, 1, 0, 0, 1, 0, 0, 0, 0, 1.5,
                BeamMath.HALO_RADIUS, 0.0, 0.0, 0.0, 0xFF123456);
        // отрицательный мир
        assertSameBeam(-120.75, -88.5, -40.25, -130.5, -80.125, -39.875, -0.8, 0.2, 0.1, 0, 1, 0,
                -121.0, -88.0, -40.0, 44.4, BeamMath.CORE_RADIUS, 0.0, 0.0, 0.0, 0xFFABCDEF);
    }

    @Test
    @DisplayName("Камера точно на точке кривой: прежний код брал (0,0,1)")
    void cameraExactlyOnCurvePoint() {
        assertSameBeam(0, 0, 0, 5, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 0, 7.0,
                BeamMath.STREAK_RADIUS, 0.0, 0.5, 0.0, 0xFF00FF00);
    }

    @Test
    @DisplayName("Касательная параллельна направлению к камере: боковой вектор = (1,0,0)")
    void tangentParallelToView() {
        // луч вдоль -Z, камера на линии луча => side вырождается
        assertSameBeam(0, 0, 0, 0, 0, 9, 0, 0, 1, 0, 1, 0, 0, 0, -3, 2.0,
                BeamMath.CORE_RADIUS, 0.0, 0.0, 0.0, 0xFF0000FF);
    }

    @Test
    @DisplayName("Случайные формы кривых совпадают побитово")
    void randomizedCurvesMatch() {
        Random rnd = new Random(20261210L);
        for (int i = 0; i < 150; i++) {
            double scale = new double[]{0.05, 1, 16, 512}[i % 4];
            assertSameBeam(
                    (rnd.nextDouble() - 0.5) * scale, (rnd.nextDouble() - 0.5) * scale, (rnd.nextDouble() - 0.5) * scale,
                    (rnd.nextDouble() - 0.5) * scale * 4, (rnd.nextDouble() - 0.5) * scale * 4, (rnd.nextDouble() - 0.5) * scale * 4,
                    rnd.nextDouble() * 2 - 1, rnd.nextDouble() * 2 - 1, rnd.nextDouble() * 2 - 1,
                    rnd.nextDouble() * 2 - 1, rnd.nextDouble() * 2 - 1, rnd.nextDouble() * 2 - 1,
                    (rnd.nextDouble() - 0.5) * scale * 2, (rnd.nextDouble() - 0.5) * scale * 2, (rnd.nextDouble() - 0.5) * scale * 2,
                    rnd.nextDouble() * 1000, BeamMath.HALO_RADIUS, (rnd.nextDouble() - 0.5) / 100,
                    rnd.nextDouble(), rnd.nextDouble() * 3, rnd.nextInt() & 0xFFFFFF);
        }
    }

    @Test
    @DisplayName("Число сегментов зажимается с обеих сторон")
    void segmentCountBounds() {
        assertEquals(16, BeamMath.segmentCount(0.4));
        assertEquals(16, BeamMath.segmentCount(2.0));      // 12 -> нижний край
        assertEquals(120, BeamMath.segmentCount(20.0));
        assertEquals(160, BeamMath.segmentCount(1000.0));  // верхний край
        assertEquals(16, BeamMath.segmentCount(-5.0));
    }

    @Test
    @DisplayName("Точки воды считаются по середине сегмента и округляются как в игре")
    void waterSampleMatchesGameFloor() {
        LegacyBeamBaseline old = new LegacyBeamBaseline();
        BeamCurve curve = new BeamCurve();
        // луч через отрицательные координаты: там легко перепутать усечение и floor
        double[][] cases = {
                {-0.5, -0.5, -0.5, -9.25, -3.75, -12.9},
                {0.25, 1.75, 2.75, 8.1, 8.9, 8.99},
                {-1.0, -1.0, -1.0, -1.0, 4.0, -1.0},
        };
        for (double[] c : cases) {
            double len = Math.sqrt(sq(c[3] - c[0]) + sq(c[4] - c[1]) + sq(c[5] - c[2]));
            old.draw(c[0], c[1], c[2], c[3], c[4], c[5], 1, 0, 0, 0, 1, 0, len, 3.3);
            curve.build(c[0], c[1], c[2], c[3], c[4], c[5], 1, 0, 0, 0, 1, 0, len, 3.3);
            for (int i = 0; i < old.n; i++) {
                assertEquals(old.blockX(i), curve.blockX(i), "blockX " + i);
                assertEquals(LegacyBeamBaseline.floor((old.py[i] + old.py[i + 1]) * 0.5), curve.blockY(i), "blockY " + i);
                assertEquals(LegacyBeamBaseline.floor((old.pz[i] + old.pz[i + 1]) * 0.5), curve.blockZ(i), "blockZ " + i);
            }
        }
    }

    @Test
    @DisplayName("floor совпадает с Mth.floor на границах, отрицательных и битых значениях")
    void floorMatchesVanilla() {
        double[] values = {0, 0.5, -0.5, 1, -1, 1.0E-9, -1.0E-9, 2.9999999, -2.0000001,
                Integer.MAX_VALUE + 0.5, Integer.MIN_VALUE - 0.5, 1.0E20, -1.0E20,
                Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY};
        for (double v : values) {
            assertEquals(LegacyBeamBaseline.floor(v), BeamMath.floor(v), "floor(" + v + ")");
        }
    }

    @Test
    @DisplayName("Цвета и фильтр воды не изменились")
    void colorsAndWetFilter() {
        int[] rgbs = {0x000000, 0xFFFFFF, 0xFF8800, 0x123456, 0x00FF00};
        float[] alphas = {0f, 0.001f, 0.28f, 0.38f, 0.55f, 0.65f, 0.95f, 1f};
        for (int rgb : rgbs) {
            for (float a : alphas) {
                assertEquals(LegacyBeamBaseline.argb(rgb, a), BeamMath.argb(rgb, a), "argb");
            }
            assertEquals(LegacyBeamBaseline.mix(rgb, 0xFFFFFF, 0.65f), BeamMath.mix(rgb, 0xFFFFFF, 0.65f), "mix к белому");
            assertEquals(LegacyBeamBaseline.mix(rgb, 0x3F76E4, 0.35f), BeamMath.mix(rgb, 0x3F76E4, 0.35f), "mix под воду");
            assertEquals(LegacyBeamBaseline.mix(rgb, 0x000000, 0f), BeamMath.mix(rgb, 0x000000, 0f));
            assertEquals(LegacyBeamBaseline.mix(rgb, 0x000000, 1f), BeamMath.mix(rgb, 0x000000, 1f));
        }
        boolean[] wet = {true, false, true, true};
        assertTrue(BeamMath.allWet(wet, 1), "первый сегмент мокрый");
        assertFalse(BeamMath.allWet(wet, 2), "второй уже сухой");
        assertFalse(BeamMath.allWet(wet, 3));
        assertFalse(BeamMath.allWet(wet, 4));
        assertFalse(BeamMath.allWet(new boolean[]{false, true}, 2));
        assertTrue(BeamMath.allWet(new boolean[0], 0), "нулевой длины считается «вся мокрая» — как прежде");
    }

    @Test
    @DisplayName("Протухание луча и свежесть руки — строгие неравенства как прежде")
    void freshnessThresholds() {
        long seen = 1_000_000L;
        assertFalse(BeamMath.expired(seen + BeamMath.EXPIRE_NANOS, seen), "ровно на границе луч жив");
        assertTrue(BeamMath.expired(seen + BeamMath.EXPIRE_NANOS + 1, seen));
        long at = 5_000_000L;
        assertTrue(BeamMath.handFresh(at + BeamMath.HAND_FRESH_NANOS - 1, at));
        assertFalse(BeamMath.handFresh(at + BeamMath.HAND_FRESH_NANOS, at), "на границе рука уже не свежая");
    }

    @Test
    @DisplayName("Фильтр мокрых/сухих сегментов совпадает с прежним continue")
    void segmentFilter() {
        boolean[] wet = {true, false, false, true};
        BeamStrip all = new BeamStrip();
        all.only = -1;
        all.wet = null;
        for (int i = 0; i < wet.length; i++) {
            assertTrue(all.drawsSegment(i), "-1 рисует всё");
        }
        BeamStrip wetOnly = new BeamStrip();
        wetOnly.only = 1;
        wetOnly.wet = wet;
        BeamStrip dryOnly = new BeamStrip();
        dryOnly.only = 0;
        dryOnly.wet = wet;
        for (int i = 0; i < wet.length; i++) {
            assertEquals(wet[i], wetOnly.drawsSegment(i), "мокрые " + i);
            assertEquals(!wet[i], dryOnly.drawsSegment(i), "сухие " + i);
        }
    }
}
