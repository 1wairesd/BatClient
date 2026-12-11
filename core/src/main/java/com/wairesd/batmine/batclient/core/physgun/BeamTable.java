package com.wairesd.batmine.batclient.core.physgun;

import com.wairesd.batmine.batclient.core.config.ClientSettings;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * Живые лучи физгана: кто держит, что держит, каким цветом, и где у него дуло.
 *
 * <p>Раньше две копии этого реестра жили в {@code PhysgunBeam} каждой версии —
 * включая правила протухания и кэша воды. Теперь состояние принадлежит ядру, а
 * версионный слой отвечает лишь за то, чего ядро не знает: где взять сущности и
 * как нарисовать вершины.</p>
 *
 * <p>Всё состояние обновляется из клиентского потока (сеть → тик → рендер);
 * синхронизации здесь нет намеренно — она была бы дороже, чем редкая гонка за
 * лишний кадр, которая видна только как мигание луча.</p>
 */
public final class BeamTable {

    /** Один луч: держатель — это ключ таблицы. */
    public static final class Beam {
        public int target;
        public int rgb;
        /** Когда пакет продлил луч; по нему луч протухает, если «стоп» потерялся. */
        public long seen;
        /** Какие сегменты в воде; пересчитывается раз на тик, а не каждый кадр. */
        public boolean[] wet;
        public boolean anyWet;
        public long wetTick = Long.MIN_VALUE;
        public int wetN;

        /**
         * Нужно ли пересчитать воду, заодно выделяет массив, если его нет или он короче.
         *
         * <p>Длина зависит от числа сегментов, а оно меняется вместе с расстоянием до
         * цели — старый массив на 16 точек нельзя использовать для луча в 60 точек.</p>
         */
        public boolean wetStale(long tick, int n) {
            if (wet == null || wet.length < n) {
                wet = new boolean[BeamMath.CAP];
                wetTick = Long.MIN_VALUE;
            }
            return wetTick != tick || wetN != n;
        }

        /** Отмечает кэш воды обновлённым на тик {@code tick} при {@code n} сегментах. */
        public void wetRefreshed(long tick, int n, boolean any) {
            wetTick = tick;
            wetN = n;
            anyWet = any;
        }
    }

    /** Положение дула, которое миксин модели записывает в том же кадре. */
    public static final class Hand {
        public double x, y, z;
        public long at;
    }

    private final Map<Integer, Beam> beams = new HashMap<>();
    private final Map<Integer, Hand> hands = new HashMap<>();

    /** Сервер сказал, что {@code holder} держит {@code target} цветом {@code rgb}. */
    public void add(int holder, int target, int rgb, long now) {
        Beam b = beams.computeIfAbsent(holder, k -> new Beam());
        b.target = target;
        b.rgb = rgb & 0xFFFFFF;
        b.seen = now;
    }

    /** Убирает луч и его дуло: сущность исчезла или пакет «стоп» дошёл. */
    public void remove(int holder) {
        beams.remove(holder);
        hands.remove(holder);
    }

    public void clear() {
        beams.clear();
        hands.clear();
    }

    public boolean isEmpty() {
        return beams.isEmpty();
    }

    public int size() {
        return beams.size();
    }

    /** Живой вид на лучи; обход только для потока рендера. */
    public Set<Map.Entry<Integer, Beam>> entries() {
        return beams.entrySet();
    }

    /** Есть ли луч у держателя (без учёта настройки — её спрашивает вызывающий). */
    public boolean contains(int holder) {
        return beams.containsKey(holder);
    }

    /** Луч держателя или {@code null} — для точечного запроса вместо обхода {@link #entries()}. */
    public Beam get(int holder) {
        return beams.get(holder);
    }

    /** Рисуем ли луч и показываем ли поднятые руки. */
    public boolean raisesArms(int holder, ClientSettings cfg) {
        return cfg.physgunBeam && cfg.physgunRaiseArms && beams.containsKey(holder);
    }

    /** Есть смысл вычислять положение дула этого игрока. */
    public boolean tracks(int holder, ClientSettings cfg) {
        return beams.containsKey(holder) && cfg.physgunBeam;
    }

    /** Позиция дула от миксина модели. */
    public void setHand(int holder, double x, double y, double z, long now) {
        Hand h = hands.computeIfAbsent(holder, k -> new Hand());
        h.x = x;
        h.y = y;
        h.z = z;
        h.at = now;
    }

    /** Последняя позиция дула или {@code null}; свежесть проверяет {@link BeamMath#handFresh}. */
    public Hand hand(int holder) {
        return hands.get(holder);
    }

    /**
     * Убирает лучи, о которых сервер молчит дольше {@link BeamMath#EXPIRE_NANOS}.
     *
     * <p>Позиции рук не трогаем — как и раньше: рука обновляется миксином модели
     * независимо от луча, а лишние записи в map дешевле лишней синхронизации.</p>
     *
     * @return сколько лучей убрано
     */
    public int pruneExpired(long now) {
        int removed = 0;
        for (Iterator<Beam> it = beams.values().iterator(); it.hasNext(); ) {
            if (BeamMath.expired(now, it.next().seen)) {
                it.remove();
                removed++;
            }
        }
        return removed;
    }
}
