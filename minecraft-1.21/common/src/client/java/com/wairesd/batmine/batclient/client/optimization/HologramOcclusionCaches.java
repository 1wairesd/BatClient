package com.wairesd.batmine.batclient.client.optimization;

import it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap;

/**
 * Кеши лучей проверки перекрытия голограмм (1.21.11) — §10, §13.
 *
 * <p>Раньше состояние лежало в статических полях {@code EntityLabelRendererMixin}.
 * Статические члены миксина не переносятся в целевой класс, поэтому миксин оставался
 * единственным владельцем кеша, а {@code RenderCaches} был вынужден импортировать пакет
 * {@code mixin} — получался цикл {@code client <-> mixin}. Здесь состояние отделено от
 * инъекций: миксин только читает и записывает кеш, единая точка сброса — {@link #reset()}.</p>
 *
 * <p>Хранилище осталось версионным (fastutil), а не в ядре: {@code CoreDependencyTest}
 * запрещает ядру зависеть от {@code it.unimi.dsi}, а лучи считаются каждый кадр и
 * примитивная карта не тратит объекты на боксинг. Поведение полностью совпадает с
 * прежним: тот же интервал пересчёта, тот же ключ, то же самообнуление при смене кадра.</p>
 */
public final class HologramOcclusionCaches {

    /** Значение «кадр ещё не начинался»: гарантирует сброс на первом обращении. */
    private static final int UNSET = Integer.MIN_VALUE;

    /** Луч «глаза -> метка»: пересчитывается каждые 2 кадра. */
    public static final Slot LABEL = new Slot();

    /** «Есть ли перекрытая метка рядом»: пересчитывается каждые 3 кадра. */
    public static final Slot NEARBY = new Slot();

    private HologramOcclusionCaches() {}

    /** Вызывается из {@code RenderCaches.reset()} на входе и выходе из мира: прежние координаты недействительны. */
    public static void reset() {
        LABEL.reset();
        NEARBY.reset();
    }

    /** Кеш одного луча: живёт не дольше интервала пересчёта. */
    public static final class Slot {

        private final Long2BooleanOpenHashMap values = new Long2BooleanOpenHashMap();
        private int frame = UNSET;

        /** Открыть кадр: всё, что посчитано в прежнем, забывается. */
        public void beginFrame(int now) {
            if (now == frame) {
                return;
            }
            values.clear();
            frame = now;
        }

        /** {@code null}, если луч ещё не проверялся в этом кадре. */
        public Boolean get(long key) {
            if (!values.containsKey(key)) {
                return null;
            }
            return values.get(key);
        }

        public void put(long key, boolean value) {
            values.put(key, value);
        }

        private void reset() {
            values.clear();
            frame = UNSET;
        }
    }
}
