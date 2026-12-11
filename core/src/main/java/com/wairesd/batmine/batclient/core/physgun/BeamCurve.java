package com.wairesd.batmine.batclient.core.physgun;

/**
 * Кривая луча: точки, касательные, пробег. Одна на все лучи кадра — массивы
 * переиспользуются, поэтому аллокаций на кадр здесь нет.
 *
 * <p>Луч выходит из дула вдоль направления взгляда и изгибается к цели
 * (квадратичная кривая Безье), а затем мягко «колышется» в плоскости,
 * перенесённой вдоль касательной. Всё это — чистая математика, одинаковая в
 * 1.21.11 и 26.3; различается только то, куда потом уходят вершины.</p>
 */
public final class BeamCurve {

    public final double[] px = new double[BeamMath.CAP];
    public final double[] py = new double[BeamMath.CAP];
    public final double[] pz = new double[BeamMath.CAP];
    /** Касательная (нормализованная производная Безье) — без неё стыки сегментов заметны. */
    public final double[] tx = new double[BeamMath.CAP];
    public final double[] ty = new double[BeamMath.CAP];
    public final double[] tz = new double[BeamMath.CAP];
    /** Накопленная длина вдоль кривой: по ней считаются толщина, пульс и прокрутка текстуры. */
    public final double[] dist = new double[BeamMath.CAP];

    /** Число сегментов в текущей кривой; точек на одно больше. */
    public int n;

    /**
     * Пересчитывает кривую.
     *
     * @param len расстояние от старта до цели — оно задаёт длину «ручки» изгиба
     * @param upx/upy/upz ориентация «верха» для начального отклонения (обычно up камеры)
     * @param time время в секундах, от него зависит фаза колебания
     */
    public void build(double sx, double sy, double sz,
                      double ex, double ey, double ez,
                      double dirX, double dirY, double dirZ,
                      double upX, double upY, double upZ,
                      double len, double time) {
        int n = this.n = BeamMath.segmentCount(len);
        // много коротких сегментов (~6 на блок), чтобы кривая выглядела гладкой, а не ступенчатой
        // луч выходит вдоль направления взгляда и изгибается к цели (квадратичная Безье)
        double cx = sx + dirX * len * 0.45, cy = sy + dirY * len * 0.45, cz = sz + dirZ * len * 0.45;
        for (int i = 0; i <= n; i++) {
            double t = (double) i / n;
            double a = (1 - t) * (1 - t), bw = 2 * (1 - t) * t, c = t * t;
            px[i] = a * sx + bw * cx + c * ex;
            py[i] = a * sy + bw * cy + c * ey;
            pz[i] = a * sz + bw * cz + c * ez;
            // точная касательная (производная Безье) — без неё стыки сегментов заметны
            double dx = 2 * (1 - t) * (cx - sx) + 2 * t * (ex - cx);
            double dy = 2 * (1 - t) * (cy - sy) + 2 * t * (ey - cy);
            double dz = 2 * (1 - t) * (cz - sz) + 2 * t * (ez - cz);
            double dl = dx * dx + dy * dy + dz * dz;
            if (dl < 1.0E-9) {
                // вырожденная кривая (старт = цель): держим направление взгляда, чтобы не делить на ноль
                tx[i] = dirX;
                ty[i] = dirY;
                tz[i] = dirZ;
            } else {
                dl = Math.sqrt(dl);
                tx[i] = dx / dl;
                ty[i] = dy / dl;
                tz[i] = dz / dl;
            }
        }
        wobble(upX, upY, upZ, time, n);
        accumulateDistance(n);
    }

    /**
     * Мягкое колебание перпендикулярно лучу, переносимое вдоль него, чтобы лента не скручивалась.
     * Отклонение применяется к точкам на месте, касательные остаются нетронутыми.
     */
    private void wobble(double upX, double upY, double upZ, double time, int n) {
        double qx = 0, qy = 0, qz = 0;
        boolean havePrev = false;
        for (int i = 0; i <= n; i++) {
            double tX = tx[i], tY = ty[i], tZ = tz[i];
            double ax, ay, az;
            if (havePrev) {
                // параллельный перенос: убираем из прежнего вектора компоненту вдоль новой касательной
                double d = qx * tX + qy * tY + qz * tZ;
                ax = qx - tX * d;
                ay = qy - tY * d;
                az = qz - tZ * d;
            } else {
                ax = tY * upZ - tZ * upY;
                ay = tZ * upX - tX * upZ;
                az = tX * upY - tY * upX;
            }
            double al = ax * ax + ay * ay + az * az;
            if (al < 1.0E-6) {
                // касательная совпала с «верхом»: берём перпендикуляр в горизонтальной плоскости
                ax = -tZ;
                ay = 0;
                az = tX;
                al = ax * ax + az * az;
                if (al < 1.0E-6) {
                    ax = 1;
                    az = 0;
                    al = 1;
                }
            }
            al = Math.sqrt(al);
            qx = ax / al;
            qy = ay / al;
            qz = az / al;
            havePrev = true;
            double t = (double) i / n;
            double wave = Math.sin(t * Math.PI * 3 - time * 6) * 0.05 * Math.sin(t * Math.PI);
            px[i] += qx * wave;
            py[i] += qy * wave;
            pz[i] += qz * wave;
        }
    }

    private void accumulateDistance(int n) {
        dist[0] = 0;
        for (int i = 1; i <= n; i++) {
            double dx = px[i] - px[i - 1], dy = py[i] - py[i - 1], dz = pz[i] - pz[i - 1];
            dist[i] = dist[i - 1] + Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
    }

    /**
     * Окно блока посередине сегмента {@code i} — точка, по которой спрашиваем воду.
     * Середина, а не конец: иначе луч, вошедший в воду под углом, мокровал бы с запаздыванием на блок.
     */
    public int blockX(int i) {
        return BeamMath.floor((px[i] + px[i + 1]) * 0.5);
    }

    public int blockY(int i) {
        return BeamMath.floor((py[i] + py[i + 1]) * 0.5);
    }

    public int blockZ(int i) {
        return BeamMath.floor((pz[i] + pz[i + 1]) * 0.5);
    }
}
