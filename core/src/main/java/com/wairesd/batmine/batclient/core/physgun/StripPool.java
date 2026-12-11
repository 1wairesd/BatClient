package com.wairesd.batmine.batclient.core.physgun;

/**
 * Переиспользуемые буферы лент для отложенной отрисовки.
 *
 * <p>26.3 отдаёт геометрию в {@code SubmitNodeCollector}, и вызов потребителя
 * происходит позже сборки кадра — значит на время отрисовки данные ленты должны
 * остаться целыми. Прежнее решение на каждый слой создавало {@code float[]} (~4.6 КБ),
 * то есть на луч из пяти слоёв — ~23 КБ мусора каждый кадр. Пул выдаёт готовые
 * буферы и возвращает их в оборот, только когда они точно старше нескольких кадров
 * сборки.</p>
 *
 * <p>Если подходящего буфера нет и пул вырос до потолка, выдаётся новый буфер вне
 * пула: лишняя аллокация безопаснее, чем испорченный кадр. Потолок
 * {@link #MAX_STRIPS} ≈ 0.6 МБ постоянно живой памяти — этого хватает на кадр из
 * 32 лент (шестеро держащих физган по пять слоёв), больше — частичный откат к
 * прежнему поведению вместо роста памяти.</p>
 *
 * <p>Не потокобезопасен и не должен быть: сборка геометрии идёт в одном потоке
 * рендера.</p>
 */
public final class StripPool {

    /** Сколько поколений сборки буфер считается занятым: три кадра запаса после выдавшего кадра. */
    public static final int KEEP_FRAMES = 4;
    /**
     * Потолок пула: дальше дешевле выделить временный буфер, чем держать память.
     * 128 = 32 ленты на кадр при guard-окне в 4 поколения (замер в StripPoolTest:
     * на 25 лент/кадр аллокаций после прогрева нет вовсе).
     */
    public static final int MAX_STRIPS = 128;

    private final BeamStrip[] items = new BeamStrip[MAX_STRIPS];
    private int size;
    private long generation;

    /** Новый кадр сборки геометрии; вызывается ровно один раз на {@code collect}. */
    public void beginFrame() {
        generation++;
    }

    /**
     * Буфер для следующей ленты этого кадра.
     *
     * @return переиспользованный буфер, новый в пуле, или временный — когда все заняты
     */
    public BeamStrip acquire() {
        for (int i = 0; i < size; i++) {
            BeamStrip s = items[i];
            if (generation - s.generation >= KEEP_FRAMES) {
                s.generation = generation;
                return s;
            }
        }
        if (size < MAX_STRIPS) {
            BeamStrip s = new BeamStrip();
            s.generation = generation;
            items[size++] = s;
            return s;
        }
        return new BeamStrip();
    }

    /** Сколько буферов сейчас состоит в пуле — для теста и диагностики. */
    public int size() {
        return size;
    }

    /** Текущее поколение сборки. */
    public long generation() {
        return generation;
    }
}
