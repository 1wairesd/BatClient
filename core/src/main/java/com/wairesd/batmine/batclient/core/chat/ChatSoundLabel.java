package com.wairesd.batmine.batclient.core.chat;

import java.util.List;

/**
 * Подписи значений пинга на экране фич чата (§11: тексты состояния уходят из
 * виджетов). Прежний {@code ChatFeaturesScreen} держал {@code shortSound} и
 * «(нет)» для ключевого слова в каждой версии отдельно.
 */
public final class ChatSoundLabel {

    private ChatSoundLabel() {}

    /** Так экран показывал пустое значение. */
    public static final String NONE = "(нет)";

    /** Короткое имя звука: последние символы после точки ({@code ...note_block.pling → pling}). */
    public static String shortLabel(String soundId) {
        if (soundId == null) return NONE;
        int idx = soundId.lastIndexOf('.');
        return idx >= 0 ? soundId.substring(idx + 1) : soundId;
    }

    /** Пустая или пробельная строка показывается как «(нет)». */
    public static String orNone(String value) {
        return value == null || value.isBlank() ? NONE : value;
    }

    /** Сводка списка ключевых слов для кнопки: «(нет)» или количество слов. */
    public static String keywordsLabel(List<String> keywords) {
        return keywords == null || keywords.isEmpty() ? NONE : String.valueOf(keywords.size());
    }
}
