package com.wairesd.batmine.batclient.core.ui;

import com.wairesd.batmine.batclient.core.config.ClientSettings;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Содержание вкладки «Оптимизации» — единый источник списка, текстов и порядка
 * (§11: «состояние экранов» и «изменение настроек» отделены от виджетов).
 *
 * <p>До этого список из восьми переключателей и псевдостроки режима был написан
 * дважды дословно, а в 26.x — ещё и третий раз: {@code renderOptScrollbar}
 * пересчитывал высоту, повторяя все описания строковыми литералами. Теперь
 * порядок, формулировки и то, какие настройки меняются, живут здесь; экран
 * превращает строки в виджеты.</p>
 *
 * <p>Запись идёт через {@link ClientSettings#update} — единую точку изменения
 * настройки (§10). Реакции, которые знает только версия (пересборка панели,
 * обновление возможностей физгана), возвращены как {@link Effect}, чтобы ядро
 * не ссылалось на версионные классы.</p>
 */
public final class OptimizationRows {

    private OptimizationRows() {}

    /** Высота строки режима — прежняя локальная константа {@code MODE_H}. */
    public static final int MODE_HEIGHT = 38;

    /** Что обязан сделать экран после изменения строки. */
    public enum Effect {
        /** Достаточно записи в конфиг. */
        NONE,
        /** Состав списка меняется (строка режима появляется/исчезает) — пересобрать панель. */
        REBUILD,
        /** Смена луча физгана: версию нужно попросить пересчитать возможности. */
        REFRESH_BEAM
    }

    /** Строка вкладки: переключатель настройки или циклер режима. */
    public sealed interface Row permits Row.Toggle, Row.Mode {

        /** Реакция экрана после изменения. */
        Effect effect();

        /** Переключатель булевой настройки. */
        record Toggle(String title, String desc, BooleanSupplier value, Consumer<Boolean> write,
                      Effect effect) implements Row {}

        /** Кнопка «Режим: …»; появляется только когда включено соответствующее состояние. */
        record Mode(Supplier<String> value, Consumer<String> write) implements Row {
            @Override public Effect effect() { return Effect.REBUILD; }
        }
    }

    /** Строки в порядке их отображения; {@code cfg} — активный синглтон настроек версии. */
    public static List<Row> forSettings(ClientSettings cfg) {
        List<Row> rows = new ArrayList<>();

        rows.add(new Row.Toggle("Скрытие голограмм", "Скрывает голограммы за блоками",
            () -> cfg.hologramOcclusion,
            val -> cfg.update(c -> c.hologramOcclusion = val),
            Effect.REBUILD));
        if (cfg.hologramOcclusion) {
            rows.add(new Row.Mode(() -> cfg.hologramOcclusionMode,
                val -> cfg.update(c -> c.hologramOcclusionMode = val)));
        }

        rows.add(new Row.Toggle("Скрытие частиц", "Не создаёт частицы за блоками",
            () -> cfg.particleCulling,
            val -> cfg.update(c -> c.particleCulling = val),
            Effect.NONE));
        rows.add(new Row.Toggle("Дедупликация пакетов", "Фильтрует дублирующиеся entity-пакеты",
            () -> cfg.packetDeduplication,
            val -> cfg.update(c -> c.packetDeduplication = val),
            Effect.NONE));
        rows.add(new Row.Toggle("Кэш рендера текста", "Переиспользует замеры текста",
            () -> cfg.textRenderCache,
            val -> cfg.update(c -> c.textRenderCache = val),
            Effect.NONE));
        rows.add(new Row.Toggle("Пропуск ArmorStand", "Не рендерит тело невидимых ArmorStand",
            () -> cfg.invisibleArmorStandSkip,
            val -> cfg.update(c -> c.invisibleArmorStandSkip = val),
            Effect.NONE));
        rows.add(new Row.Toggle("Физган: колесо не листает слот",
            "Пока держишь объект, колесо двигает его, а слот не меняется",
            () -> cfg.physgunScrollLock,
            val -> cfg.update(c -> c.physgunScrollLock = val),
            Effect.NONE));
        rows.add(new Row.Toggle("Физган: луч мода", "Рисует луч физгана модом вместо частиц сервера",
            () -> cfg.physgunBeam,
            val -> cfg.update(c -> c.physgunBeam = val),
            Effect.REFRESH_BEAM));
        rows.add(new Row.Toggle("Физган: поднимать руки",
            "Руки вперёд, как с арбалетом. Выкл: пушка у тела, луч из её ствола",
            () -> cfg.physgunRaiseArms,
            val -> cfg.update(c -> c.physgunRaiseArms = val),
            Effect.NONE));

        return rows;
    }
}
