package com.wairesd.batmine.batclient.client.chat;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import net.minecraft.network.chat.Component;

/**
 * Одно сообщение чата: текст + тик добавления (для fade) + реальное время (для timestamp).
 * Runtime-объект, не сохраняется.
 */
public class ChatMessage {

    public final Component text;
    public int        addedTick;   // обновляется при стаке чтобы сообщение снова всплыло
    public LocalTime  time;

    /** Тик когда сообщение появилось — для анимации плавного появления. */
    public long appearMillis;

    /** Упомянут ли игрок в этом сообщении (для подсветки). */
    public boolean pinged = false;

    /** Сколько раз это сообщение повторилось подряд (для стакания). 1 = обычное. */
    public int stackCount = 1;

    public ChatMessage(Component text, int addedTick) {
        this.text         = text;
        this.addedTick    = addedTick;
        this.time         = LocalTime.now();
        this.appearMillis = System.currentTimeMillis();
    }

    /** Plain-text представление для фильтрации. */
    public String plain() {
        return text.getString();
    }

    /** Форматированное время, например "14:03". */
    public String timestamp(String format) {
        try {
            return time.format(DateTimeFormatter.ofPattern(format));
        } catch (Exception e) {
            return time.format(DateTimeFormatter.ofPattern("HH:mm"));
        }
    }
}
