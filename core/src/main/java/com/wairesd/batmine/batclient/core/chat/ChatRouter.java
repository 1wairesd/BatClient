package com.wairesd.batmine.batclient.core.chat;

import java.util.List;

/**
 * Маршрутизация сообщений между окнами и вкладками.
 */
public final class ChatRouter {

    private ChatRouter() {}

    /**
     * Попало ли сообщение под фильтр хоть одной фильтрованной (не showAll) вкладки
     * хоть одного окна. Ответ нужен глобальный по всем окнам, а не по окну-получателю:
     * иначе «пойманный» во втором окне текст дублировался бы в «Все» первого.
     */
    public static boolean matchedByAnyFilter(List<ChatWindow> windows, String plain) {
        for (ChatWindow win : windows) {
            for (ChatTab tab : win.tabs) {
                if (!tab.showAll && tab.matches(plain)) return true;
            }
        }
        return false;
    }
}
