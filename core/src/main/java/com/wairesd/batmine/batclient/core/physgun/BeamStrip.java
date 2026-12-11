package com.wairesd.batmine.batclient.core.physgun;

/**
 * Одна лента луча, повёрнутая к камере: упакованные вершины и координата V.
 *
 * <p>Формат {@link #p} — по шесть чисел на точку:
 * {@code (lx, ly, lz, hx, hy, hz)} уже относительно камеры
 * (мир минус камера), поэтому версионный слой только обходит сегменты и вызывает
 * свой {@code VertexConsumer}. Стыкующиеся плоскости не используются — от них
 * были яркие швы и мерцание.</p>
 *
 * <p>Массивы выделяются один раз на объект и заполняются по месту: прежнее
 * решение держало шесть рабочих массивов {@code double} и копировало из них,
 * что давало лишний проход по точкам.</p>
 */
public final class BeamStrip {

    /** Сколько значений приходится на одну точку в {@link #p}. */
    public static final int FLOATS_PER_POINT = 6;

    public final float[] p = new float[BeamMath.CAP * FLOATS_PER_POINT];
    public final float[] v = new float[BeamMath.CAP];

    /** Секрет ring-пула: поколение, в котором буфер последний раз выдали (см. {@link StripPool}). */
    long generation;

    public int n;
    public int argb;
    /** Подмножество сегментов: -1 = все, 1 = только мокрые, 0 = только сухие. */
    public int only;
    /**
     * Кэш воды луча; ссылку не копируем — она обновляется раз в тик на месте,
     * и прежний код тоже читал её на момент отрисовки.
     */
    public boolean[] wet;

    /**
     * Пересчитывает ленту по готовой кривой.
     *
     * @param radius     половина ширины ленты в блоках
     * @param lift       сдвиг вдоль вектора к камере (разводит слои луча, чтобы они не дрались за глубину)
     * @param vScale     множитель прокрутки текстуры вдоль луча
     * @param vScroll    сдвиг прокрутки (оживляет «бегущие» полосы)
     * @param argb       цвет ленты с альфой
     * @param wet        кэш воды луча или {@code null}, когда фильтр не нужен
     * @param only       -1 = все сегменты, 1 = мокрые, 0 = сухие
     */
    public void build(BeamCurve c,
                      double camX, double camY, double camZ,
                      double radius, double lift, double vScale, double vScroll,
                      double time, int argb, boolean[] wet, int only) {
        int n = this.n = c.n;
        this.argb = argb;
        this.wet = wet;
        this.only = only;
        double[] cx = c.px, cy = c.py, cz = c.pz;
        double[] tX = c.tx, tY = c.ty, tZ = c.tz;
        double[] d = c.dist;
        for (int i = 0; i <= n; i++) {
            // вектор от точки к камере: лента всегда смотрит на камеру
            double vx = camX - cx[i], vy = camY - cy[i], vz = camZ - cz[i];
            double dc = Math.sqrt(vx * vx + vy * vy + vz * vz);
            if (dc < 1.0E-6) {
                vx = 0;
                vy = 0;
                vz = 1;
            } else {
                vx /= dc;
                vy /= dc;
                vz /= dc;
            }
            // боковой вектор = касательная × направление к камере
            double ax = tY[i] * vz - tZ[i] * vy;
            double ay = tZ[i] * vx - tX[i] * vz;
            double az = tX[i] * vy - tY[i] * vx;
            double al = ax * ax + ay * ay + az * az;
            if (al < 1.0E-9) {
                ax = 1;
                ay = 0;
                az = 0;
            } else {
                al = Math.sqrt(al);
                ax /= al;
                ay /= al;
                az /= al;
            }
            // тоньше у дула, полная ширина после первых 1.5 блоков; вдоль луча идёт медленный пульс
            double grow = 0.3 + 0.7 * Math.min(1.0, d[i] / 1.5);
            double pulse = 1.0 + 0.08 * Math.sin(d[i] * 2.2 - time * 7);
            double w = radius * grow * pulse;
            double mx = cx[i] + vx * lift, my = cy[i] + vy * lift, mz = cz[i] + vz * lift;
            int o = i * FLOATS_PER_POINT;
            p[o] = (float) (mx - ax * w - camX);
            p[o + 1] = (float) (my - ay * w - camY);
            p[o + 2] = (float) (mz - az * w - camZ);
            p[o + 3] = (float) (mx + ax * w - camX);
            p[o + 4] = (float) (my + ay * w - camY);
            p[o + 5] = (float) (mz + az * w - camZ);
            v[i] = (float) (d[i] * vScale - vScroll);
        }
    }

    /** Рисовать ли сегмент {@code i} при текущем фильтре мокрых/сухих. */
    public boolean drawsSegment(int i) {
        return only < 0 || wet == null || wet[i] == (only == 1);
    }

    /** Левая точка {@code i}: координаты x/y/z. */
    public float lx(int i) { return p[i * FLOATS_PER_POINT]; }

    public float ly(int i) { return p[i * FLOATS_PER_POINT + 1]; }

    public float lz(int i) { return p[i * FLOATS_PER_POINT + 2]; }

    public float hx(int i) { return p[i * FLOATS_PER_POINT + 3]; }

    public float hy(int i) { return p[i * FLOATS_PER_POINT + 4]; }

    public float hz(int i) { return p[i * FLOATS_PER_POINT + 5]; }
}
