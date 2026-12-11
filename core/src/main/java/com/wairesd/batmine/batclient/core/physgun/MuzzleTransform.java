package com.wairesd.batmine.batclient.core.physgun;

/**
 * Дуло из системы координат модели — в мировые: одна арифметика на обе версии.
 *
 * <p>Рендер игрока масштабирует модель (0.9375 для игрока), опускает её на 1.501 и
 * разворачивает на 180° − bodyYaw. Эти числа взяты из vanilla и обязаны совпадать в
 * 1.21.11 и 26.3: разойдутся — и начало луча поехало бы по-разному в двух версиях,
 * что выглядит как «дуло не совпадает с стволом». Зависит от маппинга только то, где
 * взять позы руки и масштаб сущности, — это остаётся в миксине.</p>
 *
 * <p>Порядок операций и типы сохранены прежние, включая float-арифметику: сверка с
 * дословной копией {@code LegacyBeamBaseline.legacyMuzzle} идёт побитово.</p>
 */
public final class MuzzleTransform {

    /** Масштаб модели игрока в ванилле. */
    public static final float PLAYER_SCALE = 0.9375f;
    /** На сколько рендер опускает модель при переходе в мировые координаты. */
    public static final float RENDERER_DROP = 1.501f;
    /** Модель развёрнута на 180° − bodyYaw. */
    public static final double RENDERER_TURN = 180.0;
    /** Пикселей модели в одном блоке. */
    public static final float PIXELS_PER_BLOCK = 16.0f;

    private MuzzleTransform() {
    }

    /**
     * Пересчитывает дуло и тут же обновляет реестр. Возвращать три числа ядро не может
     * без массива или объекта, а общего изменяемого состояния здесь нет намеренно:
     * миксин вызывает метод каждый кадр на каждого игрока.
     *
     * @param vx            дуло по X в модельном пространстве, блоки
     * @param vy            дуло по Y в модельном пространстве, блоки
     * @param vz            дуло по Z в модельном пространстве, блоки
     * @param modelScale    масштаб модели сущности из состояния рендера
     * @param bodyYawDegrees угол тела из состояния рендера, градусы
     */
    public static void apply(BeamTable table, int holder, float vx, float vy, float vz,
                             float modelScale, double bodyYawDegrees) {
        float k = PLAYER_SCALE * modelScale;
        double mx = -vx * k;
        double my = (RENDERER_DROP - vy) * k;
        double mz = vz * k;
        double th = Math.toRadians(RENDERER_TURN - bodyYawDegrees);
        double cos = Math.cos(th);
        double sin = Math.sin(th);
        table.setHand(holder, mx * cos + mz * sin, my, -mx * sin + mz * cos, System.nanoTime());
    }
}
