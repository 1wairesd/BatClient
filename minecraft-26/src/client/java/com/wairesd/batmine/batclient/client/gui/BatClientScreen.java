package com.wairesd.batmine.batclient.client.gui;

import com.wairesd.batmine.batclient.client.BatClientConfig;
import com.wairesd.batmine.batclient.client.discord.DiscordRPCManager;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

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
    private static final int C_BG           = 0xFF0D0D0F;
    private static final int C_PANEL        = 0xFF141416;
    private static final int C_SIDEBAR      = 0xFF0F0F11;
    private static final int C_BORDER       = 0xFF2A2A2E;
    private static final int C_BORDER_LIGHT = 0xFF3A3A3F;
    private static final int C_ACCENT       = 0xFFEF4444;
    private static final int C_ACCENT_DIM   = 0x33EF4444;
    private static final int C_ACCENT_GLOW  = 0x18EF4444;
    private static final int C_NAV_ACTIVE   = 0xFF1C1416;
    private static final int C_TEXT         = 0xFFF2F2F2;
    private static final int C_MUTED        = 0xFF777780;
    private static final int C_MUTED2       = 0xFF444448;
    private static final int C_ON           = 0xFF22C55E;
    private static final int C_ON_DIM       = 0x2222C55E;
    private static final int C_OFF          = 0xFF3A3A3F;
    private static final int C_ROW_HOVER    = 0x0FFFFFFF;
    private static final int C_DIVIDER      = 0xFF1E1E22;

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

    // hover tracking (for rows/nav items – recomputed each frame)
    private int hoveredNavIdx   = -1;
    private int hoveredRowIdx   = -1;

    // toggle animation (per-toggle float 0..1)
    private final float[] toggleAnim = new float[8];

    // custom widget list so we can render them manually (for z-order control)
    private final List<ModernToggle>  toggles  = new ArrayList<>();
    private final List<NavButton>     navBtns  = new ArrayList<>();
    private ModernButton closeBtn;

    // ── Ctor ──────────────────────────────────────────────────────────────────
    public BatClientScreen(Screen parent) {
        super(Component.literal("BatClient"));
        this.parent = parent;
    }

    // ── Geometry helpers ─────────────────────────────────────────────────────
    private int px() { return width  / 2 - W / 2; }
    private int py() { return height / 2 - H / 2; }
    private int contentX()  { return px() + SIDEBAR_W; }
    private int contentW()  { return W - SIDEBAR_W; }
    private int contentY()  { return py() + HEADER_H; }
    private int contentH()  { return H - HEADER_H - FOOTER_H; }

    // ── Init ──────────────────────────────────────────────────────────────────
    @Override protected void init() {
        previewScroll = 0;
        optScroll = 0;
        toggles.clear();
        navBtns.clear();
        rebuildPanel();
    }

    private void rebuildPanel() {
        this.clearWidgets();
        toggles.clear();
        navBtns.clear();

        int x  = px(), y = py();

        // ── Nav buttons (sidebar) ────────────────────────────────────────────
        Tab[] tabs = Tab.values();
        for (int i = 0; i < tabs.length; i++) {
            Tab t = tabs[i];
            int navY = y + HEADER_H + i * 36 + 22;
            NavButton btn = new NavButton(x + 6, navY, SIDEBAR_W - 12, 28, t);
            navBtns.add(btn);
            this.addRenderableWidget(btn);
        }

        // ── Close button ─────────────────────────────────────────────────────
        closeBtn = new ModernButton(
            x + W / 2 - 44, y + H - FOOTER_H + (FOOTER_H - 20) / 2, 88, 20,
            Component.literal("Закрыть"), btn -> this.onClose()
        );
        this.addRenderableWidget(closeBtn);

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

        record OptRow(String title, String desc, java.util.function.BooleanSupplier get,
                      java.util.function.Consumer<Boolean> set) {}
        List<Object> rows = new ArrayList<>();

        rows.add(new OptRow("Скрытие голограмм", "Скрывает голограммы за блоками",
            () -> cfg.hologramOcclusion,
            val -> { cfg.hologramOcclusion = val; cfg.save(); rebuildPanel(); }));
        if (cfg.hologramOcclusion) rows.add("mode_button");

        rows.add(new OptRow("Скрытие частиц", "Не создаёт частицы за блоками",
            () -> cfg.particleCulling,
            val -> { cfg.particleCulling = val; cfg.save(); }));
        rows.add(new OptRow("Дедупликация пакетов", "Фильтрует дублирующиеся entity-пакеты",
            () -> cfg.packetDeduplication,
            val -> { cfg.packetDeduplication = val; cfg.save(); }));
        rows.add(new OptRow("Кэш рендера текста", "Переиспользует замеры текста",
            () -> cfg.textRenderCache,
            val -> { cfg.textRenderCache = val; cfg.save(); }));
        rows.add(new OptRow("Пропуск ArmorStand", "Не рендерит тело невидимых ArmorStand",
            () -> cfg.invisibleArmorStandSkip,
            val -> { cfg.invisibleArmorStandSkip = val; cfg.save(); }));
        rows.add(new OptRow("Физган: колесо не листает слот",
            "Пока держишь объект, колесо двигает его, а слот не меняется",
            () -> cfg.physgunScrollLock,
            val -> { cfg.physgunScrollLock = val; cfg.save(); }));
        rows.add(new OptRow("Физган: луч мода", "Рисует луч физгана модом вместо частиц сервера",
            () -> cfg.physgunBeam,
            val -> { cfg.physgunBeam = val; cfg.save();
                     com.wairesd.batmine.batclient.client.PhysgunScroll.refreshCapabilities(); }));
        rows.add(new OptRow("Физган: поднимать руки",
            "Руки вперёд, как с арбалетом. Выкл: пушка у тела, луч из её ствола",
            () -> cfg.physgunRaiseArms,
            val -> { cfg.physgunRaiseArms = val; cfg.save(); }));

        // mode_button fixed height; toggles use dynamic height via computeHeight
        final int MODE_H = 38;
        int visibleH = contentH() - PAD * 2;

        // Build row heights list first so we can skip properly
        int[] heights = new int[rows.size()];
        for (int i = 0; i < rows.size(); i++) {
            heights[i] = rows.get(i) instanceof String
                ? MODE_H
                : ModernToggle.computeHeight(font, ((OptRow) rows.get(i)).desc(), tw);
        }

        // total scrollable height
        int totalH = 0;
        for (int h : heights) totalH += h;
        optScroll = Mth.clamp(optScroll, 0, Math.max(0, totalH - visibleH));

        int toggleIdx = 0;
        int cy = contentY() + PAD - optScroll;
        for (int i = 0; i < rows.size(); i++) {
            int h = heights[i];
            // skip fully hidden above
            if (cy + h <= contentY() + PAD) { cy += h; continue; }
            // stop once we're past the visible area
            if (cy >= contentY() + PAD + visibleH) break;
            // skip rows that don't fit fully (partial at the bottom)
            if (cy + h > contentY() + PAD + visibleH) { cy += h; continue; }

            Object row = rows.get(i);
            if (row instanceof String) {
                addModeButton(cx, cy, tw);
            } else {
                OptRow r = (OptRow) row;
                addToggle(toggleIdx++, cx, cy, tw, r.title(), r.desc(), r.get().getAsBoolean(), r.set());
            }
            cy += h;
        }
    }

    private void buildQuickChatTab() {
        int cx = contentX() + PAD;
        int cy = contentY() + PAD;
        int tw = contentW() - PAD * 2;

        ModernButton configBtn = new ModernButton(cx, cy, tw, 24,
            Component.literal("✎  Настроить бинды"),
            btn -> this.minecraft.gui.setScreen(new QuickChatScreen(this))
        );
        configBtn.setAccent(true);
        this.addRenderableWidget(configBtn);
        toggles.add(null); // placeholder for index alignment
    }

    private void buildDiscordTab() {
        BatClientConfig cfg = BatClientConfig.get();
        int cx = contentX() + PAD;
        int cy = contentY() + PAD;
        int tw = contentW() - PAD * 2;

        // Toggle вкл/выкл RPC
        addToggle(0, cx, cy, tw, "Discord Rich Presence",
            "Показывать активность в Discord",
            cfg.discordRpcEnabled,
            val -> {
                cfg.discordRpcEnabled = val;
                cfg.save();
                if (val) DiscordRPCManager.get().start();
                else     DiscordRPCManager.get().stop();
            });
        cy += 38;

        // Поле State
        addTextRow(cx, cy, tw, "State:", cfg.discordRpcState.isBlank() ? "BatMine" : cfg.discordRpcState,
            "Текст в строке State активности", newVal -> {
                cfg.discordRpcState = newVal;
                cfg.save();
                DiscordRPCManager.get().update();
            });
        cy += 30;

        // Поле Details (override)
        addTextRow(cx, cy, tw, "Details:", cfg.discordRpcDetails.isBlank() ? "(авто)" : cfg.discordRpcDetails,
            "Переопределить строку Details (пусто = авто)", newVal -> {
                cfg.discordRpcDetails = newVal.equals("(авто)") ? "" : newVal;
                cfg.save();
                DiscordRPCManager.get().update();
            });
        cy += 30;

        // Кнопка "Обновить сейчас"
        ModernButton updateBtn = new ModernButton(cx, cy, tw, 22,
            Component.literal("↺  Обновить активность"),
            btn -> DiscordRPCManager.get().update()
        );
        this.addRenderableWidget(updateBtn);
    }

    private void buildChatTab() {
        com.wairesd.batmine.batclient.client.chat.ChatManager mgr =
            com.wairesd.batmine.batclient.client.chat.ChatManager.get();
        int cx = contentX() + PAD;
        int cy = contentY() + PAD;
        int tw = contentW() - PAD * 2;

        // Включить кастомный чат
        addToggle(0, cx, cy, tw, "Кастомный чат",
            "Окна и вкладки. Открой чат для перемещения",
            mgr.enabled,
            val -> { mgr.enabled = val; mgr.save(); rebuildPanel(); });
        cy += 38;

        if (mgr.enabled) {
            // Инфо
            String info = "Окон: " + mgr.getWindows().size();
            this.addRenderableWidget(new ModernButton(cx, cy, tw, 20,
                Component.literal(info).withStyle(s -> s.withColor(C_MUTED)), b -> {}));
            cy += 26;

            // Подсказка
            this.addRenderableWidget(new ModernButton(cx, cy, tw, 18,
                Component.literal("Открой чат: тело — двигать, край — resize")
                    .withStyle(s -> s.withColor(C_MUTED)), b -> {}));
            cy += 24;
        }

        // Настройки окон/вкладок
        ModernButton settingsBtn = new ModernButton(cx, cy, tw, 24,
            Component.literal("⚙  Окна и вкладки"),
            b -> minecraft.gui.setScreen(new ChatSettingsScreen(this)));
        settingsBtn.setAccent(true);
        this.addRenderableWidget(settingsBtn);
        cy += 28;

        // Фичи чата (timestamps, пинг, копирование, анимация)
        ModernButton featuresBtn = new ModernButton(cx, cy, tw, 24,
            Component.literal("✦  Фичи чата"),
            b -> minecraft.gui.setScreen(new ChatFeaturesScreen(this)));
        this.addRenderableWidget(featuresBtn);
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

    private void addToggle(int idx, int x, int y, int w, String title, String desc,
                           boolean state, java.util.function.Consumer<Boolean> onChange) {
        ModernToggle t = new ModernToggle(x, y, w, title, desc, state, onChange, idx);
        toggles.add(t);
        this.addRenderableWidget(t);
    }

    private void addModeButton(int x, int y, int w) {
        BatClientConfig cfg = BatClientConfig.get();
        String modeLabel = switch (cfg.hologramOcclusionMode) {
            case "LINE"  -> "Построчно";
            case "WHOLE" -> "Целиком";
            default      -> "Попиксельно";
        };
        ModernButton btn = new ModernButton(x, y, w, 24,
            Component.literal("Режим: ").append(
                Component.literal(modeLabel).withStyle(s -> s.withColor(C_ACCENT).withBold(true))),
            b -> {
                cfg.hologramOcclusionMode = switch (cfg.hologramOcclusionMode) {
                    case "LINE"  -> "WHOLE";
                    case "WHOLE" -> "PIXEL";
                    default      -> "LINE";
                };
                cfg.save();
                rebuildPanel();
            }
        );
        this.addRenderableWidget(btn);
    }

    // ── Render ────────────────────────────────────────────────────────────────
    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        this.extractMenuBackground(ctx);

        int x = px(), y = py();

        // Outer glow
        fillGradientV(ctx, x - 2, y - 2, x + W + 2, y + 4, 0x00000000, 0x22000000);
        fillGradientV(ctx, x - 2, y + H - 4, x + W + 2, y + H + 2, 0x22000000, 0x00000000);

        // Main panel
        drawRoundRect(ctx, x, y, W, H, C_PANEL, C_BORDER);

        // Header gradient
        fillGradientV(ctx, x + 1, y + 1, x + W - 1, y + HEADER_H, 0xFF1A1A1F, C_PANEL);

        // Accent top stripe + glow
        ctx.fill(x + 1, y + 1, x + W - 1, y + 3, C_ACCENT);
        fillGradientV(ctx, x + 1, y + 3, x + W - 1, y + 12, C_ACCENT_DIM, 0x00000000);

        // Header text
        ctx.text(font,
            Component.literal("⚡ BatClient").withStyle(s -> s.withColor(C_ACCENT).withBold(true)),
            x + PAD + 2, y + 10, C_TEXT);
        ctx.text(font,
            Component.literal("Клиент от BatMine").withStyle(s -> s.withColor(C_MUTED)),
            x + PAD + 2, y + 23, C_MUTED);
        drawBadge(ctx, x + W - 58, y + 13, "v1.0");

        // Sidebar
        ctx.fill(x + 1, y + HEADER_H, x + SIDEBAR_W, y + H - FOOTER_H, C_SIDEBAR);
        ctx.fill(x + SIDEBAR_W, y + HEADER_H, x + SIDEBAR_W + 1, y + H - FOOTER_H, C_BORDER);

        // Sidebar label
        ctx.text(font,
            Component.literal("РАЗДЕЛЫ").withStyle(s -> s.withColor(C_MUTED2)),
            x + PAD, y + HEADER_H + 4, C_MUTED);

        // Content area dividers
        ctx.fill(x + 1, y + HEADER_H, x + W - 1, y + HEADER_H + 1, C_BORDER);
        ctx.fill(x + 1, y + H - FOOTER_H, x + W - 1, y + H - FOOTER_H + 1, C_BORDER);

        // Footer gradient
        fillGradientV(ctx, x + 1, y + H - FOOTER_H + 1, x + W - 1, y + H - 1, C_PANEL, 0xFF111113);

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

        super.extractRenderState(ctx, mouseX, mouseY, delta);
    }

    private void renderDiscordStatus(GuiGraphicsExtractor ctx, int x, int y) {
        BatClientConfig cfg = BatClientConfig.get();
        boolean enabled   = cfg.discordRpcEnabled;
        boolean connected = enabled && DiscordRPCManager.get().isConnected();

        // dot color
        int dotColor = !enabled   ? C_MUTED2
                     : connected  ? C_ON
                     : 0xFFEAB308; // yellow = ожидание

        String statusText = !enabled   ? "Выкл"
                          : connected  ? "Online"
                          : "Ждём...";

        int dotY = y + H - FOOTER_H - 18;
        int dotX = x + 12;

        // dot (3×3)
        ctx.fill(dotX, dotY, dotX + 5, dotY + 5, dotColor);
        // label
        ctx.text(font,
            Component.literal(statusText).withStyle(s -> s.withColor(dotColor)),
            dotX + 8, dotY - 1, dotColor);
    }

    private void renderOptScrollbar(GuiGraphicsExtractor ctx) {
        // Recalculate totalH the same way buildOptimizationTab does
        BatClientConfig cfg = BatClientConfig.get();
        int tw = contentW() - PAD * 2;
        int totalH = ModernToggle.computeHeight(font, "Скрывает голограммы за блоками", tw)  // голограммы
                   + (cfg.hologramOcclusion ? 38 : 0)                                         // mode btn
                   + ModernToggle.computeHeight(font, "Не создаёт частицы за блоками", tw)
                   + ModernToggle.computeHeight(font, "Фильтрует дублирующиеся entity-пакеты", tw)
                   + ModernToggle.computeHeight(font, "Переиспользует замеры текста", tw)
                   + ModernToggle.computeHeight(font, "Не рендерит тело невидимых ArmorStand", tw)
                   + ModernToggle.computeHeight(font, "Пока держишь объект, колесо двигает его, а слот не меняется", tw)
                   + ModernToggle.computeHeight(font, "Рисует луч физгана модом вместо частиц сервера", tw)
                   + ModernToggle.computeHeight(font, "Руки вперёд, как с арбалетом. Выкл: пушка у тела, луч из её ствола", tw);

        int visibleH = contentH() - PAD * 2;
        if (totalH <= visibleH) return;

        int barAreaH = visibleH;
        int barH     = Math.max(16, barAreaH * visibleH / totalH);
        int maxScroll = totalH - visibleH;
        int barOff   = maxScroll == 0 ? 0 : (barAreaH - barH) * optScroll / maxScroll;

        int barX = contentX() + contentW() - 5;
        int barY = contentY() + PAD;

        ctx.fill(barX, barY, barX + 3, barY + barAreaH, C_MUTED2);
        ctx.fill(barX, barY + barOff, barX + 3, barY + barOff + barH, C_MUTED);
    }

    private void renderQuickChatPreview(GuiGraphicsExtractor ctx, int mouseX, int mouseY) {
        BatClientConfig cfg = BatClientConfig.get();
        int cx = contentX();
        int cy = contentY();
        int listY = cy + PAD + 30;
        int maxRows = (contentH() - PAD * 2 - 30) / ROW_H;

        int total  = totalBinds();
        int len    = Math.min(cfg.quickChatCommands.length, cfg.quickChatKeys.length);

        // Section label
        ctx.text(font,
            Component.literal("Назначенные бинды").withStyle(s -> s.withColor(C_MUTED)),
            cx + PAD, listY - 14, C_MUTED);

        // Separator
        ctx.fill(cx + PAD, listY - 3, cx + contentW() - PAD, listY - 2, C_DIVIDER);

        previewScroll = Mth.clamp(previewScroll, 0, Math.max(0, total - maxRows));

        int shown = 0, skipped = 0;
        for (int i = 0; i < len && shown < maxRows; i++) {
            String cmd = cfg.quickChatCommands[i];
            int    key = cfg.quickChatKeys[i];
            if (cmd == null || cmd.isBlank()) continue;
            if (skipped++ < previewScroll) continue;

            int rowY = listY + shown * ROW_H;
            boolean hover = mouseX >= cx + PAD && mouseX <= cx + contentW() - PAD
                         && mouseY >= rowY && mouseY < rowY + ROW_H;
            if (hover) ctx.fill(cx + PAD, rowY, cx + contentW() - PAD, rowY + ROW_H, C_ROW_HOVER);

            String keyName = getKeyName(key);
            // key badge
            int kbW = font.width(keyName) + 6;
            ctx.fill(cx + PAD, rowY + 2, cx + PAD + kbW, rowY + ROW_H - 1, C_MUTED2);
            ctx.text(font,
                Component.literal(keyName).withStyle(s -> s.withColor(C_ACCENT)),
                cx + PAD + 3, rowY + 3, C_TEXT);
            ctx.text(font,
                Component.literal(cmd).withStyle(s -> s.withColor(hover ? C_TEXT : 0xBBBBBB)),
                cx + PAD + kbW + 5, rowY + 3, C_TEXT);
            shown++;
        }

        if (total == 0) {
            ctx.text(font,
                Component.literal("Нет назначенных слотов").withStyle(s -> s.withColor(C_MUTED).withItalic(true)),
                cx + PAD, listY + 4, C_MUTED);
        }

        // Scrollbar
        if (total > maxRows) {
            int barX    = cx + contentW() - PAD;
            int areaH   = maxRows * ROW_H;
            int barH    = Math.max(14, areaH * maxRows / total);
            int barOff  = (areaH - barH) * previewScroll / Math.max(1, total - maxRows);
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
            previewScroll = Mth.clamp(
                previewScroll - (int) Math.signum(vAmt), 0, Math.max(0, total - maxRows));
            return true;
        }
        if (activeTab == Tab.OPTIMIZATION) {
            int visibleH = contentH() - PAD * 2;
            // scroll by one average row (~20px per wheel click)
            optScroll = Mth.clamp(optScroll - (int)(Math.signum(vAmt) * 20), 0, Math.max(0, 9999));
            rebuildPanel();
            return true;
        }
        return super.mouseScrolled(mx, my, hAmt, vAmt);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────
    private int totalBinds() {
        BatClientConfig cfg = BatClientConfig.get();
        int len = Math.min(cfg.quickChatCommands.length, cfg.quickChatKeys.length);
        int n = 0;
        for (int i = 0; i < len; i++)
            if (cfg.quickChatCommands[i] != null && !cfg.quickChatCommands[i].isBlank()) n++;
        return n;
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
            super(x, y, w, h, Component.literal(tab.label));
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

            int textColor = active ? C_ACCENT : (hover ? C_TEXT : C_MUTED);
            int iconColor = active ? C_ACCENT : (hover ? 0xDDDDDD : C_MUTED);

            // icon
            ctx.text(BatClientScreen.this.font,
                Component.literal(tab.icon).withStyle(s -> s.withColor(iconColor)),
                getX() + 10, getY() + (getHeight() - 8) / 2, textColor);

            // label
            ctx.text(BatClientScreen.this.font,
                Component.literal(tab.label).withStyle(s -> s.withColor(textColor).withBold(active)),
                getX() + 24, getY() + (getHeight() - 8) / 2, textColor);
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
    private static class ModernButton extends AbstractWidget {
        private final java.util.function.Consumer<ModernButton> action;
        private boolean accent = false;

        ModernButton(int x, int y, int w, int h, Component msg, java.util.function.Consumer<ModernButton> action) {
            super(x, y, w, h, msg);
            this.action = action;
        }

        void setAccent(boolean a) { this.accent = a; }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
            boolean hover = isHovered();

            int bg     = accent ? (hover ? 0xFF991B1B : 0xFF7F1D1D) : (hover ? 0xFF252528 : 0xFF1C1C1F);
            int border = accent ? (hover ? C_ACCENT : 0xFFBF3030) : (hover ? C_BORDER_LIGHT : C_BORDER);

            drawRoundRect(ctx, getX(), getY(), getWidth(), getHeight(), bg, border);

            if (hover && accent) {
                fillGradientV(ctx, getX() + 1, getY() + 1, getX() + getWidth() - 1, getY() + getHeight() / 2,
                    0x15FFFFFF, 0x00000000);
            }

            int textColor = accent ? (hover ? C_TEXT : 0xFFEE8888) : (hover ? C_TEXT : 0xFFCCCCCC);
            ctx.centeredText(
                net.minecraft.client.Minecraft.getInstance().font,
                getMessage(), getX() + getWidth() / 2, getY() + (getHeight() - 8) / 2, textColor);
        }

        @Override
        public void onClick(net.minecraft.client.input.MouseButtonEvent click, boolean bl) { action.accept(this); }

        @Override protected void updateWidgetNarration(net.minecraft.client.gui.narration.NarrationElementOutput b) {}
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Inner widget: ModernToggle  (iOS-style switch row, dynamic height)
    // ═════════════════════════════════════════════════════════════════════════
    private class ModernToggle extends AbstractWidget {
        private final String title;
        private final String desc;
        private boolean state;
        private final java.util.function.Consumer<Boolean> onChange;
        private final int idx;
        private float anim; // 0=off, 1=on

        static final int SWITCH_W = 30;
        static final int SWITCH_H = 14;
        /** Gap between the text block and the switch. */
        private static final int SWITCH_GAP = 8;
        /** Horizontal padding inside the row on both sides. */
        private static final int INNER_PAD  = 8;

        ModernToggle(int x, int y, int w,
                     String title, String desc,
                     boolean state,
                     java.util.function.Consumer<Boolean> onChange,
                     int idx) {
            super(x, y, w, computeHeight(BatClientScreen.this.font, desc, w), Component.literal(title));
            this.title    = title;
            this.desc     = desc;
            this.state    = state;
            this.onChange = onChange;
            this.idx      = idx;
            this.anim     = state ? 1f : 0f;
        }

        /**
         * Compute row height based on how many lines the description wraps to.
         * Title: 8px top + 9px text = one line.
         * Desc:  each wrapped line is font.lineHeight (9px) tall, with 2px gap above first.
         * Bottom padding: 7px.
         */
        static int computeHeight(net.minecraft.client.gui.Font font, String desc, int rowW) {
            int textW = rowW - SWITCH_W - SWITCH_GAP - INNER_PAD * 2;
            int titleH = 8 + font.lineHeight; // top-pad + title
            if (desc == null || desc.isBlank()) {
                return titleH + 7;
            }
            // font.wordWrapHeight gives exact pixel height for wrapped text
            int descH = font.wordWrapHeight(net.minecraft.network.chat.Component.literal(desc), textW);
            return titleH + 2 + descH + 7;
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
            boolean hover = isHovered();

            // Animate toggle knob
            float target = state ? 1f : 0f;
            anim = anim + (target - anim) * Math.min(1f, delta * 0.4f);

            // Row hover background
            if (hover) {
                drawRoundRect(ctx, getX(), getY(), getWidth(), getHeight(), C_ROW_HOVER, 0x22FFFFFF);
            }

            // Text block width (leaves room for switch + gap)
            int textW = getWidth() - SWITCH_W - SWITCH_GAP - INNER_PAD * 2;

            // Title
            int titleColor = hover ? C_TEXT : 0xFFDDDDDD;
            ctx.text(
                BatClientScreen.this.font,
                Component.literal(title).withStyle(s -> s.withColor(titleColor)),
                getX() + INNER_PAD, getY() + 8, titleColor);

            // Description — wrapped across as many lines as needed
            if (desc != null && !desc.isBlank()) {
                int dy = getY() + 8 + BatClientScreen.this.font.lineHeight + 2;
                java.util.List<net.minecraft.util.FormattedCharSequence> lines =
                    BatClientScreen.this.font.split(
                        net.minecraft.network.chat.Component.literal(desc), textW);
                for (net.minecraft.util.FormattedCharSequence line : lines) {
                    ctx.text(BatClientScreen.this.font, line, getX() + INNER_PAD, dy, C_MUTED);
                    dy += BatClientScreen.this.font.lineHeight;
                }
            }

            // Switch — centred vertically in the row, right-aligned
            int sw  = SWITCH_W;
            int sh  = SWITCH_H;
            int sx  = getX() + getWidth() - sw - INNER_PAD;
            int sy  = getY() + (getHeight() - sh) / 2;

            // track color: interpolate off→on
            int trackColor = lerpColor(C_OFF, state ? C_ON : C_OFF, anim);
            drawRoundRect(ctx, sx, sy, sw, sh, trackColor, lerpColor(C_MUTED2, state ? C_ON : C_MUTED2, anim));

            // inner glow when ON
            if (state) {
                int glowAlpha = (int)(0x18 * anim);
                ctx.fill(sx + 1, sy + 1, sx + sw - 1, sy + sh / 2, (glowAlpha << 24) | 0x22C55E);
            }

            // knob
            int knobSize   = sh - 4;
            int knobTravel = sw - knobSize - 5;
            int kx = sx + 3 + (int)(knobTravel * anim);
            int ky = sy + (sh - knobSize) / 2;
            int knobColor = lerpColor(0xFFAAAAAA, 0xFFFFFFFF, anim);
            ctx.fill(kx, ky, kx + knobSize, ky + knobSize, knobColor);
            // knob shadow
            ctx.fill(kx + 1, ky + knobSize, kx + knobSize + 1, ky + knobSize + 1, 0x44000000);
        }

        @Override
        public void onClick(net.minecraft.client.input.MouseButtonEvent click, boolean bl) {
            state = !state;
            onChange.accept(state);
        }

        @Override protected void updateWidgetNarration(net.minecraft.client.gui.narration.NarrationElementOutput b) {}
    }

    // ── Color lerp ────────────────────────────────────────────────────────────
    private static int lerpColor(int c1, int c2, float t) {
        t = Mth.clamp(t, 0f, 1f);
        int a1 = (c1 >> 24) & 0xFF, r1 = (c1 >> 16) & 0xFF, g1 = (c1 >> 8) & 0xFF, b1 = c1 & 0xFF;
        int a2 = (c2 >> 24) & 0xFF, r2 = (c2 >> 16) & 0xFF, g2 = (c2 >> 8) & 0xFF, b2 = c2 & 0xFF;
        int a = (int)(a1 + (a2 - a1) * t);
        int r = (int)(r1 + (r2 - r1) * t);
        int g = (int)(g1 + (g2 - g1) * t);
        int b = (int)(b1 + (b2 - b1) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
