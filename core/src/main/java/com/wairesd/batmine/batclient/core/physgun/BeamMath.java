package com.wairesd.batmine.batclient.core.physgun;

/**
 * Константы и чистые вычисления луча физгана — одна копия на обе версии.
 *
 * <p>Здесь нет ни одного поля состояния: только числа, которые раньше были
 * продублированы в {@code PhysgunBeam} обеих версий. Значения подобраны под
 * геометрию ленты (тоньше у дула, полный радиус через 1.5 блока) и менять их
 * можно только вместе с проверкой в игре.</p>
 */
public final class BeamMath {

    /** Максимум сегментов кривой: дальше глаже не становится, а вершин растёт линейно. */
    public static final int MAX_SEGMENTS = 160;
    /** Размер рабочих массивов: сегментов n, точек n + 1. */
    public static final int CAP = MAX_SEGMENTS + 1;

    public static final float CORE_RADIUS = 0.028f;
    public static final float STREAK_RADIUS = 0.075f;
    public static final float HALO_RADIUS = 0.15f;

    // ── Рецепт слоёв: какие цвета, альфа и сдвиги даются каждому слою. Меняется только вместе
    // с проверкой в игре — и обязательно одинаково в обеих версиях, иначе луч начал бы выглядеть по-разному.
    /** Сердцевина: выбеленная и почти непрозрачная. */
    public static final int CORE_TINT = 0xFFFFFF;
    public static final float CORE_TINT_MIX = 0.65f;
    public static final float CORE_ALPHA = 0.95f;
    /** Сухое свечение: полосы маяка и широкий ореол. */
    public static final float STREAK_ALPHA = 0.55f;
    public static final float HALO_ALPHA = 0.28f;
    /** Мокрое свечение: тонировано водой и затемнено (26.3 рисует его в общем прозрачном слое). */
    public static final int WET_TINT = 0x3F76E4;
    public static final float WET_TINT_MIX = 0.35f;
    public static final float WET_STREAK_ALPHA = 0.38f;
    public static final float WET_HALO_ALPHA = 0.18f;
    /** Сдвиг слоя вдоль вектора к камере: разводит слои по глубине, чтобы они не дрались за неё. */
    public static final double STREAK_LIFT = -0.004;
    public static final double HALO_LIFT = -0.008;
    /** Прокрутка полос: множитель текстуры вдоль луча и скорость сдвига кадра. */
    public static final double STREAK_V_SCALE = 0.5;
    public static final double SCROLL_SPEED = 0.7;

    /** Muzzle with raised arms: shoulder height, sideways, and how far along the view direction the gun reaches. */
    public static final double ARMS_HEIGHT = 1.36;
    public static final double ARMS_SIDE = 0.12;
    public static final double ARMS_REACH = 0.95;
    /** Приседание поднимает дуло ниже — та же поправка, что и в позе модели. */
    public static final double SNEAK_SCALE = 0.85;

    /** Сервер переотправляет луч каждые несколько секунд; потерянный пакет "стоп" не оставит луч навсегда. */
    public static final long EXPIRE_NANOS = 12_000_000_000L;
    /** Позиция руки из миксина модели актуальна этот промежуток; дальше считаем по телу. */
    public static final long HAND_FRESH_NANOS = 200_000_000L;
    /** Луч короче этого расстояния не рисуется: лента складывается в точку. */
    public static final double MIN_LENGTH = 0.4;

    /** LightTexture в 26.3 убран, но упакованный свет тот же: block 15 | sky 15. */
    public static final int FULL_BRIGHT = 0xF000F0;

    /** Профиль слайдера: ниже этого значения fov считается «как в игре». */
    public static final double FOV_MIN = 30;

    private BeamMath() {
    }

    /**
     * ~6 сегментов на блок, но не меньше 16 (иначе кривая заметна ступенями на
     * коротких лучах) и не больше {@link #MAX_SEGMENTS}.
     */
    public static int segmentCount(double len) {
        int n = (int) (len * 6);
        return Math.max(16, Math.min(MAX_SEGMENTS, n));
    }

    /** Луч протух, если от последней весточки от сервера прошло больше {@link #EXPIRE_NANOS}. */
    public static boolean expired(long now, long seen) {
        return now - seen > EXPIRE_NANOS;
    }

    /** Позиция руки ещё свежая, если миксин модели обновлял её в пределах {@link #HAND_FRESH_NANOS}. */
    public static boolean handFresh(long now, long at) {
        return now - at < HAND_FRESH_NANOS;
    }

    /** ARGB из RGB и альфы 0..1. */
    public static int argb(int rgb, float alpha) {
        return ((int) (alpha * 255) << 24) | (rgb & 0xFFFFFF);
    }

    /** Линейное смешивание двух RGB; t = 0 даёт a, t = 1 даёт b. */
    public static int mix(int a, int b, float t) {
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return (r << 16) | (g << 8) | bl;
    }

    /** Все ли сегменты под водой (тогда «сухое» свечение рисовать не нужно). */
    public static boolean allWet(boolean[] wet, int n) {
        for (int i = 0; i < n; i++) {
            if (!wet[i]) {
                return false;
            }
        }
        return true;
    }

    /**
     * Целочисленное окно блока, содержащее дробную координату.
     *
     * <p>Совпадает с {@code Mth.floor}/{@code MathHelper.floor} обеих версий, включая
     * {@code NaN} (оба дают 0) и значения за пределами int — иначе проверка воды
     * расходилась бы с прежним кодом на битых кадрах.</p>
     */
    public static int floor(double value) {
        int i = (int) value;
        return value < (double) i ? i - 1 : i;
    }
}
