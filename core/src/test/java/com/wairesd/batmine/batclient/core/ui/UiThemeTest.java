package com.wairesd.batmine.batclient.core.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Характеризация темизации: {@link UiTheme} обязан отдавать ровно те цвета,
 * которые две версии {@code BatClientScreen} считали на месте. Слепок прежнего
 * {@code lerpColor} и прежних тернарников воспроизведён дословно.
 *
 * <p>Здесь нет BG, ACCENT_GLOW и ON_DIM: они были объявлены в прежних копиях
 * палитры, но не использовались ни в одном экране — удалены как мёртвые (§8).</p>
 */
class UiThemeTest {

    /** Дословный прежний lerpColor (Mth.clamp/MathHelper.clamp дают одно и то же). */
    private static int legacyLerp(int c1, int c2, float t) {
        t = t < 0f ? 0f : (t > 1f ? 1f : t);
        int a1 = (c1 >> 24) & 0xFF, r1 = (c1 >> 16) & 0xFF, g1 = (c1 >> 8) & 0xFF, b1 = c1 & 0xFF;
        int a2 = (c2 >> 24) & 0xFF, r2 = (c2 >> 16) & 0xFF, g2 = (c2 >> 8) & 0xFF, b2 = c2 & 0xFF;
        int a = (int) (a1 + (a2 - a1) * t);
        int r = (int) (r1 + (r2 - r1) * t);
        int g = (int) (g1 + (g2 - g1) * t);
        int b = (int) (b1 + (b2 - b1) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    @Test
    @DisplayName("lerp совпадает с прежним lerpColor на всех t, включая выход за границы")
    void lerpMatchesLegacy() {
        int[][] pairs = {
            { 0xFF3A3A3F, 0xFF22C55E },
            { 0xFF444448, 0xFF22C55E },
            { 0xFFAAAAAA, 0xFFFFFFFF },
            { 0x00000000, 0xFFFFFFFF },
        };
        float[] ts = { -1f, -0.25f, 0f, 0.05f, 0.5f, 0.5019608f, 0.999f, 1f, 1.5f, 12f };
        for (int[] pair : pairs) {
            for (float t : ts) {
                assertEquals(legacyLerp(pair[0], pair[1], t), UiTheme.lerp(pair[0], pair[1], t),
                        Integer.toHexString(pair[0]) + "→" + Integer.toHexString(pair[1]) + " t=" + t);
            }
        }
    }

    @Test
    @DisplayName("палитра экранов осталась прежней")
    void paletteValuesAreUnchanged() {
        // BatClientScreen
        assertEquals(0xFF141416, UiTheme.PANEL);
        assertEquals(0xFF0F0F11, UiTheme.SIDEBAR);
        assertEquals(0xFF2A2A2E, UiTheme.BORDER);
        assertEquals(0xFF3A3A3F, UiTheme.BORDER_LIGHT);
        assertEquals(0xFFEF4444, UiTheme.ACCENT);
        assertEquals(0x33EF4444, UiTheme.ACCENT_DIM);
        assertEquals(0xFF1C1416, UiTheme.NAV_ACTIVE);
        assertEquals(0xFFF2F2F2, UiTheme.TEXT);
        assertEquals(0xFF777780, UiTheme.MUTED);
        assertEquals(0xFF444448, UiTheme.MUTED2);
        assertEquals(0xFF22C55E, UiTheme.ON);
        assertEquals(0xFF3A3A3F, UiTheme.OFF);
        assertEquals(0x0FFFFFFF, UiTheme.ROW_HOVER);
        assertEquals(0xFF1E1E22, UiTheme.DIVIDER);
        // ChatSettingsScreen держал свою плотную подсветку строки
        assertEquals(0x14FFFFFF, UiTheme.LIST_HOVER);
        // QuickChatScreen — отдельная серая тема, не «красная»
        assertEquals(0xFF1A1A1A, UiTheme.EDITOR_PANEL);
        assertEquals(0xFF111111, UiTheme.EDITOR_BG);
        assertEquals(0xFF333333, UiTheme.EDITOR_BORDER);
        assertEquals(0xFFF0F0F0, UiTheme.EDITOR_TEXT);
        assertEquals(0xFF888888, UiTheme.EDITOR_MUTED);
        assertEquals(0xFFEAB308, UiTheme.PENDING);
        // клавиша бинда: свободная — белая, занятая — жёлтая (как ChatFormatting в ванили)
        assertEquals(0xFFFFFF, UiTheme.EDITOR_BIND_FREE);
        assertEquals(0xFFFF55, UiTheme.EDITOR_BIND_OCCUPIED);
        // пиктограмма повтора выключена: тот же серый EDITOR_HINT, но с альфой для fill
        assertEquals(0xFF555555, UiTheme.EDITOR_HINT_FILL);
        assertEquals(UiTheme.EDITOR_HINT, UiTheme.EDITOR_HINT_FILL & 0xFFFFFF);
    }

    @Test
    @DisplayName("цвет пиктограммы повтора: включена — зелёная, выключена — приглушённая")
    void repeatIconFillHonoursState() {
        assertEquals(UiTheme.ON, UiTheme.repeatIconFill(true));
        assertEquals(UiTheme.EDITOR_HINT_FILL, UiTheme.repeatIconFill(false));
    }

    @Test
    @DisplayName("цвет текста клавиши бинда: свободная — белая, занятая — жёлтая")
    void bindKeyTextHonoursOccupancy() {
        assertEquals(UiTheme.EDITOR_BIND_FREE, UiTheme.bindKeyText(false));
        assertEquals(UiTheme.EDITOR_BIND_OCCUPIED, UiTheme.bindKeyText(true));
    }

    @Test
    @DisplayName("состояния кнопки совпадают с прежними тернарниками ModernButton")
    void buttonColorsMatchLegacy() {
        for (boolean accent : new boolean[] { false, true }) {
            for (boolean hover : new boolean[] { false, true }) {
                int legacyFill = accent ? (hover ? 0xFF991B1B : 0xFF7F1D1D) : (hover ? 0xFF252528 : 0xFF1C1C1F);
                int legacyBorder = accent ? (hover ? UiTheme.ACCENT : 0xFFBF3030)
                                          : (hover ? UiTheme.BORDER_LIGHT : UiTheme.BORDER);
                int legacyText = accent ? (hover ? UiTheme.TEXT : 0xFFEE8888) : (hover ? UiTheme.TEXT : 0xFFCCCCCC);
                assertEquals(legacyFill, UiTheme.buttonFill(accent, hover), "fill " + accent + "/" + hover);
                assertEquals(legacyBorder, UiTheme.buttonBorder(accent, hover), "border " + accent + "/" + hover);
                assertEquals(legacyText, UiTheme.buttonText(accent, hover), "text " + accent + "/" + hover);
            }
        }
    }

    @Test
    @DisplayName("цвета навигации, строк и тумблера совпадают с прежним кодом")
    void stateColorsMatchLegacy() {
        for (boolean active : new boolean[] { false, true }) {
            for (boolean hover : new boolean[] { false, true }) {
                assertEquals(active ? UiTheme.ACCENT : (hover ? UiTheme.TEXT : UiTheme.MUTED),
                        UiTheme.navText(active, hover));
                assertEquals(active ? UiTheme.ACCENT : (hover ? 0xDDDDDD : UiTheme.MUTED),
                        UiTheme.navIcon(active, hover));
                assertEquals(active ? UiTheme.ACCENT : (hover ? UiTheme.TEXT : UiTheme.MUTED),
                        UiTheme.listRowText(active, hover));
            }
        }
        assertEquals(UiTheme.TEXT, UiTheme.rowTitle(true));
        assertEquals(0xFFDDDDDD, UiTheme.rowTitle(false));
        assertEquals(UiTheme.ACCENT, UiTheme.listDeleteGlyph(true));
        assertEquals(UiTheme.MUTED2, UiTheme.listDeleteGlyph(false));

        // Прежняя строка: lerpColor(C_OFF, state ? C_ON : C_OFF, anim)
        for (boolean on : new boolean[] { false, true }) {
            for (float anim = 0f; anim <= 1.0001f; anim += 0.1f) {
                assertEquals(legacyLerp(UiTheme.OFF, on ? UiTheme.ON : UiTheme.OFF, anim),
                        UiTheme.trackFill(on, anim), "trackFill " + on + "/" + anim);
                assertEquals(legacyLerp(UiTheme.MUTED2, on ? UiTheme.ON : UiTheme.MUTED2, anim),
                        UiTheme.trackBorder(on, anim), "trackBorder " + on + "/" + anim);
            }
        }
        assertEquals(legacyLerp(0xFFAAAAAA, 0xFFFFFFFF, 0.37f), UiTheme.knobFill(0.37f));
    }

    @Test
    @DisplayName("внутреннее свечение дорожки: альфа 0x18 * anim, как раньше")
    void trackGlowMatchesLegacy() {
        for (float anim = 0f; anim <= 1.0001f; anim += 0.2f) {
            int legacy = ((int) (0x18 * anim) << 24) | 0x22C55E;
            assertEquals(legacy, UiTheme.trackGlow(anim), "anim=" + anim);
        }
    }

    @Test
    @DisplayName("карточка уведомления: фон по наведению, пульсирующая рамка, ореол бейджа")
    void notificationColorsHonourHoverAndPulse() {
        assertEquals(UiTheme.PANEL, UiTheme.notificationCardFill(false));
        assertEquals(UiTheme.BUTTON_HOVER, UiTheme.notificationCardFill(true));
        assertEquals(UiTheme.ACCENT, UiTheme.notificationCardBorder(true, 0f));
        assertEquals(UiTheme.ACCENT, UiTheme.notificationCardBorder(true, 0.5f));
        assertEquals(UiTheme.BUTTON_BORDER_ACCENT_IDLE, UiTheme.notificationCardBorder(false, 0f));
        assertEquals(UiTheme.ACCENT, UiTheme.notificationCardBorder(false, 1f));
        assertEquals(legacyLerp(UiTheme.BUTTON_BORDER_ACCENT_IDLE, UiTheme.ACCENT, 0.4f),
                UiTheme.notificationCardBorder(false, 0.4f));
        for (float pulse = 0f; pulse <= 1.0001f; pulse += 0.1f) {
            int legacy = ((int) (0x33 * pulse) << 24) | 0xEF4444;
            assertEquals(legacy, UiTheme.notificationHalo(pulse), "pulse=" + pulse);
        }
        assertEquals(0x00EF4444, UiTheme.notificationHalo(-1f));
        assertEquals((0x33 << 24) | 0xEF4444, UiTheme.notificationHalo(5f));
    }
}
