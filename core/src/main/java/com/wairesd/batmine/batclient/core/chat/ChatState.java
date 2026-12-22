package com.wairesd.batmine.batclient.core.chat;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Состояние чат-системы: настройки фич, список окон, раздача сообщений,
 * детектор упоминаний и состояние жеста drag/resize.
 *
 * <p>Здесь нет ни одного класса Minecraft и ни одного синглтона: {@code ChatManager}
 * версионного слоя наследует этот класс, добавляя путь к конфиг, логирование,
 * ник игрока и звук пинга. Поля настроек оставлены открытыми сознательно —
 * их читают рендер и экраны настроек, а меняют только они же через {@link #edit(Consumer)}
 * (правка + сохранение).</p>
 */
public class ChatState {

    /** Куда уходит конфигурация; реализация владеет путём и диагностикой ошибок. */
    public interface Store {
        void write(ChatState state);
        void read(ChatState state);
    }

    /** Оповещение об упоминании — в версии это звук через SoundManager. */
    public interface MentionNotifier {
        void notifyMention(String soundId, float volume);
    }

    // ── Дефолтная раскладка (повторяет прежний ChatManager.ensureDefaults) ──────
    public static final String DEFAULT_WINDOW_NAME    = "Основной";
    public static final int    DEFAULT_WINDOW_X       = 4;
    /** Расстояние от НИЗА экрана до нижнего края чата — как в ваниле (~40px). */
    public static final int    DEFAULT_WINDOW_Y       = 40;
    public static final int    DEFAULT_WINDOW_WIDTH   = 320;
    public static final int    DEFAULT_WINDOW_HEIGHT  = 90;
    public static final String DEFAULT_TAB_NAME       = "Все";

    // ── Настройки фич ──────────────────────────────────────────────────────────
    /** Включена ли кастомная чат-система. Если false — работает ванильный чат. */
    public boolean enabled = false;
    /** Показывать время перед сообщением [HH:mm]. */
    public boolean showTimestamps = false;
    /** Формат времени. */
    public String  timestampFormat = ChatTimeFormat.DEFAULT;
    /** Пинг: звук + подсветка, когда упоминают. */
    public boolean pingEnabled = true;
    /** Использовать ник игрока для пинга (в дополнение к pingKeywords). */
    public boolean pingUsePlayerName = true;
    /** Ключевые слова для пинга (или основные, если pingUsePlayerName=false). */
    public List<String> pingKeywords = new ArrayList<>();
    /** ID звука пинга. */
    public String  pingSound = "minecraft:block.note_block.pling";
    /** Громкость пинга 0..1. */
    public float   pingVolume = 1.0f;
    /** Плавное появление новых сообщений (slide + fade in). */
    public boolean smoothAppear = true;
    /** Разрешить копирование сообщения кликом. */
    public boolean copyEnabled = true;
    /** Стакать одинаковые подряд идущие сообщения (счётчик xN). */
    public boolean stackMessages = true;
    /** Клавиша-модификатор для копирования по клику; нумерацию знает только версия. */
    public int     copyModifierKey;
    /**
     * Не показывать в «Все»/showAll вкладках сообщения, которые попали под фильтр
     * любой другой вкладки (глобально по всем окнам).
     */
    public boolean excludeFilteredFromAll = true;

    // Тик HUD намеренно не хранится здесь: {@code ChatManager} читает счётчик HUD в
    // момент прихода сообщения и передаёт его в {@link ChatMessage}. Прежнее покадровое
    // обновление общего поля делало рендер источником истины для данных (§13).

    private final List<ChatWindow> windows = new ArrayList<>();
    private final ChatMentions mentions;
    private final ChatInteraction interaction = new ChatInteraction();

    private Store store = new Store() {
        @Override public void write(ChatState state) {}
        @Override public void read(ChatState state) {}
    };

    public ChatState(int defaultCopyModifierKey) {
        this(defaultCopyModifierKey, new ChatMentions());
    }

    /** Инъекция часов/детектора упоминаний — для тестов и явного composition root. */
    public ChatState(int defaultCopyModifierKey, ChatMentions mentions) {
        this.copyModifierKey = defaultCopyModifierKey;
        this.mentions = mentions;
    }

    // ── Wiring ────────────────────────────────────────────────────────────────
    public void setStore(Store store) {
        this.store = store;
    }

    public ChatMentions mentions() {
        return mentions;
    }

    /** Состояние жеста перетаскивания/ресайза. */
    public ChatInteraction interaction() {
        return interaction;
    }

    // ── Windows ───────────────────────────────────────────────────────────────
    public List<ChatWindow> getWindows() {
        return windows;
    }

    public ChatWindow addWindow(String name, int x, int y, int w, int h) {
        ChatWindow win = new ChatWindow(name, x, y, w, h);
        windows.add(win);
        save();
        return win;
    }

    public void removeWindow(ChatWindow win) {
        windows.remove(win);
        save();
    }

    /**
     * Создаёт дефолтное окно, если список пуст.
     * Одно окно «Основной» с вкладкой «Все».
     */
    public void ensureDefaults() {
        if (!windows.isEmpty()) return;
        ChatWindow win = new ChatWindow(DEFAULT_WINDOW_NAME, DEFAULT_WINDOW_X, DEFAULT_WINDOW_Y,
                DEFAULT_WINDOW_WIDTH, DEFAULT_WINDOW_HEIGHT);
        win.addTab(DEFAULT_TAB_NAME, true);
        windows.add(win);
        save();
    }

    /** Выбор вкладки как действие пользователя: отмечает прочитанным и сохраняется. */
    public void selectTab(ChatWindow win, int index) {
        win.setSelectedTab(index);
        save();
    }

    /**
     * Кнопка мыши отпущена: если окно двигали или меняли — геометрия сохраняется ровно один раз.
     *
     * @return true, если сохранение произошло
     */
    public boolean releaseInteraction() {
        if (!interaction.release()) return false;
        save();
        return true;
    }

    /**
     * Миграция старых конфигов: окна, стоящие вплотную к правому или верхнему краю
     * экрана, запоминаются привязанными к этому краю ({@link ChatGeometry#adoptEdges}),
     * чтобы при растягивании окна игры оставаться у края. Вызывается из рендера
     * каждый кадр; идемпотентна, сохраняет конфиг ровно в момент появления привязки.
     *
     * @param screenWidth  ширина экрана в масштабированных пикселях
     * @param screenHeight высота экрана в масштабированных пикселях
     */
    public void adoptEdgeAnchors(int screenWidth, int screenHeight) {
        if (windows.isEmpty()) return;
        boolean changed = false;
        for (ChatWindow win : windows) {
            changed |= ChatGeometry.adoptEdges(win, screenWidth, screenHeight);
        }
        if (changed) save();
    }

    // ── Messaging ───────────────────────────────────────────────────────────
    /**
     * Полный цикл обработки входящего сообщения: упоминание → маршрутизация → раздача.
     *
     * @param playerName ник локального игрока либо {@code null} (игрок ещё не вошёл)
     * @return false, если кастомный чат выключен и сообщение не обработано
     */
    public boolean accept(ChatMessage message, String playerName, MentionNotifier notifier) {
        if (!enabled || message == null) return false;

        if (pingEnabled) {
            String plain = message.plain().toLowerCase();
            // Эхо собственного только что отправленного сообщения не пингуем.
            if (!mentions.isSelfEcho(plain)
                    && mentions.mentionsPlayer(plain, playerName, pingUsePlayerName, pingKeywords)) {
                message.pinged = true;
                if (notifier != null) notifier.notifyMention(pingSound, pingVolume);
            }
        }

        // Глобально определяем: попало ли сообщение под фильтр какой-либо
        // фильтрованной (не showAll) вкладки во ВСЕХ окнах.
        boolean matchedByFilter = excludeFilteredFromAll
                && ChatRouter.matchedByAnyFilter(windows, message.plain());

        for (ChatWindow win : windows) {
            win.distribute(message, matchedByFilter, stackMessages);
        }
        return true;
    }

    /** Вызывается при отправке своего сообщения/команды. */
    public void onSelfSend(String content) {
        mentions.noteSelfSent(content);
    }

    /**
     * Сброс прокрутки всех вкладок к низу (свежие сообщения).
     * Вызывается при закрытии чат-экрана — как ванильный resetScroll.
     */
    public void resetScroll() {
        for (ChatWindow win : windows) {
            for (ChatTab tab : win.tabs) tab.scroll = 0;
        }
    }

    /** Очистить все сообщения (при /clear или сбросе). */
    public void clearAll() {
        for (ChatWindow win : windows) {
            for (ChatTab tab : win.tabs) tab.clear();
        }
    }

    // ── Persist ───────────────────────────────────────────────────────────────
    public void save() {
        store.write(this);
    }

    /**
     * Единая точка изменения настроек чата из экранов: правка полей + сохранение.
     *
     * <p>Заменяет обязательную пару «изменить поле, не забыть {@code save()}» —
     * ровно так же, как {@code ClientSettings.update} закрыл её для конфига
     * клиента (§10).</p>
     */
    public void edit(Consumer<ChatState> change) {
        change.accept(this);
        save();
    }

    public void load() {
        store.read(this);
    }
}
