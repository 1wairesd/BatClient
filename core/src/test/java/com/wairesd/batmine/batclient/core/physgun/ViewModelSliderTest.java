package com.wairesd.batmine.batclient.core.physgun;

import com.wairesd.batmine.batclient.core.config.ClientSettings;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Viewmodel и правила слайдеров против прежних копий.
 *
 * <p>Здесь легко незаметно разъехаться: ось «f» в прежнем коде означала «любая не
 * x/y/z», а подписи слайдера зависели от его диапазона, а не от назначения. Тест
 * держит обе версии текста и шаг квантования на той же сетке значений, что видит
 * игрок.</p>
 */
class ViewModelSliderTest {

    /** Восемь значений настроек в том порядке, в котором их читал прежний {@code Profile.set}. */
    private static double[] snapshot(ClientSettings c) {
        return new double[]{c.physgunViewX, c.physgunViewY, c.physgunViewZ, c.physgunViewFov,
                c.handViewX, c.handViewY, c.handViewZ, c.handViewFov};
    }

    private static void assertSnapshot(double[] expected, ClientSettings actual, String what) {
        double[] now = snapshot(actual);
        for (int i = 0; i < expected.length; i++) {
            assertEquals(expected[i], now[i], 0.0, what + " [" + i + "]");
        }
    }

    @Test
    @DisplayName("Запись оси попадает ровно в то же поле, что и прежний Profile.set")
    void axisMappingMatchesLegacySet() {
        char[] axes = {'x', 'y', 'z', 'f', 'F', 'q', 0};
        double[] values = {0, 0.25, -0.75, 1, -1, 120, 29.5};
        for (ViewModelProfile profile : ViewModelProfile.values()) {
            for (char axis : axes) {
                for (double v : values) {
                    ClientSettings c = new ClientSettings();
                    double[] expected = LegacyBeamBaseline.legacySet(profile == ViewModelProfile.PHYSGUN, axis, v,
                            snapshot(c));
                    profile.write(c, axis, v);
                    assertSnapshot(expected, c, profile + " ось '" + axis + "'");
                }
            }
        }
    }

    @Test
    @DisplayName("Чтение осей совпадает с прежними x()/y()/z()/fov()")
    void readersMatchLegacyFields() {
        ClientSettings c = new ClientSettings();
        c.physgunViewX = 0.11;
        c.physgunViewY = 0.22;
        c.physgunViewZ = 0.33;
        c.physgunViewFov = 77;
        c.handViewX = -0.44;
        c.handViewY = -0.55;
        c.handViewZ = -0.66;
        c.handViewFov = 0;
        assertEquals(0.11, ViewModelProfile.PHYSGUN.x(c), 0.0);
        assertEquals(0.22, ViewModelProfile.PHYSGUN.y(c), 0.0);
        assertEquals(0.33, ViewModelProfile.PHYSGUN.z(c), 0.0);
        assertEquals(77, ViewModelProfile.PHYSGUN.fov(c), 0.0);
        assertEquals(-0.44, ViewModelProfile.HAND.x(c), 0.0);
        assertEquals(-0.55, ViewModelProfile.HAND.y(c), 0.0);
        assertEquals(-0.66, ViewModelProfile.HAND.z(c), 0.0);
        assertEquals(0, ViewModelProfile.HAND.fov(c), 0.0);
        assertEquals("physgun", ViewModelProfile.PHYSGUN.key);
        assertEquals("hand", ViewModelProfile.HAND.key);
        assertEquals("Физган", ViewModelProfile.PHYSGUN.title);
        assertEquals("Остальное и пустая рука", ViewModelProfile.HAND.title);
    }

    @Test
    @DisplayName("Сброс набора обнуляет только его, как прежний reset()")
    void resetTouchesOnlyItsOwnProfile() {
        for (ViewModelProfile profile : ViewModelProfile.values()) {
            ClientSettings c = new ClientSettings();
            profile.write(c, 'x', 0.5);
            profile.write(c, 'y', -0.5);
            profile.write(c, 'z', 0.25);
            profile.write(c, 'f', 90);
            ViewModelProfile other = profile == ViewModelProfile.PHYSGUN
                    ? ViewModelProfile.HAND : ViewModelProfile.PHYSGUN;
            other.write(c, 'x', 0.12);
            other.write(c, 'f', 60);
            double keepX = other.x(c);
            double keepFov = other.fov(c);
            profile.reset(c);
            assertEquals(0, profile.x(c), 0.0, "x после сброса");
            assertEquals(0, profile.y(c), 0.0);
            assertEquals(0, profile.z(c), 0.0);
            assertEquals(0, profile.fov(c), 0.0);
            assertEquals(keepX, other.x(c), 0.0, "чужой набор не тронут");
            assertEquals(keepFov, other.fov(c), 0.0, "чужой fov не тронут");
        }
    }

    @Test
    @DisplayName("hasOffset ложно только при трёх нулях — fov не считает руку смещённой")
    void hasOffsetIgnoresFov() {
        ClientSettings c = new ClientSettings();
        for (ViewModelProfile profile : ViewModelProfile.values()) {
            assertFalse(profile.hasOffset(c), "позиции игры");
            profile.write(c, 'f', 90);
            assertFalse(profile.hasOffset(c), "fov сам по себе не смещение");
            profile.write(c, 'z', 0.01);
            assertTrue(profile.hasOffset(c));
            profile.write(c, 'z', 0);
            assertFalse(profile.hasOffset(c), "снова нули");
        }
    }

    @Test
    @DisplayName("Строка /batview совпадает с прежней посимвольно")
    void describeMatchesLegacyLine() {
        double[][] cases = {
                {0, 0, 0, 0},
                {0.25, -0.5, 1, 90},
                {-1, 1, -0.005, 29},
                {0.004, -0.004, 0, 120},
                {0.125, 0.5, 0.75, 30},
        };
        for (ViewModelProfile profile : ViewModelProfile.values()) {
            for (double[] v : cases) {
                ClientSettings c = new ClientSettings();
                profile.write(c, 'x', v[0]);
                profile.write(c, 'y', v[1]);
                profile.write(c, 'z', v[2]);
                profile.write(c, 'f', v[3]);
                String expected = LegacyBeamBaseline.legacyLine(profile.title, profile.key, v[0], v[1], v[2], v[3]);
                assertEquals(expected, profile.describe(c), "fov=" + v[3] + " набор " + profile);
            }
        }
    }

    @Test
    @DisplayName("Позиция ползунка считается как прежде, включая значения вне диапазона")
    void sliderPositionMatchesLegacyNorm() {
        double[][] ranges = {{-1, 1}, {29, 120}, {0, 1}, {-0.5, 0.5}};
        double[] values = {-2, -1, -0.5, -0.005, 0, 0.004, 0.5, 1, 1.5, 29, 29.4, 30, 74.5, 120, 121};
        for (double[] r : ranges) {
            for (double v : values) {
                assertEquals(LegacyBeamBaseline.legacyNorm(v, r[0], r[1]),
                        SliderValue.toSlider(v, r[0], r[1]), 0.0, "позиция для " + v + " в [" + r[0] + "," + r[1] + "]");
            }
        }
        // NaN: тот же путь, что и раньше — Math.min/Math.max не дают числа, ползунок встаёт в начало
        for (double[] r : ranges) {
            assertTrue(Double.isNaN(LegacyBeamBaseline.legacyNorm(Double.NaN, r[0], r[1])), "прежняя норма была NaN");
            assertTrue(Double.isNaN(SliderValue.toSlider(Double.NaN, r[0], r[1])), "и осталась NaN");
        }
    }

    @Test
    @DisplayName("Квантование значения ползунка: fov целыми градусами, смещения — сотыми")
    void sliderRealMatchesLegacyReal() {
        for (int step = 0; step <= 100; step++) {
            double pos = step / 100.0;
            for (double[] r : new double[][]{{-1, 1}, {29, 120}}) {
                assertEquals(LegacyBeamBaseline.legacyReal(pos, r[0], r[1]),
                        SliderValue.fromSlider(pos, r[0], r[1]), 0.0, "позиция " + pos + " диапазон " + r[0] + ".." + r[1]);
            }
        }
        // граница градусного слайдера: прежний код смотрел на max > 2
        assertFalse(SliderValue.isDegree(2));
        assertTrue(SliderValue.isDegree(2.0001));
        assertTrue(SliderValue.isDegree(120));
        assertEquals(2, SliderValue.DEGREE_SLIDER_MAX, 0.0);
    }

    @Test
    @DisplayName("Подпись ползунка: «как в игре» ниже 30 градусов и две цифры после точки у смещений")
    void sliderLabelMatchesLegacyLabel() {
        double[] degrees = {0, 28.9, 29, 29.5, 30, 30.4, 75.5, 120};
        for (double v : degrees) {
            assertEquals(LegacyBeamBaseline.legacyLabel(v, 120), SliderValue.format(v, 120), "fov " + v);
        }
        assertEquals("как в игре", SliderValue.format(0, 120));
        assertEquals("как в игре", SliderValue.format(29, 120));
        assertEquals("30", SliderValue.format(30, 120));
        double[] offsets = {-1, -0.5, -0.005, 0, 0.004, 0.005, 0.5, 1};
        for (double v : offsets) {
            assertEquals(LegacyBeamBaseline.legacyLabel(v, 1), SliderValue.format(v, 1), "смещение " + v);
        }
        assertEquals("0.00", SliderValue.format(0.004, 1));
        assertEquals(BeamMath.FOV_MIN, 30, 0.0, "порог «как в игре» прежний");
    }

    @Test
    @DisplayName("Точка выхода луча: значения из коробки объявлены один раз")
    void muzzleDefaultsHaveOneSource() {
        ClientSettings fresh = new ClientSettings();
        assertEquals(-1.5, fresh.physgunHandX, 0.0);
        assertEquals(24.0, fresh.physgunHandY, 0.0);
        assertEquals(-3.0, fresh.physgunHandZ, 0.0);
        assertEquals(0.30, fresh.physgunFpRight, 0.0);
        assertEquals(0.25, fresh.physgunFpDown, 0.0);
        assertEquals(0.60, fresh.physgunFpForward, 0.0);
        assertEquals(ClientSettings.DEFAULT_PHYSGUN_HAND_X, fresh.physgunHandX, 0.0);
        assertEquals(ClientSettings.DEFAULT_PHYSGUN_FP_FORWARD, fresh.physgunFpForward, 0.0);

        ClientSettings c = new ClientSettings();
        c.physgunHandX = 7;
        c.physgunHandY = -8;
        c.physgunHandZ = 9;
        c.physgunFpRight = -1.75;
        c.physgunFpDown = 0;
        c.physgunFpForward = 2.5;
        c.resetMuzzle();
        assertSnapshot(snapshot(fresh), c, "сброс совпадает с конфигом из коробки");
        // запасная точка дула сбросом не трогается — как в прежней команде
        c.physgunMuzzleSide = 1.25;
        c.physgunMuzzleForward = 0.1;
        c.physgunMuzzleHeight = 0.9;
        c.resetMuzzle();
        assertEquals(1.25, c.physgunMuzzleSide, 0.0, "muzzle-side не входит в сброс");
        assertEquals(0.1, c.physgunMuzzleForward, 0.0);
        assertEquals(0.9, c.physgunMuzzleHeight, 0.0);
    }

    @Test
    @DisplayName("Константы луча те же, что были в PhysgunBeam обеих версий")
    void beamConstantsUnchanged() {
        assertEquals(160, BeamMath.MAX_SEGMENTS);
        assertEquals(161, BeamMath.CAP);
        assertEquals(0.028f, BeamMath.CORE_RADIUS, 0.0f);
        assertEquals(0.075f, BeamMath.STREAK_RADIUS, 0.0f);
        assertEquals(0.15f, BeamMath.HALO_RADIUS, 0.0f);
        assertEquals(0xF000F0, BeamMath.FULL_BRIGHT);
        assertEquals(1.36, BeamMath.ARMS_HEIGHT, 0.0);
        assertEquals(0.12, BeamMath.ARMS_SIDE, 0.0);
        assertEquals(0.95, BeamMath.ARMS_REACH, 0.0);
        assertEquals(0.85, BeamMath.SNEAK_SCALE, 0.0);
        assertEquals(0.4, BeamMath.MIN_LENGTH, 0.0);
        assertEquals(600, ScrollLock.CAPS_REPEAT_TICKS);
    }

    /**
     * Рецепт слоёв — числа из {@code git show HEAD:...PhysgunBeam.java} обеих версий
     * (строки {@code submit(strip(n, cam, ...))} и {@code strip(buffer.getBuffer(...))}).
     * Их перенос в ядро обязан быть побитовым: сдвинься хоть одна альфа, и луч
     * обеих версий начал бы выглядеть по-разному прежнего.
     */
    @Test
    @DisplayName("Рецепт слоёв луча переехал в ядро без изменений")
    void layerRecipeUnchanged() {
        assertEquals(0xFFFFFF, BeamMath.CORE_TINT);
        assertEquals(0.65f, BeamMath.CORE_TINT_MIX, 0.0f);
        assertEquals(0.95f, BeamMath.CORE_ALPHA, 0.0f);
        assertEquals(0.55f, BeamMath.STREAK_ALPHA, 0.0f);
        assertEquals(0.28f, BeamMath.HALO_ALPHA, 0.0f);
        assertEquals(0x3F76E4, BeamMath.WET_TINT);
        assertEquals(0.35f, BeamMath.WET_TINT_MIX, 0.0f);
        assertEquals(0.38f, BeamMath.WET_STREAK_ALPHA, 0.0f);
        assertEquals(0.18f, BeamMath.WET_HALO_ALPHA, 0.0f);
        assertEquals(-0.004, BeamMath.STREAK_LIFT, 0.0);
        assertEquals(-0.008, BeamMath.HALO_LIFT, 0.0);
        assertEquals(0.5, BeamMath.STREAK_V_SCALE, 0.0);
        assertEquals(0.7, BeamMath.SCROLL_SPEED, 0.0);
    }

    @Test
    @DisplayName("Границы редактора вида те же, что были в PhysgunViewCommand и экране")
    void editorLimitsUnchanged() {
        assertEquals(1.0, ViewModelProfile.OFFSET_LIMIT, 0.0);
        assertEquals(120, ViewModelProfile.FOV_MAX, 0.0);
        assertEquals(30, BeamMath.FOV_MIN, 0.0);
    }
}
