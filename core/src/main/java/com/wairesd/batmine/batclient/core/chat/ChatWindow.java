package com.wairesd.batmine.batclient.core.chat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Чат-окно: прямоугольная область с позицией/размером и набором вкладок.
 * Аналог ChatWindow из ChatPlus, но упрощённый.
 *
 * <p>Координаты: x/y — левый нижний угол окна (как ванильный чат внизу слева);
 * y хранит расстояние от НИЗА экрана, поэтому пересчёт в абсолютные координаты делает
 * {@link ChatGeometry}. width/height — размер области сообщений в пикселях,
 * scale — множитель масштаба текста (1.0 = стандарт).</p>
 */
public class ChatWindow {

    // ── Persisted ─────────────────────────────────────────────────────────────
    public String  id;
    public String  name;
    public int     x;        // левый край
    public int     y;        // НИЖНИЙ край (сообщения растут вверх)
    public int     width;
    public int     height;
    public double  scale;
    public List<ChatTab> tabs;
    public int     selectedTab;
    /**
     * Окно привязано к правому краю экрана: {@code x} считается от правой границы,
     * поэтому при растягивании окна игры окно остаётся у правого края, а не уезжает
     * в середину. Ставится перетаскиванием к краю (магнит) и миграцией старых
     * конфигов ({@link ChatGeometry#adoptEdges}).
     */
    public boolean anchorRight = false;
    /**
     * Окно привязано к верхнему краю экрана: шапка остаётся на строке 0, а нижний
     * край пересчитывается от высоты экрана. Нужно потому, что {@code y} измеряется
     * от НИЗА экрана: без флага окно у верха съезжало бы при изменении высоты.
     */
    public boolean anchorTop = false;

    // ── Runtime ───────────────────────────────────────────────────────────────
    /**
     * Индекс первой видимой вкладки в шапке (прокрутка колесом, когда вкладки
     * не помещаются в ширину окна). Не сохраняется: это состояние отображения,
     * а не настройка окна.
     */
    public transient int tabScroll = 0;

    public ChatWindow() {}

    public ChatWindow(String name, int x, int y, int width, int height) {
        this.id          = UUID.randomUUID().toString().substring(0, 8);
        this.name        = name;
        this.x           = x;
        this.y           = y;
        this.width       = width;
        this.height      = height;
        this.scale       = 1.0;
        this.tabs        = new ArrayList<>();
        this.selectedTab = 0;
    }

    /** Восстанавливает runtime-поля после загрузки из JSON и чинит невалидный масштаб. */
    public void initRuntime() {
        if (tabs == null) tabs = new ArrayList<>();
        for (ChatTab t : tabs) t.initRuntime();
        if (scale <= 0) scale = 1.0;
    }

    public ChatTab getSelectedTab() {
        if (tabs.isEmpty()) return null;
        return tabs.get(Math.min(selectedTab, tabs.size() - 1));
    }

    public void setSelectedTab(int idx) {
        if (idx < 0 || idx >= tabs.size()) return;
        selectedTab = idx;
        ChatTab t = tabs.get(idx);
        t.markRead();
    }

    public ChatTab addTab(String tabName, boolean showAll) {
        ChatTab t = new ChatTab(tabName, showAll);
        tabs.add(t);
        return t;
    }

    public void removeTab(ChatTab t) {
        tabs.remove(t);
        if (selectedTab >= tabs.size()) selectedTab = Math.max(0, tabs.size() - 1);
    }

    /**
     * Раздаёт сообщение по вкладкам этого окна согласно фильтрам.
     *
     * @param matchedGlobally попало ли сообщение под фильтр какой-либо фильтрованной
     *                        вкладки во всех окнах (для исключения из showAll)
     * @param stacking      стакать ли одинаковые подряд идущие сообщения
     */
    public void distribute(ChatMessage msg, boolean matchedGlobally, boolean stacking) {
        String plain = msg.plain();

        // 1. Раздаём в фильтрованные вкладки этого окна
        for (int i = 0; i < tabs.size(); i++) {
            ChatTab t = tabs.get(i);
            if (!t.showAll && t.matches(plain)) {
                t.addMessage(msg, i == selectedTab, stacking);
            }
        }

        // 2. В showAll вкладки кладём ТОЛЬКО если сообщение не попало
        //    ни под один фильтр (глобально по всем окнам).
        if (!matchedGlobally) {
            for (int i = 0; i < tabs.size(); i++) {
                ChatTab t = tabs.get(i);
                if (t.showAll) {
                    t.addMessage(msg, i == selectedTab, stacking);
                }
            }
        }
    }
}
