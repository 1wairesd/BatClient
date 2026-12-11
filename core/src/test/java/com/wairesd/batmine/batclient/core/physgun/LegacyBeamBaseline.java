package com.wairesd.batmine.batclient.core.physgun;

import java.nio.ByteBuffer;
import java.util.Iterator;
import java.util.Map;

/**
 * Дословные копии расчётов и правил, которые до C5 жили в {@code PhysgunBeam} и
 * {@code PhysgunScroll} обеих версий. Нужны только тестами: они доказывают, что
 * перенос в ядро не изменил ни одного числа и ни одной ветки.
 *
 * <p>Код скопирован из коммита {@code 65ed7ee} с одной заменой — {@code Vec3d}
 * разложен на скаляры. Порядок арифметики сохранён намеренно: сравнение идёт
 * побитово, а не с допуском.</p>
 */
final class LegacyBeamBaseline {

    static final int MAX_SEGMENTS = 160;
    static final int CAP = MAX_SEGMENTS + 1;

    final double[] px = new double[CAP], py = new double[CAP], pz = new double[CAP];
    final double[] tx = new double[CAP], ty = new double[CAP], tz = new double[CAP];
    final double[] dist = new double[CAP];
    final double[] LX = new double[CAP], LY = new double[CAP], LZ = new double[CAP];
    final double[] HX = new double[CAP], HY = new double[CAP], HZ = new double[CAP];
    int n;

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** Кривая + качание + пробег: тело {@code PhysgunBeam.draw} до вызова {@code strip}. */
    void draw(double sx, double sy, double sz,
              double ex, double ey, double ez,
              double dirX, double dirY, double dirZ,
              double refUpX, double refUpY, double refUpZ,
              double len, double time) {
        n = clamp((int) (len * 6), 16, MAX_SEGMENTS);
        double cx = sx + dirX * len * 0.45, cy = sy + dirY * len * 0.45, cz = sz + dirZ * len * 0.45;
        for (int i = 0; i <= n; i++) {
            double t = (double) i / n;
            double a = (1 - t) * (1 - t), b = 2 * (1 - t) * t, c = t * t;
            px[i] = a * sx + b * cx + c * ex;
            py[i] = a * sy + b * cy + c * ey;
            pz[i] = a * sz + b * cz + c * ez;
            double dx = 2 * (1 - t) * (cx - sx) + 2 * t * (ex - cx);
            double dy = 2 * (1 - t) * (cy - sy) + 2 * t * (ey - cy);
            double dz = 2 * (1 - t) * (cz - sz) + 2 * t * (ez - cz);
            double dl = dx * dx + dy * dy + dz * dz;
            if (dl < 1.0E-9) {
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
        double qx = 0, qy = 0, qz = 0;
        boolean havePrev = false;
        for (int i = 0; i <= n; i++) {
            double tX = tx[i], tY = ty[i], tZ = tz[i];
            double ax, ay, az;
            if (havePrev) {
                double d = qx * tX + qy * tY + qz * tZ;
                ax = qx - tX * d;
                ay = qy - tY * d;
                az = qz - tZ * d;
            } else {
                ax = tY * refUpZ - tZ * refUpY;
                ay = tZ * refUpX - tX * refUpZ;
                az = tX * refUpY - tY * refUpX;
            }
            double al = ax * ax + ay * ay + az * az;
            if (al < 1.0E-6) {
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
        dist[0] = 0;
        for (int i = 1; i <= n; i++) {
            double dx = px[i] - px[i - 1], dy = py[i] - py[i - 1], dz = pz[i] - pz[i - 1];
            dist[i] = dist[i - 1] + Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
    }

    /**
     * Тело прежнего {@code PhysgunStrip}: сначала шесть рабочих массивов в мировых
     * координатах, затем вершины со вычитанием камеры.
     *
     * @param outP куда положить ровно те шесть чисел на точку, что уходили в {@code vertex(..)}
     */
    void strip(double camX, double camY, double camZ, double r, double lift,
               double vScale, double vScroll, double time, float[] outP, float[] outV) {
        for (int i = 0; i <= n; i++) {
            double vx = camX - px[i], vy = camY - py[i], vz = camZ - pz[i];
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
            double ax = ty[i] * vz - tz[i] * vy;
            double ay = tz[i] * vx - tx[i] * vz;
            double az = tx[i] * vy - ty[i] * vx;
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
            double grow = 0.3 + 0.7 * Math.min(1.0, dist[i] / 1.5);
            double pulse = 1.0 + 0.08 * Math.sin(dist[i] * 2.2 - time * 7);
            double w = r * grow * pulse;
            double mx = px[i] + vx * lift, my = py[i] + vy * lift, mz = pz[i] + vz * lift;
            LX[i] = mx - ax * w;
            LY[i] = my - ay * w;
            LZ[i] = mz - az * w;
            HX[i] = mx + ax * w;
            HY[i] = my + ay * w;
            HZ[i] = mz + az * w;
        }
        for (int i = 0; i <= n; i++) {
            int o = i * 6;
            outP[o] = (float) (LX[i] - camX);
            outP[o + 1] = (float) (LY[i] - camY);
            outP[o + 2] = (float) (LZ[i] - camZ);
            outP[o + 3] = (float) (HX[i] - camX);
            outP[o + 4] = (float) (HY[i] - camY);
            outP[o + 5] = (float) (HZ[i] - camZ);
            outV[i] = (float) (dist[i] * vScale - vScroll);
        }
    }

    /** Окно блока для проверки воды — прежняя тройка {@code MathHelper.floor}. */
    int blockX(int i) {
        return floor((px[i] + px[i + 1]) * 0.5);
    }

    static int floor(double value) {
        int i = (int) value;
        return value < (double) i ? i - 1 : i;
    }

    static int argb(int rgb, float alpha) {
        return ((int) (alpha * 255) << 24) | (rgb & 0xFFFFFF);
    }

    static int mix(int a, int b, float t) {
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return (r << 16) | (g << 8) | bl;
    }

    static boolean allWet(boolean[] wet, int n) {
        for (int i = 0; i < n; i++) {
            if (!wet[i]) {
                return false;
            }
        }
        return true;
    }

    // ── сетевой слой ──────────────────────────────────────────────────────────

    /** Результат прежней цепочки if/else-if в приёмнике {@code StatePayload}. */
    record LegacyMessage(int kind, int holder, int target, int rgb) {
        static final int NONE = 0, PING = 1, HOLD_ON = 2, HOLD_OFF = 3, ADD = 4, REMOVE = 5;
    }

    static LegacyMessage decode(byte[] d) {
        if (d.length == 1 && d[0] == 4) {
            return new LegacyMessage(LegacyMessage.PING, 0, 0, 0);
        } else if (d.length == 1) {
            return new LegacyMessage(d[0] == 1 ? LegacyMessage.HOLD_ON : LegacyMessage.HOLD_OFF, 0, 0, 0);
        } else if (d.length == 12 && d[0] == 2) {
            ByteBuffer b = ByteBuffer.wrap(d, 1, 11);
            int holderId = b.getInt();
            int targetId = b.getInt();
            int rgb = ((b.get() & 255) << 16) | ((b.get() & 255) << 8) | (b.get() & 255);
            return new LegacyMessage(LegacyMessage.ADD, holderId, targetId, rgb);
        } else if (d.length == 5 && d[0] == 3) {
            return new LegacyMessage(LegacyMessage.REMOVE, ByteBuffer.wrap(d, 1, 4).getInt(), 0, 0);
        }
        return new LegacyMessage(LegacyMessage.NONE, 0, 0, 0);
    }

    /** Прежнее решение о длине полезной нагрузки пакета. */
    static int payloadLimit(int readable) {
        return Math.min(readable, 64);
    }

    // ── реестр лучей ──────────────────────────────────────────────────────────

    static final long EXPIRE_NANOS = 12_000_000_000L;
    static final long HAND_FRESH_NANOS = 200_000_000L;

    /** Прежний приватный класс {@code PhysgunBeam.Beam}. */
    static final class LegacyBeam {
        int target;
        int rgb;
        long seen;
        boolean[] wet;
        boolean anyWet;
        long wetTick = Long.MIN_VALUE;
        int wetN;
    }

    /** Прежний {@code PhysgunBeam.add}. */
    static void legacyAdd(Map<Integer, LegacyBeam> beams, int holder, int target, int rgb, long now) {
        LegacyBeam b = beams.computeIfAbsent(holder, k -> new LegacyBeam());
        b.target = target;
        b.rgb = rgb & 0xFFFFFF;
        b.seen = now;
    }

    /** Прежнее удаление: луч и его рука уходят вместе. */
    static void legacyRemove(Map<Integer, LegacyBeam> beams, Map<Integer, LegacyHand> hands, int holder) {
        beams.remove(holder);
        hands.remove(holder);
    }

    /** Прежний цикл протухания в начале {@code collect}: лучи да, руки нет. */
    static int legacyPrune(Map<Integer, LegacyBeam> beams, long now) {
        int removed = 0;
        for (Iterator<LegacyBeam> it = beams.values().iterator(); it.hasNext(); ) {
            LegacyBeam b = it.next();
            if (now - b.seen > EXPIRE_NANOS) {
                it.remove();
                removed++;
            }
        }
        return removed;
    }

    /** Прежняя пара if из {@code submitBeam}, решающая, пересчитывать ли воду. */
    static boolean legacyNeedsWater(LegacyBeam b, int n, long tick) {
        if (b.wet == null || b.wet.length < n) {
            b.wet = new boolean[CAP];
            b.wetTick = Long.MIN_VALUE;
        }
        return b.wetTick != tick || b.wetN != n;
    }

    // ── положение дула и прокрутка ────────────────────────────────────────────

    /** Прежний приватный класс {@code PhysgunBeam.Hand}. */
    static final class LegacyHand {
        double x, y, z;
        long at;
    }

    /** Прежнее {@code PhysgunBeam.setHand}. */
    static void legacySetHand(Map<Integer, LegacyHand> hands, int holder, double x, double y, double z, long now) {
        LegacyHand h = hands.computeIfAbsent(holder, k -> new LegacyHand());
        h.x = x;
        h.y = y;
        h.z = z;
        h.at = now;
    }

    /**
     * Дословная копия «модель → мир» из {@code PhysgunArmPoseMixin} обеих версий
     * (git HEAD, строки после `rotationZYX`). Типы сохранены: `k`, `mx`, `my`, `mz`
     * считались в float, и побитовый результат зависит именно от этого.
     */
    static double[] legacyMuzzle(float vx, float vy, float vz, float scale, float bodyYaw) {
        float k = 0.9375f * scale;
        double mx = -vx * k;
        double my = (1.501f - vy) * k;
        double mz = vz * k;
        double th = Math.toRadians(180.0 - bodyYaw);
        double cos = Math.cos(th);
        double sin = Math.sin(th);
        return new double[]{mx * cos + mz * sin, my, -mx * sin + mz * cos};
    }

    /** Прежние статические поля {@code PhysgunScroll.holding/holdingSeen}. */
    static final class LegacyScroll {
        boolean holding;
        long seen;
    }

    /**
     * Прежняя первая половина {@code PhysgunScroll.onScroll}: протухание и решение,
     * брать ли прокрутку. Отправка пакета — версионное дело, её здесь нет.
     */
    static boolean legacyTakesScroll(LegacyScroll s, long now, double vertical, boolean lock) {
        if (s.holding && now - s.seen > 5_000_000_000L) {
            s.holding = false;
        }
        return s.holding && vertical != 0 && lock;
    }

    /** Прежнее {@code PhysgunScroll.update}-подтверждение: {@code holding = d[0] == 1; holdingSeen = now;}. */
    static void legacyHolding(LegacyScroll s, boolean held, long now) {
        s.holding = held;
        s.seen = now;
    }

    // ── viewmodel и слайдеры ──────────────────────────────────────────────────

    /**
     * Прежний {@code Profile.set}: своё поле для физгана и своё для остального,
     * любое значение оси кроме x/y/z пишет fov.
     *
     * @param eight восемь текущих значений: physgun x,y,z,fov затем hand x,y,z,fov
     * @return те же восемь значений после правки
     */
    static double[] legacySet(boolean gun, char axis, double v, double[] eight) {
        int base = gun ? 0 : 4;
        switch (axis) {
            case 'x' -> eight[base] = v;
            case 'y' -> eight[base + 1] = v;
            case 'z' -> eight[base + 2] = v;
            default -> eight[base + 3] = v;
        }
        return eight;
    }

    /** Прежняя строка {@code PhysgunViewCommand.line}. */
    static String legacyLine(String title, String key, double x, double y, double z, double fov) {
        return String.format(java.util.Locale.ROOT,
                "%s (%s): x (вправо) %.2f, y (вперёд) %.2f, z (вверх) %.2f, fov %s",
                title, key, x, y, z,
                fov >= 30 ? String.format(java.util.Locale.ROOT, "%.0f", fov) : "как в игре");
    }

    /** Прежнее {@code ValueSlider.real} целиком: из позиции ползунка в значение настройки. */
    static double legacyReal(double value, double min, double max) {
        double v = min + value * (max - min);
        return max > 2 ? Math.round(v) : Math.round(v * 100) / 100.0;
    }

    /** Прежнее {@code ValueSlider.updateMessage}: подпись без префикса метки. */
    static String legacyLabel(double v, double max) {
        return max > 2
                ? (v < 30 ? "как в игре" : String.format(java.util.Locale.ROOT, "%.0f", v))
                : String.format(java.util.Locale.ROOT, "%.2f", v);
    }

    /** Прежняя позиция ползунка из конструктора {@code ValueSlider}. */
    static double legacyNorm(double v, double min, double max) {
        return (Math.max(min, Math.min(max, v)) - min) / (max - min);
    }
}
