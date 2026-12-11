package com.wairesd.batmine.batclient.core.chat;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/**
 * Одно сообщение чата: оригинальный текст + тик добавления (для fade) + реальное время.
 * Runtime-объект, не сохраняется.
 *
 * <p>{@link #rich} намеренно имеет тип {@code Object}: ядро хранит Minecraft-компонент
 * ({@code Text} в 1.21, {@code Component} в 26.x), но не вызывает его методов.
 * Единственная интерпретация — плоский текст — выполняется версией один раз при создании
 * сообщения и кешируется, поэтому фильтрация и копирование не ходят в Minecraft API
 * на каждый кадр.</p>
 */
public final class ChatMessage {

    /** Формат времени по умолчанию, если пользовательский паттерн невалиден. */
    private static final String FALLBACK_TIME_FORMAT = "HH:mm";

    /** Minecraft-компонент сообщения; читается только версионным рендером. */
    public final transient Object rich;

    /** Плоское представление для фильтрации и копирования — вычисляется один раз. */
    private final String plainText;

    /** Обновляется при стакании, чтобы сообщение снова «всплыло». */
    public int addedTick;

    /** Реальное время получения — источник для timestamp-префикса. */
    public LocalTime time;

    /** Момент появления в миллисекундах — для анимации плавного появления. */
    public long appearMillis;

    /** Упомянут ли игрок в этом сообщении (для подсветки). */
    public boolean pinged;

    /** Сколько раз сообщение повторилось подряд (для стакания). 1 = обычное. */
    public int stackCount = 1;

    public ChatMessage(Object rich, String plain, int addedTick) {
        this(rich, plain, addedTick, LocalTime.now(), System.currentTimeMillis());
    }

    /** Полная версия конструктора — для тестов с фиксированным временем. */
    ChatMessage(Object rich, String plain, int addedTick, LocalTime time, long appearMillis) {
        this.rich         = rich;
        this.plainText    = plain == null ? "" : plain;
        this.addedTick    = addedTick;
        this.time         = time;
        this.appearMillis = appearMillis;
    }

    /** Plain-text представление для фильтрации. */
    public String plain() {
        return plainText;
    }

    /**
     * Форматированное время, например "14:03". Невалидный паттерн → "HH:mm".
     *
     * <p>Конструирование форматтера дороже самого форматирования (замер —
     * {@code tools/audit/bench/FormatterBench.java}: ~105 нс против ~50 нс), а этот
     * метод вызывается на каждую видимую первую строку каждый кадр. Поэтому
     * форматтер запоминается (§13, «создание временных объектов»); помнит только
     * последний паттерн — рендер работает с одним. Поведение при невалидном
     * паттерне не изменилось: исключение из конструирования попадает в тот же
     * {@code catch}, а неудачный паттерн не кешируется.</p>
     */
    public String timestamp(String format) {
        try {
            return time.format(formatterFor(format));
        } catch (RuntimeException e) {
            return time.format(formatterFor(FALLBACK_TIME_FORMAT));
        }
    }

    /** Пары «паттерн + форматтер»: публикуется целиком, поэтому гонка без блокировок безопасна. */
    private static final class FormatterMemo {
        final String pattern;
        final DateTimeFormatter formatter;

        FormatterMemo(String pattern, DateTimeFormatter formatter) {
            this.pattern   = pattern;
            this.formatter = formatter;
        }
    }

    private static volatile FormatterMemo memo;

    /** Тот же {@code DateTimeFormatter.ofPattern}, но не чаще, чем сменился паттерн. */
    private static DateTimeFormatter formatterFor(String pattern) {
        FormatterMemo cached = memo;
        if (cached != null && cached.pattern.equals(pattern)) {
            return cached.formatter;
        }
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern(pattern);
        memo = new FormatterMemo(pattern, formatter);
        return formatter;
    }

    /**
     * Поглощение повторяющегося сообщения: счётчик растёт, строка «молодеет».
     * Пакетно-приватно — вызывается только {@link ChatTab} при стакании.
     */
    void absorb(ChatMessage newer) {
        stackCount++;
        // Сообщение снова «всплывает» как свежее.
        addedTick    = newer.addedTick;
        appearMillis = newer.appearMillis;
        time         = newer.time;
        pinged       = pinged || newer.pinged;
    }

    @Override
    public String toString() {
        return "ChatMessage{plain=" + plainText + ", stack=" + stackCount + "}";
    }
}
