package com.wairesd.batmine.batclient.core.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Характеризация строки-переключателя: размеры, высота и анимация совпадают с
 * прежним {@code BatClientScreen.ModernToggle} обеих версий (там формулы были
 * идентичны, различался только способ измерить описание).
 */
class SwitchStyleTest {

    /** Дословный прежний computeHeight: textW, titleH = 8 + lineHeight, +2 и +7. */
    private static int legacyHeight(int lineHeight, boolean hasDesc, int descHeight) {
        int titleH = 8 + lineHeight;
        return hasDesc ? titleH + 2 + descHeight + 7 : titleH + 7;
    }

    /** Дословное прежнее условие пустого описания. */
    private static boolean legacyHasDesc(String desc) {
        return desc != null && !desc.isBlank();
    }

    @Test
    @DisplayName("константы геометрии не изменились")
    void constantsAreUnchanged() {
        assertEquals(30, SwitchStyle.SWITCH_W);
        assertEquals(14, SwitchStyle.SWITCH_H);
        assertEquals(8, SwitchStyle.SWITCH_GAP);
        assertEquals(8, SwitchStyle.INNER_PAD);
    }

    @Test
    @DisplayName("ширина текста = rowW - тумблер - промежуток - два отступа")
    void textWidthMatchesLegacy() {
        for (int rowW = 60; rowW <= 600; rowW += 7) {
            assertEquals(rowW - 30 - 8 - 8 * 2, SwitchStyle.textWidth(rowW), "rowW=" + rowW);
        }
    }

    @Test
    @DisplayName("условие «есть описание» прежнее: null и пробелы — описания нет")
    void descriptionEmptinessMatchesLegacy() {
        String[] descs = { null, "", " ", "   ", "\t\n", "a", "Скрывает голограммы за блоками", " 0 " };
        for (String desc : descs) {
            assertEquals(legacyHasDesc(desc), SwitchStyle.hasDescription(desc), "описание «" + desc + "»");
        }
    }

    @Test
    @DisplayName("высота строки совпадает с прежней на реальных метриках шрифта")
    void heightMatchesLegacy() {
        int[] lineHeights = { 9, 10, 11, 18 };
        for (int lineHeight : lineHeights) {
            assertEquals(legacyHeight(lineHeight, false, 0), SwitchStyle.height(lineHeight, 0),
                    "без описания, lineHeight=" + lineHeight);
            for (int lines = 1; lines <= 4; lines++) {
                int descHeight = lines * lineHeight;
                assertEquals(legacyHeight(lineHeight, true, descHeight),
                        SwitchStyle.height(lineHeight, descHeight),
                        lineHeight + "×" + lines + " строк");
            }
            // 26.x считает descHeight через wordWrapHeight — он не кратен строке
            assertEquals(legacyHeight(lineHeight, true, 2 * lineHeight + 1),
                    SwitchStyle.height(lineHeight, 2 * lineHeight + 1));
        }
        assertEquals(legacyHeight(9, false, 0), SwitchStyle.height(9, -5),
                "отрицательная высота описания = описания нет");
    }

    @Test
    @DisplayName("описание начинается на 8 + lineHeight + 2 от верха строки")
    void descYMatchesLegacy() {
        assertEquals(120 + 8 + 9 + 2, SwitchStyle.descY(120, 9));
    }

    @Test
    @DisplayName("дорожка и бегунок считаются как раньше")
    void knobGeometryMatchesLegacy() {
        for (int rowX = 0; rowX <= 200; rowX += 13) {
            int rowW = 376;   // contentInnerW вкладки оптимизаций при 520px панели
            int legacySx = rowX + rowW - 30 - 8;
            assertEquals(legacySx, SwitchStyle.trackX(rowX, rowW), "sx при rowX=" + rowX);
        }
        assertEquals(14 - 4, SwitchStyle.knobSize());
        assertEquals(30 - 10 - 5, SwitchStyle.knobTravel());

        int trackY = 100;
        assertEquals(trackY + (14 - 10) / 2, SwitchStyle.knobY(trackY));

        // kx = sx + 3 + (int)(knobTravel * anim)
        int sx = 361;
        for (float anim = 0f; anim <= 1.0001f; anim += 0.07f) {
            assertEquals(sx + 3 + (int) (15 * anim), SwitchStyle.knobX(sx, anim), "anim=" + anim);
        }
        assertEquals(sx + 3, SwitchStyle.knobX(sx, 0f), "выключенный бегунок начинается с отступа 3");
        assertEquals(sx + 18, SwitchStyle.knobX(sx, 1f));
        // формула прежняя, без зажима: anim из ease() всегда остаётся в 0..1
        assertEquals(sx + 3 + (int) (15 * -1f), SwitchStyle.knobX(sx, -1f));
    }

    @Test
    @DisplayName("шаг анимации = прежний anim + (target - anim) * min(1, delta * 0.4)")
    void easeMatchesLegacy() {
        float[] deltas = { 0f, 0.1f, 1f, 2.5f, 10f, 100f };
        for (boolean on : new boolean[] { false, true }) {
            for (float anim = -0.2f; anim <= 1.2f; anim += 0.1f) {
                for (float delta : deltas) {
                    float target = on ? 1f : 0f;
                    float legacy = anim + (target - anim) * Math.min(1f, delta * 0.4f);
                    assertEquals(legacy, SwitchStyle.ease(anim, on, delta), 1e-9f,
                            "anim=" + anim + " delta=" + delta + " on=" + on);
                }
            }
        }
        // Полный кадр при delta >= 2.5 догоняет цель за один шаг
        assertEquals(1f, SwitchStyle.ease(0f, true, 10f), 1e-9f);
        assertEquals(0f, SwitchStyle.ease(1f, false, 10f), 1e-9f);
    }
}
