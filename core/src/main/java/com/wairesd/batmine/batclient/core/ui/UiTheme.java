package com.wairesd.batmine.batclient.core.ui;

/**
 * Палитра интерфейса BatClient — единственное место, где живут цвета (§11, «темизация»).
 *
 * <p>Значения перенесены дословно из {@code BatClientScreen}, {@code ChatFeaturesScreen},
 * {@code ChatSettingsScreen}, {@code TextEditScreen}, {@code QuickChatScreen} обеих версий:
 * восемь копий одного и того же набора констант превращаются в одну. Здесь же — решения
 * «какой цвет у элемента в этом состоянии»: {@link #buttonFill}, {@link #listRowText},
 * {@link #trackFill} и остальные вызываются из версионных виджетов, поэтому внешний вид
 * не меняется, а правило становится общим.</p>
 *
 * <p>Цвета — это {@code int} в формате 0xAARRGGBB без дополнительного умножения
 * на альфу: ровно то, что ждут {@code fill}/{@code drawText} обеих версий.
 * Никаких классов Minecraft здесь нет.</p>
 */
public final class UiTheme {

    private UiTheme() {}

    // ── Основная панель ───────────────────────────────────────────────────────
    // BG, ACCENT_GLOW и ON_DIM были объявлены в прежних копиях палитры, но не
    // использовались ни в одной версии — убраны (§8).
    public static final int PANEL        = 0xFF141416;
    public static final int SIDEBAR      = 0xFF0F0F11;
    public static final int BORDER       = 0xFF2A2A2E;
    public static final int BORDER_LIGHT = 0xFF3A3A3F;
    public static final int ACCENT       = 0xFFEF4444;
    /** Тот же акцент без альфы: такой формат ждёт {@code withColor(int rgb)} в текстах. */
    public static final int ACCENT_RGB   = 0xEF4444;
    public static final int ACCENT_DIM   = 0x33EF4444;
    public static final int NAV_ACTIVE   = 0xFF1C1416;
    public static final int TEXT         = 0xFFF2F2F2;
    public static final int MUTED        = 0xFF777780;
    public static final int MUTED2       = 0xFF444448;
    public static final int ON           = 0xFF22C55E;
    public static final int ON_RGB       = 0x22C55E;
    public static final int OFF          = 0xFF3A3A3F;
    /** Подсветка строки в панелях BatClientScreen. */
    public static final int ROW_HOVER    = 0x0FFFFFFF;
    /** Подсветка строки списка в ChatSettingsScreen — заметно плотнее, чем ROW_HOVER. */
    public static final int LIST_HOVER   = 0x14FFFFFF;
    public static final int DIVIDER      = 0xFF1E1E22;

    // ── Шапка/подвал панели ───────────────────────────────────────────────────
    public static final int HEADER_TOP   = 0xFF1A1A1F;
    public static final int FOOTER_TINT  = 0xFF111113;
    /** Внешняя тень панели. */
    public static final int SHADOW       = 0x22000000;
    /** Затемнение под окном без фона (редактор положения рук). */
    public static final int SCRIM        = 0x90000000;
    public static final int TRANSPARENT  = 0x00000000;
    /** Блик на активной кнопке. */
    public static final int BUTTON_SHEEN = 0x15FFFFFF;
    /** Рамка строки переключателя при наведении. */
    public static final int ROW_HOVER_BORDER = 0x22FFFFFF;

    // ── Тексты ────────────────────────────────────────────────────────────────
    public static final int TITLE_IDLE   = 0xFFDDDDDD;
    public static final int ICON_HOVER   = 0xDDDDDD;
    public static final int COMMAND_IDLE = 0xBBBBBB;
    public static final int LABEL_MUTED  = 0xFFAAAAAA;
    public static final int WHITE        = 0xFFFFFFFF;

    // ── Кнопки (ModernButton) ─────────────────────────────────────────────────
    public static final int BUTTON_HOVER       = 0xFF252528;
    public static final int BUTTON_IDLE        = 0xFF1C1C1F;
    public static final int BUTTON_ACCENT_HOVER = 0xFF991B1B;
    public static final int BUTTON_ACCENT_IDLE  = 0xFF7F1D1D;
    public static final int BUTTON_BORDER_ACCENT_IDLE = 0xFFBF3030;
    public static final int BUTTON_TEXT_ACCENT_IDLE   = 0xFFEE8888;
    public static final int BUTTON_TEXT_IDLE          = 0xFFCCCCCC;

    // ── Переключатель (ModernToggle) ──────────────────────────────────────────
    public static final int KNOB_IDLE    = 0xFFAAAAAA;
    public static final int KNOB_LIT     = 0xFFFFFFFF;
    public static final int KNOB_SHADOW  = 0x44000000;
    /** Максимальная альфа внутреннего свечения дорожки при включённом состоянии. */
    public static final int TRACK_GLOW_MAX = 0x18;

    /** Индикатор «ждём подключения» (Discord RPC). */
    public static final int PENDING      = 0xFFEAB308;

    // ── Тема редактора биндов ────────────────────────────────────────────────
    // QuickChatScreen исторически тёмно-серый, а не «красный»: это другой экран,
    // поэтому его палитра названа отдельно, а не подменена основной.
    public static final int EDITOR_PANEL  = 0xFF1A1A1A;
    public static final int EDITOR_BG     = 0xFF111111;
    public static final int EDITOR_BORDER = 0xFF333333;
    public static final int EDITOR_TEXT   = 0xFFF0F0F0;
    public static final int EDITOR_MUTED  = 0xFF888888;
    public static final int EDITOR_HINT   = 0x555555;
    /** Тот же приглушённый серый с альфой — для {@code fill} пиктограммы повтора. */
    public static final int EDITOR_HINT_FILL = 0xFF555555;
    /** Подсказка внутри поля команды — темнее общей {@link #EDITOR_HINT}. */
    public static final int EDITOR_FIELD_HINT = 0x444444;
    /** Подложка строки поиска. */
    public static final int EDITOR_SEARCH_BG  = 0xFF181818;
    /** Зебра строк списка. */
    public static final int EDITOR_ROW_A      = 0xFF1E1E1E;
    public static final int EDITOR_ROW_B      = 0xFF222222;
    /** Пиктограмма поиска. */
    public static final int EDITOR_ICON       = 0x777777;
    /** Самый тихий подписной текст («≈ n/сек»). */
    public static final int EDITOR_FAINT      = 0x666666;
    /** Подпись «ждём нажатие» в слоте бинда. */
    public static final int EDITOR_LISTENING  = 0xFFFF55;
    /** Клавиша бинда свободна: белый, как в ванильном экране управления. */
    public static final int EDITOR_BIND_FREE     = 0xFFFFFF;
    /** Клавиша бинда занята (дубль в QuickChat или управление игры): жёлтый, как в ванили. */
    public static final int EDITOR_BIND_OCCUPIED = 0xFFFF55;

    // ── Решения о цветах состояний ───────────────────────────────────────────

    /** Линейная интерполяция цвета по каналам; {@code t} зажимается в 0..1. */
    public static int lerp(int from, int to, float t) {
        float clamped = t < 0f ? 0f : (t > 1f ? 1f : t);
        int a1 = (from >> 24) & 0xFF, r1 = (from >> 16) & 0xFF, g1 = (from >> 8) & 0xFF, b1 = from & 0xFF;
        int a2 = (to >> 24) & 0xFF, r2 = (to >> 16) & 0xFF, g2 = (to >> 8) & 0xFF, b2 = to & 0xFF;
        int a = (int) (a1 + (a2 - a1) * clamped);
        int r = (int) (r1 + (r2 - r1) * clamped);
        int g = (int) (g1 + (g2 - g1) * clamped);
        int b = (int) (b1 + (b2 - b1) * clamped);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    public static int buttonFill(boolean accent, boolean hover) {
        return accent ? (hover ? BUTTON_ACCENT_HOVER : BUTTON_ACCENT_IDLE)
                      : (hover ? BUTTON_HOVER : BUTTON_IDLE);
    }

    public static int buttonBorder(boolean accent, boolean hover) {
        return accent ? (hover ? ACCENT : BUTTON_BORDER_ACCENT_IDLE)
                      : (hover ? BORDER_LIGHT : BORDER);
    }

    public static int buttonText(boolean accent, boolean hover) {
        return accent ? (hover ? TEXT : BUTTON_TEXT_ACCENT_IDLE)
                      : (hover ? TEXT : BUTTON_TEXT_IDLE);
    }

    /** Текст пункта навигации: активный — акцент, иначе наведение/спокойствие. */
    public static int navText(boolean active, boolean hover) {
        return active ? ACCENT : (hover ? TEXT : MUTED);
    }

    public static int navIcon(boolean active, boolean hover) {
        return active ? ACCENT : (hover ? ICON_HOVER : MUTED);
    }

    /** Заголовок строки переключателя. */
    public static int rowTitle(boolean hover) {
        return hover ? TEXT : TITLE_IDLE;
    }

    /** Строка списка (окна/вкладки/фильтры): выбрана — акцент, наведена — текст. */
    public static int listRowText(boolean active, boolean hover) {
        return active ? ACCENT : (hover ? TEXT : MUTED);
    }

    /** Кнопка удаления («×») в списке: наведена — акцент. */
    public static int listDeleteGlyph(boolean hover) {
        return hover ? ACCENT : MUTED2;
    }

    /**
     * Текст клавиши бинда в редакторе и превью: свободная клавиша — белая,
     * занятая (тот же код у другого билда или в управлении игры) — жёлтая.
     * Пара цветов повторяет ванильный экран управления (WHITE / YELLOW).
     */
    public static int bindKeyText(boolean occupied) {
        return occupied ? EDITOR_BIND_OCCUPIED : EDITOR_BIND_FREE;
    }

    /**
     * Пиктограмма «зажать и спамить» на кнопке строки бинда: включена — зелёная
     * ({@link #ON}), выключена — приглушённо-серая, как прежний глиф.
     */
    public static int repeatIconFill(boolean on) {
        return on ? ON : EDITOR_HINT_FILL;
    }

    public static int trackFill(boolean on, float anim) {
        return lerp(OFF, on ? ON : OFF, anim);
    }

    public static int trackBorder(boolean on, float anim) {
        return lerp(MUTED2, on ? ON : MUTED2, anim);
    }

    public static int knobFill(float anim) {
        return lerp(KNOB_IDLE, KNOB_LIT, anim);
    }

    /** Внутреннее свечение дорожки: альфа растёт вместе с анимацией. */
    public static int trackGlow(float anim) {
        return ((int) (TRACK_GLOW_MAX * anim) << 24) | ON_RGB;
    }

    // ── Карточка уведомления об обновлении ───────────────────────────────────

    /** Фон карточки: как панель, при наведении — как кнопка. */
    public static int notificationCardFill(boolean hover) {
        return hover ? BUTTON_HOVER : PANEL;
    }

    /** Рамка карточки пульсирует от приглушённого акцента до яркого; наведение — всегда акцент. */
    public static int notificationCardBorder(boolean hover, float pulse) {
        return hover ? ACCENT : lerp(BUTTON_BORDER_ACCENT_IDLE, ACCENT, pulse);
    }

    /** Ореол бейджа обновления: альфа {@link #ACCENT_DIM} растёт вместе с пульсом. */
    public static int notificationHalo(float pulse) {
        float clamped = pulse < 0f ? 0f : (pulse > 1f ? 1f : pulse);
        return ((int) ((ACCENT_DIM >>> 24) * clamped) << 24) | ACCENT_RGB;
    }
}
