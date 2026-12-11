package com.wairesd.batmine.batclient.client.gui;

import com.wairesd.batmine.batclient.client.BatClientConfig;
import com.wairesd.batmine.batclient.client.discord.DiscordRPCManager;
import com.wairesd.batmine.batclient.core.discord.DiscordStatus;
import com.wairesd.batmine.batclient.core.quickchat.QuickChatBind;
import com.wairesd.batmine.batclient.core.quickchat.QuickChatBinds;
import com.wairesd.batmine.batclient.core.quickchat.QuickChatFilter;
import com.wairesd.batmine.batclient.core.render.HologramOcclusionMode;
import com.wairesd.batmine.batclient.core.ui.HitTest;
import com.wairesd.batmine.batclient.core.ui.OptimizationRows;
import com.wairesd.batmine.batclient.core.ui.OptimizationRows.Row;
import com.wairesd.batmine.batclient.core.ui.PanelLayout;
import com.wairesd.batmine.batclient.core.ui.ScrollGeometry;
import com.wairesd.batmine.batclient.core.ui.ScrollGeometry.PlacedRow;
import com.wairesd.batmine.batclient.core.ui.SwitchStyle;
import com.wairesd.batmine.batclient.core.ui.UiTheme;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

import java.util.List;

public class BatClientScreen extends Screen {

    // ── Layout ────────────────────────────────────────────────────────────────
    private static final int W          = 520;
    private static final int H          = 360;
    private static final int SIDEBAR_W  = 130;
    private static final int HEADER_H   = 48;
    private static final int FOOTER_H   = 34;
    private static final int PAD        = 14;
    private static final int ROW_H      = 16;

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
        OPTIMIZATION("⚙", "Оптимизации"),
        QUICK_CHAT  ("⌨", "Бинды"),
        DISCORD     ("◈", "Discord"),
        CHAT        ("◫", "Чат");

        final String icon, label;
        Tab(String icon, String label) { this.icon = icon; this.label = label; }
    }
    private Tab activeTab = Tab.OPTIMIZATION;

    // ── State ─────────────────────────────────────────────────────────────────
    private final Screen parent;
    private int previewScroll = 0;
    private int optScroll = 0;          // scroll offset (rows) for the Optimization tab
    /** Полная высота содержимого вкладки оптимизаций — нужна для clamp скролла и ползунка. */
    private int optContentHeight = 0;

    /** Макет панели; пересчитывается только при изменении размера экрана. */
    private PanelLayout layout;

    // ── Ctor ──────────────────────────────────────────────────────────────────
    public BatClientScreen(Screen parent) {
        super(Text.literal("BatClient"));
        this.parent = parent;
    }

    // ── Geometry helpers ─────────────────────────────────────────────────────
    private int px() { return layout().x(); }
    private int py() { return layout().y(); }
    private int contentX()  { return layout().contentX(); }
    private int contentW()  { return layout().contentW(); }
    private int contentY()  { return layout().contentY(); }
    private int contentH()  { return layout().contentH(); }

    /**
     * Формулы положений — в {@link PanelLayout}; здесь только кэш на текущий
     * размер экрана, чтобы не создавать объект каждый кадр.
     */
    private PanelLayout layout() {
        PanelLayout l = layout;
        if (l == null || l.screenW() != width || l.screenH() != height) {
            l = new PanelLayout(width, height, W, H, HEADER_H, FOOTER_H, PAD, SIDEBAR_W);
            layout = l;
        }
        return l;
    }

    // ── Init ──────────────────────────────────────────────────────────────────
    @Override
    protected void init() {
        previewScroll = 0;
        optScroll = 0;
        rebuildPanel();
    }

    private void rebuildPanel() {
        this.clearChildren();

        int x  = px(), y = py();

        // ── Nav buttons (sidebar) ────────────────────────────────────────────
        Tab[] tabs = Tab.values();
        for (int i = 0; i < tabs.length; i++) {
            Tab t = tabs[i];
            int navY = y + HEADER_H + i * 36 + 22;
            this.addDrawableChild(new NavButton(x + 6, navY, SIDEBAR_W - 12, 28, t));
        }

        // ── Close button ─────────────────────────────────────────────────────
        this.addDrawableChild(new ModernButton(
            layout().centeredX(88), layout().footerButtonY(20), 88, 20,
            Text.literal("Закрыть"), btn -> this.close()
        ));

        // ── Content area widgets ──────────────────────────────────────────────
        if (activeTab == Tab.OPTIMIZATION) {
            buildOptimizationTab();
        } else if (activeTab == Tab.QUICK_CHAT) {
            buildQuickChatTab();
        } else if (activeTab == Tab.DISCORD) {
            buildDiscordTab();
        } else {
            buildChatTab();
        }
    }

    private void buildOptimizationTab() {
        BatClientConfig cfg = BatClientConfig.get();
        int cx = contentX() + PAD;
        int tw = contentW() - PAD * 2;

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
                : ModernToggle.computeHeight(textRenderer, ((Row.Toggle) row).desc(), tw);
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
        int cx = contentX() + PAD;
        int cy = contentY() + PAD;
        int tw = contentW() - PAD * 2;

        ModernButton configBtn = new ModernButton(cx, cy, tw, 24,
            Text.literal("✎  Настроить бинды"),
            btn -> this.client.setScreen(new QuickChatScreen(this))
        );
        configBtn.setAccent(true);
        this.addDrawableChild(configBtn);
    }

    private void buildDiscordTab() {
        BatClientConfig cfg = BatClientConfig.get();
        int cx = contentX() + PAD;
        int cy = contentY() + PAD;
        int tw = contentW() - PAD * 2;

        // Toggle вкл/выкл RPC
        addToggle(cx, cy, tw, "Discord Rich Presence",
            "Показывать активность в Discord",
            cfg.discordRpcEnabled,
            val -> {
                cfg.update(c -> c.discordRpcEnabled = val);
                if (val) DiscordRPCManager.get().start();
                else     DiscordRPCManager.get().stop();
            });
        cy += 38;

        // Поле State
        addTextRow(cx, cy, tw, "State:", cfg.discordRpcState.isBlank() ? "BatMine" : cfg.discordRpcState,
            "Текст в строке State активности", newVal -> {
                cfg.update(c -> c.discordRpcState = newVal);
                DiscordRPCManager.get().update();
            });
        cy += 30;

        // Поле Details (override)
        addTextRow(cx, cy, tw, "Details:", cfg.discordRpcDetails.isBlank() ? "(авто)" : cfg.discordRpcDetails,
            "Переопределить строку Details (пусто = авто)", newVal -> {
                cfg.update(c -> c.discordRpcDetails = newVal.equals("(авто)") ? "" : newVal);
                DiscordRPCManager.get().update();
            });
        cy += 30;

        // Кнопка "Обновить сейчас"
        ModernButton updateBtn = new ModernButton(cx, cy, tw, 22,
            Text.literal("↺  Обновить активность"),
            btn -> DiscordRPCManager.get().update()
        );
        this.addDrawableChild(updateBtn);
    }

    private void buildChatTab() {
        com.wairesd.batmine.batclient.client.chat.ChatManager mgr =
            com.wairesd.batmine.batclient.client.chat.ChatManager.get();
        int cx = contentX() + PAD;
        int cy = contentY() + PAD;
        int tw = contentW() - PAD * 2;

        // Включить кастомный чат: единая точка правки и сохранения — ChatState.edit (§10)
        addToggle(cx, cy, tw, "Кастомный чат",
            "Окна и вкладки. Открой чат для перемещения",
            mgr.enabled,
            val -> { mgr.edit(m -> m.enabled = val); rebuildPanel(); });
        cy += 38;

        if (mgr.enabled) {
            // Инфо
            String info = "Окон: " + mgr.getWindows().size();
            this.addDrawableChild(new ModernButton(cx, cy, tw, 20,
                Text.literal(info).styled(s -> s.withColor(C_MUTED)), b -> {}));
            cy += 26;

            // Подсказка
            this.addDrawableChild(new ModernButton(cx, cy, tw, 18,
                Text.literal("Открой чат: тело — двигать, край — resize")
                    .styled(s -> s.withColor(C_MUTED)), b -> {}));
            cy += 24;
        }

        // Настройки окон/вкладок
        ModernButton settingsBtn = new ModernButton(cx, cy, tw, 24,
            Text.literal("⚙  Окна и вкладки"),
            b -> client.setScreen(new ChatSettingsScreen(this)));
        settingsBtn.setAccent(true);
        this.addDrawableChild(settingsBtn);
        cy += 28;

        // Фичи чата (timestamps, пинг, копирование, анимация)
        ModernButton featuresBtn = new ModernButton(cx, cy, tw, 24,
            Text.literal("✦  Фичи чата"),
            b -> client.setScreen(new ChatFeaturesScreen(this)));
        this.addDrawableChild(featuresBtn);
    }

    /** Строка с кликабельным значением — открывает простой input через Chat. */
    private void addTextRow(int x, int y, int w, String label, String value,
                            String tooltip, java.util.function.Consumer<String> onChange) {
        // Кнопка-строка: "Label  [value]"  — клик открывает QuickEdit
        ModernButton btn = new ModernButton(x, y, w, 22,
            Text.literal(label + " ").append(
                Text.literal(value).styled(s -> s.withColor(C_ACCENT))),
            b -> {
                // Открываем мини-экран редактирования
                client.setScreen(new TextEditScreen(this, label, value, onChange));
            }
        );
        this.addDrawableChild(btn);
    }

    private void addToggle(int x, int y, int w, String title, String desc,
                           boolean state, java.util.function.Consumer<Boolean> onChange) {
        this.addDrawableChild(new ModernToggle(x, y, w, title, desc, state, onChange));
    }

    /** Кнопка «Режим: …» — подпись и цикл переключения живут в {@link HologramOcclusionMode}. */
    private void addModeButton(int x, int y, int w, Row.Mode row) {
        String modeLabel = HologramOcclusionMode.label(row.value().get());
        ModernButton btn = new ModernButton(x, y, w, 24,
            Text.literal("Режим: ").append(
                Text.literal(modeLabel).styled(s -> s.withColor(C_ACCENT).withBold(true))),
            b -> {
                row.write().accept(HologramOcclusionMode.next(row.value().get()));
                applyEffect(row.effect());
            }
        );
        this.addDrawableChild(btn);
    }

    // ── Render ────────────────────────────────────────────────────────────────
    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        this.renderDarkening(ctx);

        int x = px(), y = py();

        // Outer glow
        fillGradientV(ctx, x - 2, y - 2, x + W + 2, y + 4, UiTheme.TRANSPARENT, UiTheme.SHADOW);
        fillGradientV(ctx, x - 2, y + H - 4, x + W + 2, y + H + 2, UiTheme.SHADOW, UiTheme.TRANSPARENT);

        // Main panel
        drawRoundRect(ctx, x, y, W, H, C_PANEL, C_BORDER);

        // Header gradient
        fillGradientV(ctx, x + 1, y + 1, x + W - 1, y + HEADER_H, UiTheme.HEADER_TOP, C_PANEL);

        // Accent top stripe + glow
        ctx.fill(x + 1, y + 1, x + W - 1, y + 3, C_ACCENT);
        fillGradientV(ctx, x + 1, y + 3, x + W - 1, y + 12, C_ACCENT_DIM, UiTheme.TRANSPARENT);

        // Header text
        ctx.drawTextWithShadow(textRenderer,
            Text.literal("⚡ BatClient").styled(s -> s.withColor(C_ACCENT).withBold(true)),
            x + PAD + 2, y + 10, C_TEXT);
        ctx.drawTextWithShadow(textRenderer,
            Text.literal("Клиент от BatMine").styled(s -> s.withColor(C_MUTED)),
            x + PAD + 2, y + 23, C_MUTED);
        drawBadge(ctx, x + W - 58, y + 13, "v1.0");

        // Sidebar
        ctx.fill(x + 1, y + HEADER_H, x + SIDEBAR_W, y + H - FOOTER_H, C_SIDEBAR);
        ctx.fill(x + SIDEBAR_W, y + HEADER_H, x + SIDEBAR_W + 1, y + H - FOOTER_H, C_BORDER);

        // Sidebar label
        ctx.drawTextWithShadow(textRenderer,
            Text.literal("РАЗДЕЛЫ").styled(s -> s.withColor(C_MUTED2)),
            x + PAD, y + HEADER_H + 4, C_MUTED);

        // Content area dividers
        ctx.fill(x + 1, y + HEADER_H, x + W - 1, y + HEADER_H + 1, C_BORDER);
        ctx.fill(x + 1, y + H - FOOTER_H, x + W - 1, y + H - FOOTER_H + 1, C_BORDER);

        // Footer gradient
        fillGradientV(ctx, x + 1, y + H - FOOTER_H + 1, x + W - 1, y + H - 1, C_PANEL, UiTheme.FOOTER_TINT);

        // Quick-chat preview (rendered before super.render so widgets draw on top)
        if (activeTab == Tab.QUICK_CHAT) {
            renderQuickChatPreview(ctx, mouseX, mouseY);
        }

        // Scrollbar for the Optimization tab
        if (activeTab == Tab.OPTIMIZATION) {
            renderOptScrollbar(ctx);
        }

        // Discord RPC status dot (bottom of sidebar)
        renderDiscordStatus(ctx, x, y);

        super.render(ctx, mouseX, mouseY, delta);
    }

    private void renderDiscordStatus(DrawContext ctx, int x, int y) {
        BatClientConfig cfg = BatClientConfig.get();
        // connected считаем так же, как раньше: выключенный RPC не «подключён»
        DiscordStatus status = DiscordStatus.resolve(
            cfg.discordRpcEnabled, cfg.discordRpcEnabled && DiscordRPCManager.get().isConnected());
        int dotColor = status.color();

        int dotY = y + H - FOOTER_H - 18;
        int dotX = x + 12;

        // dot (3×3)
        ctx.fill(dotX, dotY, dotX + 5, dotY + 5, dotColor);
        // label
        ctx.drawTextWithShadow(textRenderer,
            Text.literal(status.label()).styled(s -> s.withColor(dotColor)),
            dotX + 8, dotY - 1, dotColor);
    }

    private void renderOptScrollbar(DrawContext ctx) {
        // Высота содержимого уже посчитана в buildOptimizationTab; в 26.x этот метод
        // в третий раз повторял все описания строк литералами, чтобы её получить.
        int totalH   = optContentHeight;
        int visibleH = layout().contentVisibleH();
        if (totalH <= visibleH) return;

        int barH      = ScrollGeometry.thumb(visibleH, visibleH, totalH, 16);
        int maxScroll = ScrollGeometry.maxScroll(totalH, visibleH);
        int barOff    = ScrollGeometry.thumbOffset(visibleH, barH, optScroll, maxScroll);

        int barX = contentX() + contentW() - 5;
        int barY = contentY() + PAD;

        ctx.fill(barX, barY, barX + 3, barY + visibleH, C_MUTED2);
        ctx.fill(barX, barY + barOff, barX + 3, barY + barOff + barH, C_MUTED);
    }

    private void renderQuickChatPreview(DrawContext ctx, int mouseX, int mouseY) {
        BatClientConfig cfg = BatClientConfig.get();
        int cx = contentX();
        int cy = contentY();
        int listY = cy + PAD + 30;
        int maxRows = (contentH() - PAD * 2 - 30) / ROW_H;

        // Модель биндов вместо параллельных массивов (§8); пустые команды не участвуют.
        List<QuickChatBind> binds = QuickChatBinds.read(cfg);
        int total = binds.size();

        // Section label
        ctx.drawTextWithShadow(textRenderer,
            Text.literal("Назначенные бинды").styled(s -> s.withColor(C_MUTED)),
            cx + PAD, listY - 14, C_MUTED);

        // Separator
        ctx.fill(cx + PAD, listY - 3, cx + contentW() - PAD, listY - 2, C_DIVIDER);

        previewScroll = MathHelper.clamp(previewScroll, 0, QuickChatFilter.maxScroll(total, maxRows));

        int shown = 0, skipped = 0;
        for (QuickChatBind bind : binds) {
            if (shown >= maxRows) break;
            if (skipped++ < previewScroll) continue;
            String cmd = bind.command();

            int rowY = listY + shown * ROW_H;
            boolean hover = HitTest.betweenInclusive(mouseX, cx + PAD, cx + contentW() - PAD)
                         && HitTest.between(mouseY, rowY, rowY + ROW_H);
            if (hover) ctx.fill(cx + PAD, rowY, cx + contentW() - PAD, rowY + ROW_H, C_ROW_HOVER);

            String keyName = getKeyName(bind.code());
            // key badge
            int kbW = textRenderer.getWidth(keyName) + 6;
            ctx.fill(cx + PAD, rowY + 2, cx + PAD + kbW, rowY + ROW_H - 1, C_MUTED2);
            ctx.drawTextWithShadow(textRenderer,
                Text.literal(keyName).styled(s -> s.withColor(C_ACCENT)),
                cx + PAD + 3, rowY + 3, C_TEXT);
            ctx.drawTextWithShadow(textRenderer,
                Text.literal(cmd).styled(s -> s.withColor(hover ? C_TEXT : UiTheme.COMMAND_IDLE)),
                cx + PAD + kbW + 5, rowY + 3, C_TEXT);
            shown++;
        }

        if (total == 0) {
            ctx.drawTextWithShadow(textRenderer,
                Text.literal("Нет назначенных слотов").styled(s -> s.withColor(C_MUTED).withItalic(true)),
                cx + PAD, listY + 4, C_MUTED);
        }

        // Scrollbar
        if (total > maxRows) {
            int barX    = cx + contentW() - PAD;
            int areaH   = maxRows * ROW_H;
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
            int maxRows = (contentH() - PAD * 2 - 30) / ROW_H;
            previewScroll = MathHelper.clamp(
                previewScroll - (int) Math.signum(vAmt), 0, QuickChatFilter.maxScroll(total, maxRows));
            return true;
        }
        if (activeTab == Tab.OPTIMIZATION) {
            // прокрутка на среднюю строку (~20px за щелчок колеса); предел — реальная
            // высота содержимого, общая формула clamp вынесена в ScrollGeometry
            optScroll = ScrollGeometry.clampScroll(
                optScroll - (int)(Math.signum(vAmt) * 20), optContentHeight, layout().contentVisibleH());
            rebuildPanel();
            return true;
        }
        return super.mouseScrolled(mx, my, hAmt, vAmt);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────
    private int totalBinds() {
        return QuickChatBinds.countFilled(BatClientConfig.get());
    }

    private String getKeyName(int keycode) {
        // Делегируем в единую схему кодирования (клавиатура/мышь/колесо),
        // иначе коды кнопок мыши (2000+) отрисуются как "#2000".
        return com.wairesd.batmine.batclient.client.BindCodec.displayName(keycode);
    }

    // ── Draw primitives — делегируем в RenderUtil ─────────────────────────────
    static void drawRoundRect(DrawContext ctx, int x, int y, int w, int h, int fill, int border) {
        RenderUtil.drawRoundRect(ctx, x, y, w, h, fill, border);
    }

    static void fillGradientV(DrawContext ctx, int x1, int y1, int x2, int y2, int colorTop, int colorBot) {
        RenderUtil.fillGradientV(ctx, x1, y1, x2, y2, colorTop, colorBot);
    }

    private void drawBadge(DrawContext ctx, int x, int y, String text) {
        int tw = textRenderer.getWidth(text) + 10;
        ctx.fill(x, y, x + tw, y + 13, C_ACCENT_DIM);
        ctx.fill(x, y, x + tw, y + 1, C_ACCENT);
        ctx.fill(x, y + 12, x + tw, y + 13, C_ACCENT);
        ctx.drawCenteredTextWithShadow(textRenderer,
            Text.literal(text).styled(s -> s.withColor(C_ACCENT)), x + tw / 2, y + 3, C_TEXT);
    }

    @Override public void close()          { client.setScreen(parent); }
    @Override public boolean shouldPause() { return true; }

    // ═════════════════════════════════════════════════════════════════════════
    // Inner widget: NavButton
    // ═════════════════════════════════════════════════════════════════════════
    private class NavButton extends ClickableWidget {
        private final Tab tab;

        NavButton(int x, int y, int w, int h, Tab tab) {
            super(x, y, w, h, Text.literal(tab.label));
            this.tab = tab;
        }

        @Override
        protected void renderWidget(DrawContext ctx, int mouseX, int mouseY, float delta) {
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
            int iconColor = UiTheme.navIcon(active, hover);

            // icon
            ctx.drawTextWithShadow(BatClientScreen.this.textRenderer,
                Text.literal(tab.icon).styled(s -> s.withColor(iconColor)),
                getX() + 10, getY() + (getHeight() - 8) / 2, textColor);

            // label
            ctx.drawTextWithShadow(BatClientScreen.this.textRenderer,
                Text.literal(tab.label).styled(s -> s.withColor(textColor).withBold(active)),
                getX() + 24, getY() + (getHeight() - 8) / 2, textColor);
        }

        @Override
        public void onClick(net.minecraft.client.gui.Click click, boolean bl) {
            if (activeTab != tab) {
                activeTab = tab;
                previewScroll = 0;
                rebuildPanel();
            }
        }

        @Override protected void appendClickableNarrations(net.minecraft.client.gui.screen.narration.NarrationMessageBuilder b) {}
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Inner widget: ModernButton
    // ═════════════════════════════════════════════════════════════════════════
    private static class ModernButton extends ClickableWidget {
        private final java.util.function.Consumer<ModernButton> action;
        private boolean accent = false;

        ModernButton(int x, int y, int w, int h, Text msg, java.util.function.Consumer<ModernButton> action) {
            super(x, y, w, h, msg);
            this.action = action;
        }

        void setAccent(boolean a) { this.accent = a; }

        @Override
        protected void renderWidget(DrawContext ctx, int mouseX, int mouseY, float delta) {
            boolean hover = isHovered();

            int bg     = UiTheme.buttonFill(accent, hover);
            int border = UiTheme.buttonBorder(accent, hover);

            drawRoundRect(ctx, getX(), getY(), getWidth(), getHeight(), bg, border);

            if (hover && accent) {
                fillGradientV(ctx, getX() + 1, getY() + 1, getX() + getWidth() - 1, getY() + getHeight() / 2,
                    UiTheme.BUTTON_SHEEN, UiTheme.TRANSPARENT);
            }

            int textColor = UiTheme.buttonText(accent, hover);
            ctx.drawCenteredTextWithShadow(
                net.minecraft.client.MinecraftClient.getInstance().textRenderer,
                getMessage(), getX() + getWidth() / 2, getY() + (getHeight() - 8) / 2, textColor);
        }

        @Override
        public void onClick(net.minecraft.client.gui.Click click, boolean bl) { action.accept(this); }

        @Override protected void appendClickableNarrations(net.minecraft.client.gui.screen.narration.NarrationMessageBuilder b) {}
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Inner widget: ModernToggle  (iOS-style switch row)
    // ═════════════════════════════════════════════════════════════════════════
    private class ModernToggle extends ClickableWidget {
        private final String title;
        private final String desc;
        private boolean state;
        private final java.util.function.Consumer<Boolean> onChange;
        private float anim; // 0=off, 1=on

        ModernToggle(int x, int y, int w,
                     String title, String desc,
                     boolean state,
                     java.util.function.Consumer<Boolean> onChange) {
            super(x, y, w, computeHeight(BatClientScreen.this.textRenderer, desc, w), Text.literal(title));
            this.title    = title;
            this.desc     = desc;
            this.state    = state;
            this.onChange = onChange;
            this.anim     = state ? 1f : 0f;
        }

        /**
         * Compute row height based on how many lines the description wraps to.
         * Формула — в {@link SwitchStyle}; здесь только замер текста версионным шрифтом
         * (1.21.11: число строк переноса × высота строки).
         */
        static int computeHeight(net.minecraft.client.font.TextRenderer font, String desc, int rowW) {
            if (!SwitchStyle.hasDescription(desc)) {
                return SwitchStyle.height(font.fontHeight, 0);
            }
            int descH = font.wrapLines(Text.literal(desc), SwitchStyle.textWidth(rowW)).size() * font.fontHeight;
            return SwitchStyle.height(font.fontHeight, descH);
        }

        @Override
        protected void renderWidget(DrawContext ctx, int mouseX, int mouseY, float delta) {
            boolean hover = isHovered();

            // Animate toggle knob
            anim = SwitchStyle.ease(anim, state, delta);

            // Row hover background
            if (hover) {
                drawRoundRect(ctx, getX(), getY(), getWidth(), getHeight(),
                    C_ROW_HOVER, UiTheme.ROW_HOVER_BORDER);
            }

            // Text block width (leaves room for switch + gap)
            final int lineHeight = BatClientScreen.this.textRenderer.fontHeight;
            final int innerPad   = SwitchStyle.INNER_PAD;
            int textW = SwitchStyle.textWidth(getWidth());

            // Title
            int titleColor = UiTheme.rowTitle(hover);
            ctx.drawTextWithShadow(
                BatClientScreen.this.textRenderer,
                Text.literal(title).styled(s -> s.withColor(titleColor)),
                getX() + innerPad, getY() + SwitchStyle.TITLE_TOP_PAD, titleColor);

            // Description — wrapped across as many lines as needed
            if (SwitchStyle.hasDescription(desc)) {
                int dy = SwitchStyle.descY(getY(), lineHeight);
                for (net.minecraft.text.OrderedText line : BatClientScreen.this.textRenderer.wrapLines(Text.literal(desc), textW)) {
                    ctx.drawTextWithShadow(BatClientScreen.this.textRenderer, line, getX() + innerPad, dy, C_MUTED);
                    dy += lineHeight;
                }
            }

            // Switch — centred vertically in the row, right-aligned
            int sw  = SwitchStyle.SWITCH_W;
            int sh  = SwitchStyle.SWITCH_H;
            int sx  = SwitchStyle.trackX(getX(), getWidth());
            int sy  = SwitchStyle.trackY(getY(), getHeight());

            // track color: interpolate off→on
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
        }

        @Override
        public void onClick(net.minecraft.client.gui.Click click, boolean bl) {
            state = !state;
            onChange.accept(state);
        }

        @Override protected void appendClickableNarrations(net.minecraft.client.gui.screen.narration.NarrationMessageBuilder b) {}
    }
}
