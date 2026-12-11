package com.wairesd.batmine.batclient.core.ui;

/**
 * Выбор строки в списке экрана (§11, «состояние экранов»).
 *
 * <p>{@code ChatSettingsScreen} держит два индекса — выбранное окно и выбранную
 * вкладку — и в четырёх местах на копию подгонял их под фактический размер
 * списка: при чтении ({@code ws.get(Math.min(selWindow, ws.size() - 1))}), после
 * удаления окна ({@code Math.min(selWindow, Math.max(0, size - 1))}) и после
 * удаления вкладки. Правило одно: индекс не правее последнего элемента и не
 * левее нуля.</p>
 */
public final class ListSelection {

    private ListSelection() {}

    /** Индекс существующей строки для списка длиной {@code size}. */
    public static int clamp(int index, int size) {
        return Math.min(index, Math.max(0, size - 1));
    }
}
