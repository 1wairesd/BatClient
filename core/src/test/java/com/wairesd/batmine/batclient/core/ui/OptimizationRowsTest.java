package com.wairesd.batmine.batclient.core.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wairesd.batmine.batclient.core.config.ClientSettings;
import com.wairesd.batmine.batclient.core.ui.OptimizationRows.Effect;
import com.wairesd.batmine.batclient.core.ui.OptimizationRows.Row;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Характеризация вкладки «Оптимизации»: список строк, их тексты, порядок и
 * реакции совпадают с прежним {@code buildOptimizationTab} обеих версий. Это же
 * список раньше в третий раз переписывался литералами в
 * {@code BatClientScreen.renderOptScrollbar} (26.x) — проверяем, что высота из
 * него получается та же.
 */
class OptimizationRowsTest {

    /** Дословный прежний список: вид, заголовок, описание, реакция. */
    private static final Object[][] LEGACY = {
        { "toggle", "Скрытие голограмм", "Скрывает голограммы за блоками", Effect.REBUILD },
        { "mode", null, null, Effect.REBUILD },
        { "toggle", "Скрытие частиц", "Не создаёт частицы за блоками", Effect.NONE },
        { "toggle", "Дедупликация пакетов", "Фильтрует дублирующиеся entity-пакеты", Effect.NONE },
        { "toggle", "Кэш рендера текста", "Переиспользует замеры текста", Effect.NONE },
        { "toggle", "Пропуск ArmorStand", "Не рендерит тело невидимых ArmorStand", Effect.NONE },
        { "toggle", "Физган: колесо не листает слот",
            "Пока держишь объект, колесо двигает его, а слот не меняется", Effect.NONE },
        { "toggle", "Физган: луч мода", "Рисует луч физгана модом вместо частиц сервера", Effect.REFRESH_BEAM },
        { "toggle", "Физган: поднимать руки",
            "Руки вперёд, как с арбалетом. Выкл: пушка у тела, луч из её ствола", Effect.NONE },
    };

    private static List<String> describe(List<Row> rows) {
        List<String> out = new ArrayList<>();
        for (Row row : rows) {
            if (row instanceof Row.Toggle t) {
                out.add("toggle|" + t.title() + "|" + t.desc() + "|" + t.effect());
            } else {
                out.add("mode||" + row.effect());
            }
        }
        return out;
    }

    private static List<String> legacyExpected(boolean hologramOcclusion) {
        List<String> out = new ArrayList<>();
        for (Object[] e : LEGACY) {
            if ("mode".equals(e[0]) && !hologramOcclusion) continue;
            if ("mode".equals(e[0])) out.add("mode||" + e[3]);
            else out.add("toggle|" + e[1] + "|" + e[2] + "|" + e[3]);
        }
        return out;
    }

    @Test
    @DisplayName("состав, тексты и порядок строк совпадают с прежним списком")
    void rowsMatchLegacyList() {
        ClientSettings cfg = new ClientSettings();
        cfg.hologramOcclusion = true;
        assertEquals(legacyExpected(true), describe(OptimizationRows.forSettings(cfg)));
    }

    @Test
    @DisplayName("строка режима появляется только при включённом скрытии голограмм")
    void modeRowFollowsHologramFlag() {
        ClientSettings cfg = new ClientSettings();
        cfg.hologramOcclusion = false;
        assertEquals(legacyExpected(false), describe(OptimizationRows.forSettings(cfg)));
        assertEquals(8, OptimizationRows.forSettings(cfg).size());

        cfg.hologramOcclusion = true;
        List<Row> rows = OptimizationRows.forSettings(cfg);
        assertEquals(9, rows.size());
        assertInstanceOf(Row.Mode.class, rows.get(1));
    }

    @Test
    @DisplayName("высота содержимого считается из того же списка, что и строки")
    void totalHeightMatchesLegacyScrollbarSum() {
        ClientSettings cfg = new ClientSettings();
        cfg.hologramOcclusion = true;
        List<Row> rows = OptimizationRows.forSettings(cfg);

        // Прежний renderOptScrollbar: computeHeight по восьми описаниям + 38 на строку режима
        int lineHeight = 9, descLines = 1;
        int legacyTotal = 0;
        for (Row row : rows) {
            legacyTotal += row instanceof Row.Toggle
                    ? SwitchStyle.height(lineHeight, descLines * lineHeight)
                    : 38;
        }

        int[] heights = new int[rows.size()];
        for (int i = 0; i < rows.size(); i++) {
            heights[i] = rows.get(i) instanceof Row.Toggle
                    ? SwitchStyle.height(lineHeight, descLines * lineHeight)
                    : OptimizationRows.MODE_HEIGHT;
        }
        assertEquals(legacyTotal, ScrollGeometry.totalHeight(heights));
        assertEquals(38, OptimizationRows.MODE_HEIGHT);
    }

    @Test
    @DisplayName("переключатели пишут через update: валидация и сохранение — один вызов")
    void togglesWriteThroughUpdate() {
        ClientSettings cfg = new ClientSettings();
        int[] writes = { 0 };
        cfg.setStore(new ClientSettings.Store() {
            @Override public void write(ClientSettings settings) { writes[0]++; }
            @Override public void read(ClientSettings settings) {}
        });
        cfg.quickChatRepeatIntervalTicks = 0;   // невалидно: validate() обязан поправить

        List<Row> rows = OptimizationRows.forSettings(cfg);
        for (Row row : rows) {
            if (!(row instanceof Row.Toggle t)) continue;
            boolean before = t.value().getAsBoolean();
            int writesBefore = writes[0];
            t.write().accept(!before);
            assertEquals(!before, t.value().getAsBoolean(), t.title());
            assertEquals(writesBefore + 1, writes[0], "сохранение ровно один раз: " + t.title());
        }
        assertEquals(ClientSettings.MIN_REPEAT_INTERVAL_TICKS, cfg.quickChatRepeatIntervalTicks,
                "update() валидирует модель, как делал раньше");
    }

    @Test
    @DisplayName("циклер режима пишет hologramOcclusionMode и тоже сохраняет один раз")
    void modeRowWritesHologramMode() {
        ClientSettings cfg = new ClientSettings();
        int[] writes = { 0 };
        cfg.setStore(new ClientSettings.Store() {
            @Override public void write(ClientSettings settings) { writes[0]++; }
            @Override public void read(ClientSettings settings) {}
        });
        cfg.hologramOcclusionMode = "LINE";

        Row.Mode mode = (Row.Mode) OptimizationRows.forSettings(cfg).get(1);
        assertEquals("LINE", mode.value().get());
        mode.write().accept("PIXEL");
        assertEquals("PIXEL", cfg.hologramOcclusionMode);
        assertEquals(1, writes[0]);
        assertTrue(cfg.hologramOcclusion, "строка режима есть только при включённом переключателе");
    }
}
