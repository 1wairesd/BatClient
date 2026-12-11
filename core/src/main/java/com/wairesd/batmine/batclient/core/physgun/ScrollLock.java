package com.wairesd.batmine.batclient.core.physgun;

/**
 * Захват колёсика мыши, пока игрок держит объект физганом.
 *
 * <p>Сервер повторяет «держит» каждые ~2 с. Если повторений нет 5 с подряд
 * (плагин выгрузили, соединение порвалось), блокировка снимается сама —
 * иначе колесо навсегда перестало бы менять слот хотбара.</p>
 *
 * <p>Поля {@code volatile}: пишет сетевой поток, читает поток ввода.</p>
 */
public final class ScrollLock {

    /** Через сколько без подтверждений от сервера снимаем блокировку. */
    public static final long HOLDING_TIMEOUT_NANOS = 5_000_000_000L;
    /** Как часто напоминать серверу, рисуем ли луч, в тиках клиентского тика. */
    public static final int CAPS_REPEAT_TICKS = 600;

    private volatile boolean holding;
    private volatile long seen;

    /** Очередное подтверждение (или опровержение) от сервера. */
    public void update(boolean held, long now) {
        holding = held;
        seen = now;
    }

    /** Отключение или смена сервера через прокси: блокировка не должна пережить вход. */
    public void clear() {
        holding = false;
    }

    /** Активна ли блокировка сейчас (с проверкой протухания). */
    public boolean holding(long now) {
        if (holding && now - seen > HOLDING_TIMEOUT_NANOS) {
            holding = false;
        }
        return holding;
    }

    /**
     * Забираем ли прокрутку.
     *
     * @param lockEnabled настройка {@code physgunScrollLock}
     * @return false — колесо работает как обычно (слоты хотбара)
     */
    public boolean takesScroll(long now, double vertical, boolean lockEnabled) {
        return holding(now) && vertical != 0 && lockEnabled;
    }
}
