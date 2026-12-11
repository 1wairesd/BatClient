package com.wairesd.batmine.batclient.core.discord;

import com.wairesd.batmine.batclient.core.ui.UiTheme;

/**
 * Три состояния индикатора Discord RPC (§11: «вызовы прикладных сервисов» и
 * решение о представлении отделены от отрисовки).
 *
 * <p>Прежний {@code renderDiscordStatus} в обеих версиях вычислял пару
 * «цвет точки + подпись» одним вложенным тернарником. Правило то же:
 * выключено — серо, включено, но не подключено — жёлтое «ЖДЁМ», подключено —
 * зелёное «Online». {@code connected} сюда приходит уже вычисленным
 * версионным менеджером, и вызывающий обязан передать {@code false}, когда RPC
 * выключен (как и раньше: {@code enabled && isConnected()}).</p>
 */
public enum DiscordStatus {

    DISABLED("Выкл", UiTheme.MUTED2),
    PENDING("Ждём...", UiTheme.PENDING),
    CONNECTED("Online", UiTheme.ON);

    private final String label;
    private final int color;

    DiscordStatus(String label, int color) {
        this.label = label;
        this.color = color;
    }

    public static DiscordStatus resolve(boolean enabled, boolean connected) {
        if (!enabled) return DISABLED;
        return connected ? CONNECTED : PENDING;
    }

    /** Подпись у точки — ровно прежний текст. */
    public String label() {
        return label;
    }

    /** Цвет и точки, и подписи. */
    public int color() {
        return color;
    }
}
