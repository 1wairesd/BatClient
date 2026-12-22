package com.wairesd.batmine.batclient.client.gui;

import com.wairesd.batmine.batclient.client.BatClientConfig;
import com.wairesd.batmine.batclient.client.BindCodec;
import com.wairesd.batmine.batclient.client.discord.DiscordRPCManager;
import com.wairesd.batmine.batclient.client.update.UpdateManager;
import com.wairesd.batmine.batclient.core.discord.DiscordStatus;
import com.wairesd.batmine.batclient.core.quickchat.QuickChatBind;
import com.wairesd.batmine.batclient.core.quickchat.QuickChatBinds;
import com.wairesd.batmine.batclient.core.quickchat.QuickChatConflicts;
import com.wairesd.batmine.batclient.core.quickchat.QuickChatFilter;
import com.wairesd.batmine.batclient.core.render.HologramOcclusionMode;
import com.wairesd.batmine.batclient.core.ui.BatClientLayout;
import com.wairesd.batmine.batclient.core.ui.HitTest;
import com.wairesd.batmine.batclient.core.ui.NotificationIndicator;
import com.wairesd.batmine.batclient.core.ui.OptimizationRows;
import com.wairesd.batmine.batclient.core.ui.OptimizationRows.Row;
import com.wairesd.batmine.batclient.core.ui.RepeatIcon;
import com.wairesd.batmine.batclient.core.ui.ScrollGeometry;
import com.wairesd.batmine.batclient.core.ui.ScrollGeometry.PlacedRow;
import com.wairesd.batmine.batclient.core.ui.SwitchStyle;
import com.wairesd.batmine.batclient.core.ui.UiTheme;
import com.wairesd.batmine.batclient.core.update.UpdateDownloadState;
import com.wairesd.batmine.batclient.core.update.UpdateMirror;
import com.wairesd.batmine.batclient.core.update.UpdatePresentation;
import com.wairesd.batmine.batclient.core.update.UpdateSnapshot;
import com.wairesd.batmine.batclient.core.update.UpdateStatus;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;

public class BatClientScreen extends Screen {

    // ── Palette ───────────────────────────────────────────────────────────────
    // Значения живут в UiTheme (общее для 1.21.11 и 26.x), здесь только короткие
    // имена, чтобы код отрисовки читался как раньше. Compile-time константы:
    // в байткод попадает тот же int, никаких обращений к ядру в рантайме.
    // Убраны (§8) цвета без единого обращения: ON/ON_DIM/OFF заменило правило
    // состояния тумблера в UiTheme.trackFill/trackBorder/knobFill, а BG и
    // ACCENT_GLOW не использовались ещё до рефакторинга.
    private static final int C_PANEL        = UiTheme.PANEL;
    private static final int C_SIDEBAR      = UiTheme.SIDEBAR;
    private static final int C_BORDER       = UiTheme.BORDER;
    private static final int C_BORDER_LIGHT = UiTheme.BORDER_LIGHT;
    private static final int C_ACCENT       = UiTheme.ACCENT;
    private static final int C_ACCENT_DIM   = UiTheme.ACCENT_DIM;
    private static final int C_NAV_ACTIVE   = UiTheme.NAV_ACTIVE;
    private static final int C_TEXT         = UiTheme.TEXT;
    private static final int C_MUTED        = UiTheme.MUTED;
    private static final int C_MUTED2       = UiTheme.MUTED2;
    private static final int C_ROW_HOVER    = UiTheme.ROW_HOVER;
    private static final int C_DIVIDER      = UiTheme.DIVIDER;

    // ── Nav tabs ──────────────────────────────────────────────────────────────
    private enum Tab {
        OPTIMIZATION("Оптимизации"),
        QUICK_CHAT  ("Бинды"),
        DISCORD     ("Discord"),
        CHAT        ("Чат"),
        UPDATE      (null, "batclient.update.tab");

        final String label, labelKey;
        Tab(String label) { this(label, null); }
        Tab(String label, String labelKey) {
            this.label = label;
            this.labelKey = labelKey;
        }
    }
    private Tab activeTab = Tab.OPTIMIZATION;

    // ── State ─────────────────────────────────────────────────────────────────
    private final Screen parent;
    private int previewScroll = 0;
    private int optScroll = 0;          // scroll offset (rows) for the Optimization tab
    /** Полная высота содержимого вкладки оптимизаций — нужна для clamp скролла и ползунка. */
    private int optContentHeight = 0;
    private int updateScroll = 0;
    private int updateContentHeight = 0;
    private int discordScroll = 0;
    private int discordContentHeight = 0;
    private int chatScroll = 0;
    private int chatContentHeight = 0;
    private boolean updateListening = false;
    private final java.util.function.Consumer<UpdateSnapshot> updateListener = snap -> {
        if (activeTab == Tab.UPDATE) rebuildPanel();
    };
    private boolean downloadListening = false;
    private final java.util.function.Consumer<UpdateDownloadState> downloadListener = state -> {
        if (activeTab == Tab.UPDATE) rebuildPanel();
    };
    /** Идёт сборка строк вкладки: такие виджеты отсекаются по области контента. */
    private boolean buildingContent = false;

    /** Макет панели; пересчитывается только при изменении размера экрана. */
    private BatClientLayout layout;

    // ── Ctor ──────────────────────────────────────────────────────────────────
    public BatClientScreen(Screen parent) {
        super(Component.literal("BatClient"));
        this.parent = parent;
    }

    // ── Geometry helpers ─────────────────────────────────────────────────────
    /**
     * Границы окна прокрутки для отсечения строк: совпадают с областью, которую
     * {@code ScrollGeometry.layout} считает видимой (без отступов), поэтому шапка,
     * подвал и боковая колонка остаются чистыми, а строка, ушедшая за край,
     * постепенно обрезается, а не пропадает целиком.
     */
    private int clipLeft()   { return layout().contentLeft(); }
    private int clipTop()    { return layout().contentTop(); }
    private int clipRight()  { return layout().contentLeft() + layout().contentInnerW(); }
    private int clipBottom() { return layout().contentTop() + layout().contentVisibleH(); }

    /** Попадает ли точка в видимую область контента (клик и наведение строк). */
    private boolean insideClip(double mx, double my) {
        return mx >= clipLeft() && mx < clipRight() && my >= clipTop() && my < clipBottom();
    }

    /**
     * Формулы положений — в {@link BatClientLayout}; здесь только кэш на текущий
     * размер экрана, чтобы не создавать объект каждый кадр.
     */
    private BatClientLayout layout() {
        BatClientLayout l = layout;
        if (l == null || l.screenWidth() != width || l.screenHeight() != height) {
            l = BatClientLayout.fit(width, height);
            layout = l;
        }
        return l;
    }

    // ── Init ──────────────────────────────────────────────────────────────────
    @Override protected void init() {
        previewScroll = 0;
        optScroll = 0;
        updateScroll = 0;
        discordScroll = 0;
        chatScroll = 0;
        if (!updateListening) {
            updateListening = true;
            UpdateManager.get().addListener(updateListener);
        }
        if (!downloadListening) {
            downloadListening = true;
            UpdateManager.get().addDownloadListener(downloadListener);
        }
        rebuildPanel();
    }

    @Override
    public void removed() {
        if (updateListening) {
            updateListening = false;
            UpdateManager.get().removeListener(updateListener);
        }
        if (downloadListening) {
            downloadListening = false;
            UpdateManager.get().removeDownloadListener(downloadListener);
        }
        super.removed();
    }

    private void rebuildPanel() {
        this.clearWidgets();

        BatClientLayout l = layout();

        // ── Nav buttons (sidebar) ────────────────────────────────────────────
        Tab[] tabs = Tab.values();
        for (int i = 0; i < tabs.length; i++) {
            Tab t = tabs[i];
            this.addRenderableWidget(new NavButton(
                l.navX(), l.navY(i), l.navWidth(), l.navHeight(), t));
        }

        // ── Close button ─────────────────────────────────────────────────────
        this.addRenderableWidget(new ModernButton(
            l.centeredX(88), l.footerButtonY(20), 88, 20,
            Component.literal("Закрыть"), btn -> this.onClose()
        ));

        // ── Content area widgets ──────────────────────────────────────────────
        buildingContent = true;
        try {
            if (activeTab == Tab.OPTIMIZATION) {
                buildOptimizationTab();
            } else if (activeTab == Tab.QUICK_CHAT) {
                buildQuickChatTab();
            } else if (activeTab == Tab.DISCORD) {
                buildDiscordTab();
            } else if (activeTab == Tab.CHAT) {
                buildChatTab();
            } else {
                buildUpdateTab();
            }
        } finally {
            buildingContent = false;
        }
    }

    private void buildOptimizationTab() {
        BatClientConfig cfg = BatClientConfig.get();
        int cx = layout().contentLeft();
        int tw = layout().contentInnerW();

        // Состав, тексты и запись настроек — в OptimizationRows (§11): ранее тот же
        // список был переписан дословно в двух версиях, а в 26.x ещё и третий раз —
        // литералами описаний в renderOptScrollbar.
        List<Row> rows = OptimizationRows.forSettings(cfg);
        int top      = layout().contentTop();
        int visibleH = layout().contentVisibleH();

        // Строки режима имеют фиксированную высоту, переключатели — измеренную.
        int[] heights = new int[rows.size()];
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            heights[i] = row instanceof Row.Mode
                ? OptimizationRows.MODE_HEIGHT
                : ModernToggle.computeHeight(font, ((Row.Toggle) row).desc(), tw);
        }

        optContentHeight = ScrollGeometry.totalHeight(heights);
        optScroll = ScrollGeometry.clampScroll(optScroll, optContentHeight, visibleH);

        for (PlacedRow placed : ScrollGeometry.layout(heights, top, optScroll, visibleH)) {
            Row row = rows.get(placed.index());
            if (row instanceof Row.Mode mode) {
                addModeButton(cx, placed.y(), tw, mode);
            } else {
                Row.Toggle toggle = (Row.Toggle) row;
                addToggle(cx, placed.y(), tw, toggle.title(), toggle.desc(),
                    toggle.value().getAsBoolean(), val -> {
                        toggle.write().accept(val);
                        applyEffect(toggle.effect());
                    });
            }
        }
    }

    /**
     * Реакции, которые знает только версия: ядро возвращает намерение (§11),
     * а не вызывает версионные классы напрямую.
     */
    private void applyEffect(OptimizationRows.Effect effect) {
        switch (effect) {
            case REBUILD      -> rebuildPanel();
            case REFRESH_BEAM -> com.wairesd.batmine.batclient.client.PhysgunScroll.refreshCapabilities();
            case NONE         -> { }
        }
    }

    private void buildQuickChatTab() {
        int cx = layout().contentLeft();
        int cy = layout().contentTop();
        int tw = layout().contentInnerW();

        ModernButton configBtn = new ModernButton(cx, cy, tw, 24,
            Component.literal("✎  Настроить бинды"),
            btn -> this.minecraft.gui.setScreen(new QuickChatScreen(this))
        );
        configBtn.setAccent(true);
        this.addRenderableWidget(configBtn);
    }

    private void buildDiscordTab() {
        BatClientConfig cfg = BatClientConfig.get();
        int cx = layout().contentLeft();
        int tw = layout().contentInnerW();
        int top = layout().contentTop();
        int visibleH = layout().contentVisibleH();

        record RowSpec(int height, IntConsumer builder) {}
        List<RowSpec> rows = new ArrayList<>();

        // Toggle вкл/выкл RPC
        int toggleH = ModernToggle.computeHeight(font, "Показывать активность в Discord", tw);
        rows.add(new RowSpec(toggleH + 3, y -> addToggle(cx, y, tw, "Discord Rich Presence",
            "Показывать активность в Discord",
            cfg.discordRpcEnabled,
            val -> {
                cfg.update(c -> c.discordRpcEnabled = val);
                if (val) DiscordRPCManager.get().start();
                else     DiscordRPCManager.get().stop();
            })));

        // Поле State
        rows.add(new RowSpec(22 + 8, y -> addTextRow(cx, y, tw, "State:",
            cfg.discordRpcState.isBlank() ? "BatMine" : cfg.discordRpcState,
            "Текст в строке State активности", newVal -> {
                cfg.update(c -> c.discordRpcState = newVal);
                DiscordRPCManager.get().update();
            })));

        // Поле Details (override)
        rows.add(new RowSpec(22 + 8, y -> addTextRow(cx, y, tw, "Details:",
            cfg.discordRpcDetails.isBlank() ? "(авто)" : cfg.discordRpcDetails,
            "Переопределить строку Details (пусто = авто)", newVal -> {
                cfg.update(c -> c.discordRpcDetails = newVal.equals("(авто)") ? "" : newVal);
                DiscordRPCManager.get().update();
            })));

        // Кнопка "Обновить сейчас"
        rows.add(new RowSpec(22, y -> {
            ModernButton updateBtn = new ModernButton(cx, y, tw, 22,
                Component.literal("Обновить активность"),
                btn -> DiscordRPCManager.get().update());
            updateBtn.setRepeatIcon(true);
            this.addRenderableWidget(updateBtn);
        }));

        int[] heights = new int[rows.size()];
        for (int i = 0; i < rows.size(); i++) heights[i] = rows.get(i).height();
        discordContentHeight = ScrollGeometry.totalHeight(heights);
        discordScroll = ScrollGeometry.clampScroll(discordScroll, discordContentHeight, visibleH);
        for (PlacedRow placed : ScrollGeometry.layout(heights, top, discordScroll, visibleH)) {
            rows.get(placed.index()).builder().accept(placed.y());
        }
    }

    private void buildChatTab() {
        com.wairesd.batmine.batclient.client.chat.ChatManager mgr =
            com.wairesd.batmine.batclient.client.chat.ChatManager.get();
        int cx = layout().contentLeft();
        int tw = layout().contentInnerW();
        int top = layout().contentTop();
        int visibleH = layout().contentVisibleH();

        record RowSpec(int height, IntConsumer builder) {}
        List<RowSpec> rows = new ArrayList<>();

        // Включить кастомный чат: единая точка правки и сохранения — ChatState.edit (§10)
        int toggleH = ModernToggle.computeHeight(font,
            "Окна и вкладки. Открой чат для перемещения", tw);
        rows.add(new RowSpec(toggleH + 3, y -> addToggle(cx, y, tw, "Кастомный чат",
            "Окна и вкладки. Открой чат для перемещения",
            mgr.enabled,
            val -> { mgr.edit(m -> m.enabled = val); rebuildPanel(); })));

        if (mgr.enabled) {
            // Инфо
            String info = "Окон: " + mgr.getWindows().size();
            rows.add(new RowSpec(20 + 6, y -> this.addRenderableWidget(new ModernButton(cx, y, tw, 20,
                Component.literal(info).withStyle(s -> s.withColor(C_MUTED)), b -> {}))));

            // Подсказка
            rows.add(new RowSpec(18 + 6, y -> this.addRenderableWidget(new ModernButton(cx, y, tw, 18,
                Component.literal("Открой чат: тело — двигать, край — resize")
                    .withStyle(s -> s.withColor(C_MUTED)), b -> {}))));
        }

        // Настройки окон/вкладок
        rows.add(new RowSpec(24 + 4, y -> {
            ModernButton settingsBtn = new ModernButton(cx, y, tw, 24,
                Component.literal("⚙  Окна и вкладки"),
                b -> minecraft.gui.setScreen(new ChatSettingsScreen(this)));
            settingsBtn.setAccent(true);
            this.addRenderableWidget(settingsBtn);
        }));

        // Фичи чата (timestamps, пинг, копирование, анимация)
        rows.add(new RowSpec(24, y -> this.addRenderableWidget(new ModernButton(cx, y, tw, 24,
            Component.literal("✦  Фичи чата"),
            b -> minecraft.gui.setScreen(new ChatFeaturesScreen(this))))));

        int[] heights = new int[rows.size()];
        for (int i = 0; i < rows.size(); i++) heights[i] = rows.get(i).height();
        chatContentHeight = ScrollGeometry.totalHeight(heights);
        chatScroll = ScrollGeometry.clampScroll(chatScroll, chatContentHeight, visibleH);
        for (PlacedRow placed : ScrollGeometry.layout(heights, top, chatScroll, visibleH)) {
            rows.get(placed.index()).builder().accept(placed.y());
        }
    }

    /** Строка с кликабельным значением — открывает простой input через Chat. */
    private void addTextRow(int x, int y, int w, String label, String value,
                            String tooltip, java.util.function.Consumer<String> onChange) {
        // Кнопка-строка: "Label  [value]"  — клик открывает QuickEdit
        ModernButton btn = new ModernButton(x, y, w, 22,
            Component.literal(label + " ").append(
                Component.literal(value).withStyle(s -> s.withColor(C_ACCENT))),
            b -> {
                // Открываем мини-экран редактирования
                minecraft.gui.setScreen(new TextEditScreen(this, label, value, onChange));
            }
        );
        this.addRenderableWidget(btn);
    }

    private void addToggle(int x, int y, int w, String title, String desc,
                           boolean state, java.util.function.Consumer<Boolean> onChange) {
        ModernToggle t = new ModernToggle(x, y, w, title, desc, state, onChange);
        this.addRenderableWidget(t);
    }

    private void addToggle(int x, int y, int w, Component title, Component desc,
                           boolean state, java.util.function.Consumer<Boolean> onChange) {
        this.addRenderableWidget(new ModernToggle(x, y, w, title, desc, state, onChange));
    }

    /** Кнопка «Режим: …» — подпись и цикл переключения живут в {@link HologramOcclusionMode}. */
    private void addModeButton(int x, int y, int w, Row.Mode row) {
        String modeLabel = HologramOcclusionMode.label(row.value().get());
        ModernButton btn = new ModernButton(x, y, w, 24,
            Component.literal("Режим: ").append(
                Component.literal(modeLabel).withStyle(s -> s.withColor(C_ACCENT).withBold(true))),
            b -> {
                row.write().accept(HologramOcclusionMode.next(row.value().get()));
                applyEffect(row.effect());
            }
        );
        this.addRenderableWidget(btn);
    }

    /**
     * Вкладка «Обновление»: переключатели проверки и уведомлений, выбор
     * сервера, текущая версия, время последней проверки, состояние, скачивание
     * JAR с отображением хода и сохранённого пути, переход к подробностям и
     * ручная проверка. Ручная проверка работает и при выключенных
     * уведомлениях — они скрывают только карточку в меню.
     */
    private void buildUpdateTab() {
        UpdateManager manager = UpdateManager.get();
        BatClientConfig cfg = BatClientConfig.get();
        UpdateSnapshot snap = manager.snapshot();
        int cx = layout().contentLeft();
        int tw = layout().contentInnerW();
        int top = layout().contentTop();
        int visibleH = layout().contentVisibleH();
        final int gap = 4;

        record RowSpec(int height, IntConsumer builder) {}
        List<RowSpec> rows = new ArrayList<>();

        int autoH = ModernToggle.computeHeight(font,
                tr("batclient.update.setting.auto.desc"), tw);
        rows.add(new RowSpec(autoH + gap, y -> addToggle(cx, y, tw,
                tr("batclient.update.setting.auto.title"),
                tr("batclient.update.setting.auto.desc"),
                cfg.updateAutoCheck, val -> {
                    cfg.update(c -> c.updateAutoCheck = val);
                    UpdateManager.get().refreshPreferences();
                    rebuildPanel();
                })));

        int notifH = ModernToggle.computeHeight(font,
                tr("batclient.update.setting.notifications.desc"), tw);
        rows.add(new RowSpec(notifH + gap, y -> addToggle(cx, y, tw,
                tr("batclient.update.setting.notifications.title"),
                tr("batclient.update.setting.notifications.desc"),
                cfg.updateNotifications, val -> {
                    cfg.update(c -> c.updateNotifications = val);
                    UpdateManager.get().refreshPreferences();
                    rebuildPanel();
                })));

        UpdateMirror currentMirror = manager.preferences().mirror();
        rows.add(new RowSpec(24 + gap, y -> this.addRenderableWidget(new ModernButton(cx, y, tw, 24,
                tr("batclient.update.setting.server",
                        tr(UpdatePresentation.server(currentMirror)).getString()),
                b -> {
                    UpdateMirror next = nextMirror(currentMirror);
                    cfg.update(c -> c.updateServer = next.settingName());
                    UpdateManager.get().refreshPreferences();
                    rebuildPanel();
                }))));

        String installed = manager.installedVersion();
        String installedText = installed == null || installed.isBlank()
                ? tr("batclient.update.value.unknown").getString() : installed;
        rows.add(new RowSpec(20 + gap, y -> this.addRenderableWidget(new ModernButton(cx, y, tw, 20,
                tr("batclient.update.setting.current_version", installedText)
                        .withStyle(s -> s.withColor(C_MUTED)), b -> { }))));

        long lastMs = snap == null ? 0L : snap.lastSuccessfulCheckMs();
        String lastText = tr(UpdatePresentation.lastCheck(lastMs, ZoneId.systemDefault())).getString();
        rows.add(new RowSpec(20 + gap, y -> this.addRenderableWidget(new ModernButton(cx, y, tw, 20,
                tr("batclient.update.setting.last_check", lastText)
                        .withStyle(s -> s.withColor(C_MUTED)), b -> { }))));

        UpdateStatus status = snap == null ? UpdateStatus.NOT_CHECKED : snap.status();
        Component statusText = tr(UpdatePresentation.status(snap));
        int statusH = ModernTextRow.computeHeight(font, statusText, tw);
        rows.add(new RowSpec(statusH + gap, y ->
                this.addRenderableWidget(new ModernTextRow(cx, y, tw, statusText, updateStatusColor(status)))));
        UpdatePresentation.Line detail = UpdatePresentation.failureDetail(snap);
        if (detail != null) {
            Component detailText = tr(detail);
            int detailH = ModernTextRow.computeHeight(font, detailText, tw);
            rows.add(new RowSpec(detailH + gap, y ->
                    this.addRenderableWidget(new ModernTextRow(cx, y, tw, detailText, C_MUTED))));
        }

        if (snap != null && snap.hasAvailableUpdate()) {
            String version = snap.release() != null ? snap.release().version() : null;
            UpdateDownloadState dl = manager.downloadStateFor(version);
            boolean downloading = dl.status() == UpdateDownloadState.Status.DOWNLOADING;
            rows.add(new RowSpec(24 + gap, y -> {
                ModernButton download = new ModernButton(cx, y, tw, 24,
                        tr(UpdatePresentation.downloadButton(dl)), b -> {
                            UpdateDownloadState current = UpdateManager.get().downloadStateFor(version);
                            if (current.status() == UpdateDownloadState.Status.DOWNLOADING) return;
                            if (current.status() == UpdateDownloadState.Status.DONE) {
                                UpdateManager.get().openDownloadsFolder();
                                return;
                            }
                            UpdateManager.get().downloadUpdate();
                        });
                download.setAccent(!downloading);
                this.addRenderableWidget(download);
            }));
            UpdatePresentation.Line dlDetail = UpdatePresentation.downloadDetail(dl);
            if (dlDetail != null) {
                Component dlText = tr(dlDetail);
                int dlH = ModernTextRow.computeHeight(font, dlText, tw);
                rows.add(new RowSpec(dlH + gap, y -> this.addRenderableWidget(
                        new ModernTextRow(cx, y, tw, dlText, downloadStatusColor(dl.status())))));
            }
            UpdatePresentation.Line dlPath = UpdatePresentation.downloadPath(dl);
            if (dlPath != null) {
                Component dlText = tr(dlPath);
                int dlH = ModernTextRow.computeHeight(font, dlText, tw);
                rows.add(new RowSpec(dlH + gap, y -> this.addRenderableWidget(
                        new ModernTextRow(cx, y, tw, dlText, C_MUTED))));
            }
            UpdatePresentation.Line dlHint = UpdatePresentation.downloadHint(dl);
            if (dlHint != null) {
                Component dlText = tr(dlHint);
                int dlH = ModernTextRow.computeHeight(font, dlText, tw);
                rows.add(new RowSpec(dlH + gap, y -> this.addRenderableWidget(
                        new ModernTextRow(cx, y, tw, dlText, C_MUTED))));
            }
            rows.add(new RowSpec(24 + gap, y -> this.addRenderableWidget(new ModernButton(cx, y, tw, 24,
                    tr("batclient.update.setting.details"),
                    b -> minecraft.gui.setScreen(new UpdateScreen(this, UpdateManager.get().snapshot()))))));
        }

        boolean checking = snap != null && snap.isChecking();
        rows.add(new RowSpec(24 + gap, y -> {
            ModernButton check = new ModernButton(cx, y, tw, 24,
                    tr(checking ? "batclient.update.setting.checking" : "batclient.update.setting.check"),
                    b -> UpdateManager.get().checkNow());
            check.setAccent(!checking);
            this.addRenderableWidget(check);
        }));

        int[] heights = new int[rows.size()];
        for (int i = 0; i < rows.size(); i++) heights[i] = rows.get(i).height();
        updateContentHeight = ScrollGeometry.totalHeight(heights);
        updateScroll = ScrollGeometry.clampScroll(updateScroll, updateContentHeight, visibleH);
        for (PlacedRow placed : ScrollGeometry.layout(heights, top, updateScroll, visibleH)) {
            rows.get(placed.index()).builder().accept(placed.y());
        }
    }

    private static UpdateMirror nextMirror(UpdateMirror current) {
        if (current == UpdateMirror.AUTO) return UpdateMirror.GLOBAL;
        if (current == UpdateMirror.GLOBAL) return UpdateMirror.RU;
        return UpdateMirror.AUTO;
    }

    // ── Render ────────────────────────────────────────────────────────────────
    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        this.extractMenuBackground(ctx);

        BatClientLayout l = layout();
        int x = l.x(), y = l.y(), w = l.width(), h = l.height();

        // Outer glow
        fillGradientV(ctx, x - 2, y - 2, x + w + 2, y + 4, UiTheme.TRANSPARENT, UiTheme.SHADOW);
        fillGradientV(ctx, x - 2, y + h - 4, x + w + 2, y + h + 2, UiTheme.SHADOW, UiTheme.TRANSPARENT);

        // Main panel
        drawRoundRect(ctx, x, y, w, h, C_PANEL, C_BORDER);

        // Header gradient
        fillGradientV(ctx, x + 1, y + 1, x + w - 1, l.headerBottom(), UiTheme.HEADER_TOP, C_PANEL);

        // Accent top stripe + glow
        ctx.fill(x + 1, y + 1, x + w - 1, y + 3, C_ACCENT);
        fillGradientV(ctx, x + 1, y + 3, x + w - 1, y + 12, C_ACCENT_DIM, UiTheme.TRANSPARENT);

        // Header text
        ctx.text(font,
            Component.literal("⚡ BatClient").withStyle(s -> s.withColor(C_ACCENT).withBold(true)),
            l.left() + 2, y + 10, C_TEXT);
        ctx.text(font,
            Component.literal("Клиент от BatMine").withStyle(s -> s.withColor(C_MUTED)),
            l.left() + 2, y + 23, C_MUTED);
        // Бейдж с установленной версией клиента (раньше здесь было жёстко «v1.0»).
        String versionLabel = UpdatePresentation.versionBadge(UpdateManager.get().installedVersion());
        if (!versionLabel.isEmpty()) {
            drawBadge(ctx, l.rightInsetX(font.width(versionLabel) + 10), y + 13, versionLabel);
        }

        // Sidebar
        int sidebarRight = x + l.sidebarWidth();
        ctx.fill(x + 1, l.headerBottom(), sidebarRight, l.footerTop(), C_SIDEBAR);
        ctx.fill(sidebarRight, l.headerBottom(), sidebarRight + 1, l.footerTop(), C_BORDER);

        // Sidebar label (на узкой колонке обрезается многоточием)
        ctx.text(font,
            Component.literal(fitText("РАЗДЕЛЫ", l.sidebarWidth() - 20)).withStyle(s -> s.withColor(C_MUTED2)),
            l.left(), l.headerBottom() + 4, C_MUTED);

        // Content area dividers
        ctx.fill(x + 1, l.headerBottom(), x + w - 1, l.headerBottom() + 1, C_BORDER);
        ctx.fill(x + 1, l.footerTop(), x + w - 1, l.footerTop() + 1, C_BORDER);

        // Footer gradient
        fillGradientV(ctx, x + 1, l.footerTop() + 1, x + w - 1, y + h - 1, C_PANEL, UiTheme.FOOTER_TINT);

        // Quick-chat preview (rendered before super.render so widgets draw on top)
        if (activeTab == Tab.QUICK_CHAT) {
            renderQuickChatPreview(ctx, mouseX, mouseY);
        }

        // Scrollbars for the scrolled tabs
        if (activeTab == Tab.OPTIMIZATION) {
            renderScrollbar(ctx, optScroll, optContentHeight);
        } else if (activeTab == Tab.DISCORD) {
            renderScrollbar(ctx, discordScroll, discordContentHeight);
        } else if (activeTab == Tab.CHAT) {
            renderScrollbar(ctx, chatScroll, chatContentHeight);
        } else if (activeTab == Tab.UPDATE) {
            renderScrollbar(ctx, updateScroll, updateContentHeight);
        }

        // Discord RPC status dot (bottom of sidebar)
        renderDiscordStatus(ctx);

        super.extractRenderState(ctx, mouseX, mouseY, delta);
    }

    private void renderDiscordStatus(GuiGraphicsExtractor ctx) {
        BatClientConfig cfg = BatClientConfig.get();
        // connected считаем так же, как раньше: выключенный RPC не «подключён»
        DiscordStatus status = DiscordStatus.resolve(
            cfg.discordRpcEnabled, cfg.discordRpcEnabled && DiscordRPCManager.get().isConnected());
        int dotColor = status.color();

        BatClientLayout l = layout();
        int dotY = l.discordDotY();
        int dotX = l.discordDotX();

        // dot (3×3)
        ctx.fill(dotX, dotY, dotX + 5, dotY + 5, dotColor);
        // label
        ctx.text(font,
            Component.literal(fitText(status.label(), l.discordLabelMaxW()))
                .withStyle(s -> s.withColor(dotColor)),
            dotX + 8, dotY - 1, dotColor);
    }

    /** Ползунок прокрутки вкладки: высота содержимого уже посчитана при сборке. */
    private void renderScrollbar(GuiGraphicsExtractor ctx, int scroll, int totalH) {
        BatClientLayout l = layout();
        int visibleH = l.contentVisibleH();
        if (totalH <= visibleH) return;

        int barH      = ScrollGeometry.thumb(visibleH, visibleH, totalH, 16);
        int maxScroll = ScrollGeometry.maxScroll(totalH, visibleH);
        int barOff    = ScrollGeometry.thumbOffset(visibleH, barH, scroll, maxScroll);

        int barX = l.right() - 5;
        int barY = l.contentTop();

        ctx.fill(barX, barY, barX + 3, barY + visibleH, C_MUTED2);
        ctx.fill(barX, barY + barOff, barX + 3, barY + barOff + barH, C_MUTED);
    }

    private void renderQuickChatPreview(GuiGraphicsExtractor ctx, int mouseX, int mouseY) {
        BatClientConfig cfg = BatClientConfig.get();
        BatClientLayout l = layout();
        int left = l.contentLeft();
        int right = left + l.contentInnerW();
        int listY = l.previewListTop();
        int maxRows = l.previewRows();
        int rowH = l.rowHeight();

        // Модель биндов вместо параллельных массивов (§8); пустые команды не участвуют.
        List<QuickChatBind> binds = QuickChatBinds.read(cfg);
        int total = binds.size();
        previewScroll = Mth.clamp(previewScroll, 0, QuickChatFilter.maxScroll(total, maxRows));
        if (maxRows <= 0) return;

        // Section label
        ctx.text(font,
            Component.literal("Назначенные бинды").withStyle(s -> s.withColor(C_MUTED)),
            left, listY - 14, C_MUTED);

        // Separator
        ctx.fill(left, listY - 3, right, listY - 2, C_DIVIDER);

        int shown = 0, skipped = 0;
        for (int slot = 0; slot < total; slot++) {
            QuickChatBind bind = binds.get(slot);
            if (shown >= maxRows) break;
            if (skipped++ < previewScroll) continue;
            String cmd = bind.command();

            int rowY = listY + shown * rowH;
            boolean hover = HitTest.betweenInclusive(mouseX, left, right)
                         && HitTest.between(mouseY, rowY, rowY + rowH);
            if (hover) ctx.fill(left, rowY, right, rowY + rowH, C_ROW_HOVER);

            String keyName = getKeyName(bind.code());
            // key badge: свободная клавиша белая, занятая — жёлтая, как в ванильном управлении
            int keyColor = UiTheme.bindKeyText(
                QuickChatConflicts.isOccupied(binds, slot, BindCodec::usedByGame));
            int kbW = font.width(keyName) + 6;
            ctx.fill(left, rowY + 2, left + kbW, rowY + rowH - 1, C_MUTED2);
            ctx.text(font,
                Component.literal(keyName).withStyle(s -> s.withColor(keyColor)),
                left + 3, rowY + 3, C_TEXT);
            ctx.text(font,
                Component.literal(fitText(cmd, right - (left + kbW + 5))).withStyle(s -> s.withColor(hover ? C_TEXT : UiTheme.COMMAND_IDLE)),
                left + kbW + 5, rowY + 3, C_TEXT);
            shown++;
        }

        if (total == 0) {
            ctx.text(font,
                Component.literal("Нет назначенных слотов").withStyle(s -> s.withColor(C_MUTED).withItalic(true)),
                left, listY + 4, C_MUTED);
        }

        // Scrollbar
        if (total > maxRows) {
            int barX    = right;
            int areaH   = maxRows * rowH;
            int barH    = ScrollGeometry.thumb(areaH, maxRows, total, 14);
            int barOff  = ScrollGeometry.thumbOffset(areaH, barH, previewScroll, total - maxRows);
            ctx.fill(barX, listY, barX + 2, listY + areaH, C_MUTED2);
            ctx.fill(barX, listY + barOff, barX + 2, listY + barOff + barH, C_MUTED);
        }
    }

    // ── Mouse scroll ─────────────────────────────────────────────────────────
    @Override
    public boolean mouseScrolled(double mx, double my, double hAmt, double vAmt) {
        if (activeTab == Tab.QUICK_CHAT) {
            int total   = totalBinds();
            int maxRows = layout().previewRows();
            previewScroll = Mth.clamp(
                previewScroll - (int) Math.signum(vAmt), 0, QuickChatFilter.maxScroll(total, maxRows));
            return true;
        }
        if (activeTab == Tab.OPTIMIZATION) {
            // scroll by one average row (~20px per wheel click)
            // прежний верхний предел был константой 9999, из-за чего колесо могло
            // прокрутить список в пустоту; теперь граница — реальная высота содержимого
            optScroll = ScrollGeometry.clampScroll(
                optScroll - (int)(Math.signum(vAmt) * 20), optContentHeight, layout().contentVisibleH());
            rebuildPanel();
            return true;
        }
        if (activeTab == Tab.DISCORD) {
            discordScroll = ScrollGeometry.clampScroll(
                discordScroll - (int)(Math.signum(vAmt) * 20), discordContentHeight, layout().contentVisibleH());
            rebuildPanel();
            return true;
        }
        if (activeTab == Tab.CHAT) {
            chatScroll = ScrollGeometry.clampScroll(
                chatScroll - (int)(Math.signum(vAmt) * 20), chatContentHeight, layout().contentVisibleH());
            rebuildPanel();
            return true;
        }
        if (activeTab == Tab.UPDATE) {
            updateScroll = ScrollGeometry.clampScroll(
                updateScroll - (int)(Math.signum(vAmt) * 20), updateContentHeight, layout().contentVisibleH());
            rebuildPanel();
            return true;
        }
        return super.mouseScrolled(mx, my, hAmt, vAmt);
    }

    /**
     * Обрезает строку многоточием под ширину панели. Ширина шрифта — версионная,
     * поэтому помощник в адаптере; правило то же, что в биндах и шапке чата.
     */
    private String fitText(String text, int maxWidth) {
        if (maxWidth <= 0) return "";
        if (this.font.width(text) <= maxWidth) return text;
        String ellipsis = "…";
        int ellipsisW = this.font.width(ellipsis);
        if (ellipsisW > maxWidth) return "";
        int lo = 0, hi = text.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (this.font.width(text.substring(0, mid)) + ellipsisW <= maxWidth) lo = mid;
            else hi = mid - 1;
        }
        if (lo > 0 && Character.isHighSurrogate(text.charAt(lo - 1))) lo--;
        return lo == 0 ? ellipsis : text.substring(0, lo) + ellipsis;
    }

    // ── Helpers ───────────────────────────────────────────────────────────────
    private static String tabLabel(Tab tab) {
        return tab.labelKey == null ? tab.label : Component.translatable(tab.labelKey).getString();
    }

    private static MutableComponent tr(String key, Object... args) {
        return args.length == 0 ? Component.translatable(key) : Component.translatable(key, args);
    }

    private static MutableComponent tr(UpdatePresentation.Line line) {
        List<String> args = line.args();
        return args.isEmpty() ? Component.translatable(line.key()) : Component.translatable(line.key(), args.toArray());
    }

    private static int updateStatusColor(UpdateStatus status) {
        if (status == null) return C_MUTED;
        return switch (status) {
            case UPDATE_AVAILABLE -> C_ACCENT;
            case UP_TO_DATE -> UiTheme.ON;
            case SERVICE_UNAVAILABLE, NO_COMPATIBLE_RELEASE -> UiTheme.PENDING;
            case NOT_CHECKED, CHECKING, AUTO_CHECK_DISABLED -> C_MUTED;
        };
    }

    private static int downloadStatusColor(UpdateDownloadState.Status status) {
        if (status == null) return C_MUTED;
        return switch (status) {
            case DONE -> UiTheme.ON;
            case FAILED -> UiTheme.PENDING;
            case IDLE, DOWNLOADING -> C_MUTED;
        };
    }

    private int totalBinds() {
        return QuickChatBinds.countFilled(BatClientConfig.get());
    }

    private String getKeyName(int keycode) {
        // Делегируем в единую схему кодирования (клавиатура/мышь/колесо),
        // иначе коды кнопок мыши (2000+) отрисуются как "#2000".
        return com.wairesd.batmine.batclient.client.BindCodec.displayName(keycode);
    }

    // ── Draw primitives — делегируем в RenderUtil ─────────────────────────────
    static void drawRoundRect(GuiGraphicsExtractor ctx, int x, int y, int w, int h, int fill, int border) {
        RenderUtil.drawRoundRect(ctx, x, y, w, h, fill, border);
    }

    static void fillGradientV(GuiGraphicsExtractor ctx, int x1, int y1, int x2, int y2, int colorTop, int colorBot) {
        RenderUtil.fillGradientV(ctx, x1, y1, x2, y2, colorTop, colorBot);
    }

    private void drawBadge(GuiGraphicsExtractor ctx, int x, int y, String text) {
        int tw = font.width(text) + 10;
        ctx.fill(x, y, x + tw, y + 13, C_ACCENT_DIM);
        ctx.fill(x, y, x + tw, y + 1, C_ACCENT);
        ctx.fill(x, y + 12, x + tw, y + 13, C_ACCENT);
        ctx.centeredText(font,
            Component.literal(text).withStyle(s -> s.withColor(C_ACCENT)), x + tw / 2, y + 3, C_TEXT);
    }

    @Override public void onClose()          { minecraft.gui.setScreen(parent); }
    @Override public boolean isPauseScreen() { return true; }

    // ═════════════════════════════════════════════════════════════════════════
    // Inner widget: NavButton
    // ═════════════════════════════════════════════════════════════════════════
    private class NavButton extends AbstractWidget {
        private final Tab tab;

        NavButton(int x, int y, int w, int h, Tab tab) {
            super(x, y, w, h, Component.literal(tabLabel(tab)));
            this.tab = tab;
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
            boolean active = activeTab == tab;
            boolean hover  = isHovered();

            if (active) {
                // active background
                ctx.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), C_NAV_ACTIVE);
                // left accent bar
                ctx.fill(getX(), getY() + 2, getX() + 3, getY() + getHeight() - 2, C_ACCENT);
                // subtle border
                ctx.fill(getX() + 3, getY(), getX() + getWidth(), getY() + 1, C_BORDER_LIGHT);
                ctx.fill(getX() + 3, getY() + getHeight() - 1, getX() + getWidth(), getY() + getHeight(), C_BORDER_LIGHT);
            } else if (hover) {
                ctx.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), C_ROW_HOVER);
            }

            int textColor = UiTheme.navText(active, hover);

            // label (на сжатой кнопке обрезается многоточием)
            ctx.text(BatClientScreen.this.font,
                Component.literal(fitText(tabLabel(tab), getWidth() - 12))
                    .withStyle(s -> s.withColor(textColor).withBold(active)),
                getX() + 10, getY() + (getHeight() - 8) / 2, textColor);

            // Точка «доступно обновление» на вкладке — пульсирует, пока индикатор виден.
            if (tab == Tab.UPDATE && UpdateManager.get().isUpdateIndicatorVisible()) {
                RenderUtil.drawUpdateBadge(ctx,
                        NotificationIndicator.navBadgeCenterX(getX(), getWidth()),
                        NotificationIndicator.navBadgeCenterY(getY(), getHeight()),
                        System.currentTimeMillis());
            }
        }

        @Override
        public void onClick(net.minecraft.client.input.MouseButtonEvent click, boolean bl) {
            if (activeTab != tab) {
                activeTab = tab;
                previewScroll = 0;
                rebuildPanel();
            }
        }

        @Override protected void updateWidgetNarration(net.minecraft.client.gui.narration.NarrationElementOutput b) {}
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Inner widget: ModernButton
    // ═════════════════════════════════════════════════════════════════════════
    private class ModernButton extends AbstractWidget {
        private static final int REPEAT_ICON_GAP = 4;
        private final java.util.function.Consumer<ModernButton> action;
        private final boolean content = buildingContent;
        private boolean accent = false;
        private boolean repeatIcon = false;

        ModernButton(int x, int y, int w, int h, Component msg, java.util.function.Consumer<ModernButton> action) {
            super(x, y, w, h, msg);
            this.action = action;
        }

        void setAccent(boolean a) { this.accent = a; }
        void setRepeatIcon(boolean r) { this.repeatIcon = r; }

        @Override
        public boolean isMouseOver(double mx, double my) {
            return super.isMouseOver(mx, my) && (!content || insideClip(mx, my));
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
            if (content) ctx.enableScissor(clipLeft(), clipTop(), clipRight(), clipBottom());
            try {
                boolean hover = isHovered() && (!content || insideClip(mouseX, mouseY));

                int bg     = UiTheme.buttonFill(accent, hover);
                int border = UiTheme.buttonBorder(accent, hover);

                drawRoundRect(ctx, getX(), getY(), getWidth(), getHeight(), bg, border);

                if (hover && accent) {
                    fillGradientV(ctx, getX() + 1, getY() + 1, getX() + getWidth() - 1, getY() + getHeight() / 2,
                        UiTheme.BUTTON_SHEEN, UiTheme.TRANSPARENT);
                }

                int textColor = UiTheme.buttonText(accent, hover);
                net.minecraft.client.gui.Font font = BatClientScreen.this.font;
                int textY = getY() + (getHeight() - 8) / 2;
                if (repeatIcon) {
                    // Иконка повтора (как на кнопке «зажать и спамить» в биндах)
                    // слева от текста; вся группа центрируется в кнопке.
                    int textW = font.width(getMessage());
                    int totalW = RepeatIcon.WIDTH + REPEAT_ICON_GAP + textW;
                    int startX = getX() + (getWidth() - totalW) / 2;
                    int iconY = getY() + (getHeight() - RepeatIcon.HEIGHT) / 2;
                    for (int y = 0; y < RepeatIcon.HEIGHT; y++) {
                        int[] runs = RepeatIcon.runs(y);
                        for (int r = 0; r < runs.length; r += 2) {
                            ctx.fill(startX + runs[r], iconY + y, startX + runs[r + 1], iconY + y + 1, textColor);
                        }
                    }
                    ctx.text(font, getMessage(), startX + RepeatIcon.WIDTH + REPEAT_ICON_GAP, textY, textColor);
                } else {
                    ctx.centeredText(font, getMessage(), getX() + getWidth() / 2, textY, textColor);
                }
            } finally {
                if (content) ctx.disableScissor();
            }
        }

        @Override
        public void onClick(net.minecraft.client.input.MouseButtonEvent click, boolean bl) { action.accept(this); }

        @Override protected void updateWidgetNarration(net.minecraft.client.gui.narration.NarrationElementOutput b) {}
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Inner widget: ModernToggle  (iOS-style switch row, dynamic height)
    // ═════════════════════════════════════════════════════════════════════════
    private class ModernToggle extends AbstractWidget {
        private final Component title;
        private final Component desc;
        private final boolean content = buildingContent;
        private boolean state;
        private final java.util.function.Consumer<Boolean> onChange;

        ModernToggle(int x, int y, int w,
                     String title, String desc,
                     boolean state,
                     java.util.function.Consumer<Boolean> onChange) {
            this(x, y, w, Component.literal(title), Component.literal(desc), state, onChange);
        }

        ModernToggle(int x, int y, int w,
                     Component title, Component desc,
                     boolean state,
                     java.util.function.Consumer<Boolean> onChange) {
            super(x, y, w, computeHeight(BatClientScreen.this.font, desc, w), title);
            this.title    = title;
            this.desc     = desc;
            this.state    = state;
            this.onChange = onChange;
        }

        /**
         * Compute row height based on how many lines the description wraps to.
         * Формула — в {@link SwitchStyle}; здесь только замер текста версионным шрифтом
         * (26.x: {@code wordWrapHeight}, 1.21.11: число строк переноса × высота строки).
         */
        static int computeHeight(net.minecraft.client.gui.Font font, String desc, int rowW) {
            return computeHeight(font, Component.literal(desc), rowW);
        }

        static int computeHeight(net.minecraft.client.gui.Font font, Component desc, int rowW) {
            if (!SwitchStyle.hasDescription(desc.getString())) {
                return SwitchStyle.height(font.lineHeight, 0);
            }
            int descH = font.wordWrapHeight(desc, SwitchStyle.textWidth(rowW));
            return SwitchStyle.height(font.lineHeight, descH);
        }

        @Override
        public boolean isMouseOver(double mx, double my) {
            return super.isMouseOver(mx, my) && (!content || insideClip(mx, my));
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
            if (content) ctx.enableScissor(clipLeft(), clipTop(), clipRight(), clipBottom());
            try {
                boolean hover = isHovered() && (!content || insideClip(mouseX, mouseY));

                // Row hover background
                if (hover) {
                    drawRoundRect(ctx, getX(), getY(), getWidth(), getHeight(),
                        C_ROW_HOVER, UiTheme.ROW_HOVER_BORDER);
                }

                // Text block width (leaves room for switch + gap)
                final int lineHeight = BatClientScreen.this.font.lineHeight;
                final int innerPad   = SwitchStyle.INNER_PAD;
                int textW = SwitchStyle.textWidth(getWidth());

                // Title
                int titleColor = UiTheme.rowTitle(hover);
                ctx.text(
                    BatClientScreen.this.font,
                    Component.literal(title.getString()).withStyle(s -> s.withColor(titleColor)),
                    getX() + innerPad, getY() + SwitchStyle.TITLE_TOP_PAD, titleColor);

                // Description — wrapped across as many lines as needed
                if (SwitchStyle.hasDescription(desc.getString())) {
                    int dy = SwitchStyle.descY(getY(), lineHeight);
                    java.util.List<net.minecraft.util.FormattedCharSequence> lines =
                        BatClientScreen.this.font.split(desc, textW);
                    for (net.minecraft.util.FormattedCharSequence line : lines) {
                        ctx.text(BatClientScreen.this.font, line, getX() + innerPad, dy, C_MUTED);
                        dy += lineHeight;
                    }
                }

                // Switch — centred vertically in the row, right-aligned
                int sw  = SwitchStyle.SWITCH_W;
                int sh  = SwitchStyle.SWITCH_H;
                int sx  = SwitchStyle.trackX(getX(), getWidth());
                int sy  = SwitchStyle.trackY(getY(), getHeight());

                // track color: on/off без анимации переключения
                float anim = state ? 1f : 0f;
                drawRoundRect(ctx, sx, sy, sw, sh,
                    UiTheme.trackFill(state, anim), UiTheme.trackBorder(state, anim));

                // inner glow when ON
                if (state) {
                    ctx.fill(sx + 1, sy + 1, sx + sw - 1, sy + sh / 2, UiTheme.trackGlow(anim));
                }

                // knob
                int knobSize = SwitchStyle.knobSize();
                int kx = SwitchStyle.knobX(sx, anim);
                int ky = SwitchStyle.knobY(sy);
                ctx.fill(kx, ky, kx + knobSize, ky + knobSize, UiTheme.knobFill(anim));
                // knob shadow
                ctx.fill(kx + 1, ky + knobSize, kx + knobSize + 1, ky + knobSize + 1, UiTheme.KNOB_SHADOW);
            } finally {
                if (content) ctx.disableScissor();
            }
        }

        @Override
        public void onClick(net.minecraft.client.input.MouseButtonEvent click, boolean bl) {
            state = !state;
            onChange.accept(state);
        }

        @Override protected void updateWidgetNarration(net.minecraft.client.gui.narration.NarrationElementOutput b) {}
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Inner widget: ModernTextRow  (read-only wrapped text block)
    // ═════════════════════════════════════════════════════════════════════════
    private class ModernTextRow extends AbstractWidget {
        private static final int TEXT_PAD = 5;
        private final Component line;
        private final int color;
        private final boolean content = buildingContent;

        ModernTextRow(int x, int y, int w, Component line, int color) {
            super(x, y, w, computeHeight(net.minecraft.client.Minecraft.getInstance().font, line, w), Component.empty());
            this.line = line;
            this.color = color;
            this.active = false;
        }

        static int computeHeight(net.minecraft.client.gui.Font font, Component line, int rowW) {
            int innerW = Math.max(1, rowW - TEXT_PAD * 2);
            int lines = Math.max(1, font.split(line, innerW).size());
            return TEXT_PAD * 2 + lines * font.lineHeight;
        }

        @Override
        public boolean isMouseOver(double mx, double my) {
            return super.isMouseOver(mx, my) && (!content || insideClip(mx, my));
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
            if (content) ctx.enableScissor(clipLeft(), clipTop(), clipRight(), clipBottom());
            try {
                RenderUtil.drawRoundRect(ctx, getX(), getY(), getWidth(), getHeight(),
                        UiTheme.BUTTON_IDLE, UiTheme.BORDER);
                net.minecraft.client.gui.Font renderer = net.minecraft.client.Minecraft.getInstance().font;
                int innerW = Math.max(1, getWidth() - TEXT_PAD * 2);
                int dy = getY() + TEXT_PAD;
                for (net.minecraft.util.FormattedCharSequence row : renderer.split(line, innerW)) {
                    ctx.text(renderer, row, getX() + TEXT_PAD, dy, color);
                    dy += renderer.lineHeight;
                }
            } finally {
                if (content) ctx.disableScissor();
            }
        }

        @Override
        public void onClick(net.minecraft.client.input.MouseButtonEvent click, boolean bl) {
        }

        @Override
        protected void updateWidgetNarration(net.minecraft.client.gui.narration.NarrationElementOutput b) {
        }
    }
}
