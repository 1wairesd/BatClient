package com.wairesd.batmine.batclient.core.physgun;

import com.wairesd.batmine.batclient.core.config.ClientSettings;

import java.util.Locale;

/**
 * Набор смещений рук от первого лица: физган и всё остальное.
 *
 * <p>Смещения лежат в {@link ClientSettings} плоскими полями (так их пишет
 * {@code batclient.json}), а соответствие «ось → поле» живёт здесь — один раз,
 * вместо двух копий в версиях. Методы только читают и меняют переданные
 * настройки; о сохранении и Minecraft здесь ничего не известно.</p>
 */
public enum ViewModelProfile {
    PHYSGUN("physgun", "Физган"),
    HAND("hand", "Остальное и пустая рука");

    /** Смещение руки дальше этого блока не разрешается — граница и у команды, и у редактора. */
    public static final double OFFSET_LIMIT = 1.0;
    /** Верхняя граница поля зрения руки, в градусах. */
    public static final double FOV_MAX = 120;

    /** Имя поднабора в команде (/batview physgun x 0.2). */
    public final String key;
    /** Имя набора в GUI и в выводе команды. */
    public final String title;

    ViewModelProfile(String key, String title) {
        this.key = key;
        this.title = title;
    }

    /** Вправо, в блоках. */
    public double x(ClientSettings c) {
        return this == PHYSGUN ? c.physgunViewX : c.handViewX;
    }

    /** Вперёд, в блоках. */
    public double y(ClientSettings c) {
        return this == PHYSGUN ? c.physgunViewY : c.handViewY;
    }

    /** Вверх, в блоках. */
    public double z(ClientSettings c) {
        return this == PHYSGUN ? c.physgunViewZ : c.handViewZ;
    }

    /** Поле зрения руки; 0 значит «как в игре». */
    public double fov(ClientSettings c) {
        return this == PHYSGUN ? c.physgunViewFov : c.handViewFov;
    }

    /**
     * Правка одной оси без сохранения: вызывающий сам решает, когда вызывать
     * {@link ClientSettings#update} (редактор со слайдерами пишет файл не каждый кадр).
     *
     * @param axis {@code 'x'}, {@code 'y'}, {@code 'z'}; любое другое значение — fov
     */
    public void write(ClientSettings c, char axis, double v) {
        boolean gun = this == PHYSGUN;
        switch (axis) {
            case 'x' -> { if (gun) c.physgunViewX = v; else c.handViewX = v; }
            case 'y' -> { if (gun) c.physgunViewY = v; else c.handViewY = v; }
            case 'z' -> { if (gun) c.physgunViewZ = v; else c.handViewZ = v; }
            default -> { if (gun) c.physgunViewFov = v; else c.handViewFov = v; }
        }
    }

    /** Возвращает набор к позициям игры. */
    public void reset(ClientSettings c) {
        if (this == PHYSGUN) {
            c.resetPhysgunView();
        } else {
            c.resetHandView();
        }
    }

    /** Есть ли смысл двигать матрицу рук в этом кадре. */
    public boolean hasOffset(ClientSettings c) {
        return x(c) != 0 || y(c) != 0 || z(c) != 0;
    }

    /**
     * Значение fov, которое уходит в настройку: ниже {@link BeamMath#FOV_MIN} градусов — «как в игре», то есть 0.
     * Одно правило для команды и для редактора, иначе они начали бы расходиться.
     */
    public static double normalizeFov(double v) {
        return v < BeamMath.FOV_MIN ? 0 : v;
    }

    /** Подсказка в редакторе: какой предмет держать в руке, чтобы правку было видно. */
    public String editHint() {
        return this == PHYSGUN ? "Возьми физган в руку" : "Возьми любой предмет или пустую руку";
    }

    /** Строка вывода /batview — общий текст для обеих версий. */
    public String describe(ClientSettings c) {
        return String.format(Locale.ROOT,
                "%s (%s): x (вправо) %.2f, y (вперёд) %.2f, z (вверх) %.2f, fov %s",
                title, key, x(c), y(c), z(c),
                SliderValue.format(fov(c), FOV_MAX));
    }
}
