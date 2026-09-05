package com.wairesd.batmine.batclient.client.gui;

import com.wairesd.batmine.batclient.client.chat.ChatTab;
import com.wairesd.batmine.batclient.client.chat.ChatTabManager;
import com.wairesd.batmine.batclient.client.gui.RenderUtil;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

import java.util.List;

/**
 * Экран настройки системы чат-вкладок.
 *
 * Layout:
 * ┌─────────────────────────────────────────────┐
 * │  ⚡ Чат-вкладки                   [v1.0]    │  ← header
 * ├──────────────┬──────────────────────────────┤
 * │  [список     │  Настройки выбранной вкладки  │
 * │   вкладок]   │  Название: [_________]       │
 * │              │  Фильтры:                    │
 * │  [+ Добавить]│  [фильтр 1] [×]              │
 * │              │  [фильтр 2] [×]              │
 * │              │  [+ Добавить фильтр]         │
 * │              │  [✓] Использовать regex      │
 * │              │  [✓] Принимать все (showAll) │
 * ├──────────────┴──────────────────────────────┤
 * │  Режим: [Вкладки над чатом ▼]  [Включить]  │  ← footer
 * └─────────────────────────────────────────────┘
 */
public class ChatTabSettingsScreen extends Screen {

    // ── Layout ────────────────────────────────────────────────────────────────
    private static final int W         = 460;
    private static final int H         = 300;
    private static final int HEADER_H  = 36;
    private static final int FOOTER_H  = 36;
    private static final int LIST_W    = 120;
    private static final int PAD       = 10;
    private static final int ROW_H     = 20;

    // ── Palette ───────────────────────────────────────────────────────────────
    private static final int C_PANEL       = 0xFF141416;
    private static final int C_SIDEBAR     = 0xFF0F0F11;
    private static final int C_BORDER      = 0xFF2A2A2E;
    private static final int C_ACCENT      = 0xFFEF4444;
    private static final int C_ACCENT_DIM  = 0x33EF4444;
    private static final int C_TEXT        = 0xFFF2F2F2;
    private static final int C_MUTED       = 0xFF777780;
    private static final int C_MUTED2      = 0xFF444448;
    private static final int C_ROW_ACTIVE  = 0xFF1C1416;
    private static final int C_ROW_HOVER   = 0x0FFFFFFF;
    private static final int C_ON          = 0xFF22C55E;

    // ── State ─────────────────────────────────────────────────────────────────
    private final Screen parent;
    private int selectedTab   = 0;
    private int filterScroll  = 0;
    private int tabListScroll = 0;

    // Editing state
    private TextFieldWidget nameField;
    private TextFieldWidget newFilterField;

    // Hover
    private int hoveredTabRow    = -1;
    private int hoveredFilterRow = -1;

    public ChatTabSettingsScreen(Screen parent) {
        super(Text.literal("Чат-вкладки"));
        this.parent = parent;
    }

    // ── Geometry ──────────────────────────────────────────────────────────────
    private int px() { return width  / 2 - W / 2; }
    private int py() { return height / 2 - H / 2; }
    private int detailX() { return px() + LIST_W; }
    private int detailW() { return W - LIST_W; }
    private int contentY() { return py() + HEADER_H; }
    private int contentH() { return H - HEADER_H - FOOTER_H; }

    // ── Init ──────────────────────────────────────────────────────────────────
    @Override
    protected void init() {
        rebuildWidgets();
    }

    private void rebuildWidgets() {
        this.clearChildren();
        ChatTabManager mgr = ChatTabManager.get();
        List<ChatTab>  tabs = mgr.getTabs();

        int dx = detailX() + PAD;
        int dy = contentY() + PAD;
        int dw = detailW() - PAD * 2;

        // ── Name field ───────────────────────────────────────────────────────
        nameField = new TextFieldWidget(textRenderer, dx, dy + 12, dw, 18,
            Text.literal("Название"));
        nameField.setMaxLength(32);
        if (!tabs.isEmpty() && selectedTab < tabs.size()) {
            nameField.setText(tabs.get(selectedTab).name);
        }
        nameField.setChangedListener(val -> {
            if (!tabs.isEmpty() && selectedTab < tabs.size()) {
                tabs.get(selectedTab).name = val;
                mgr.save();
            }
        });
        this.addDrawableChild(nameField);

        // ── New filter input ──────────────────────────────────────────────────
        int filterAreaY = dy + 80;
        int maxFilters  = (contentH() - 90) / ROW_H;
        int addFilterY  = filterAreaY + Math.min(maxFilters,
            (!tabs.isEmpty() && selectedTab < tabs.size()
                ? tabs.get(selectedTab).filters.size() : 0)) * ROW_H + 4;

        newFilterField = new TextFieldWidget(textRenderer,
            dx, addFilterY, dw - 44, 16, Text.literal("Новый фильтр"));
        newFilterField.setMaxLength(64);
        this.addDrawableChild(newFilterField);

        // Кнопка + добавить фильтр
        this.addDrawableChild(makeBtn(dx + dw - 42, addFilterY, 42, 16,
            Text.literal("+ Добавить"), b -> {
                String val = newFilterField.getText().trim();
                if (!val.isBlank() && !tabs.isEmpty() && selectedTab < tabs.size()) {
                    tabs.get(selectedTab).filters.add(val);
                    mgr.save();
                    newFilterField.setText("");
                    rebuildWidgets();
                }
            }));

        // ── Footer buttons ────────────────────────────────────────────────────
        int fy = py() + H - FOOTER_H + (FOOTER_H - 20) / 2;

        // Режим: вкладки / плавающие
        this.addDrawableChild(makeBtn(px() + PAD, fy, 150, 20,
            Text.literal("Режим: " + (mgr.floatingMode ? "Плавающие окна" : "Вкладки над чатом")),
            b -> { mgr.floatingMode = !mgr.floatingMode; mgr.save(); rebuildWidgets(); }));

        // Включить / выключить
        this.addDrawableChild(makeBtn(px() + PAD + 158, fy, 100, 20,
            Text.literal(mgr.enabled ? "✓ Включено" : "○ Выключено")
                .styled(s -> s.withColor(mgr.enabled ? C_ON : C_MUTED)),
            b -> { mgr.enabled = !mgr.enabled; mgr.save(); rebuildWidgets(); }));

        // + Новая вкладка
        this.addDrawableChild(makeBtn(px() + LIST_W / 2 - 44,
            py() + H - FOOTER_H - 26, 88, 18,
            Text.literal("+ Вкладка"), b -> {
                mgr.addTab("Новая", false);
                selectedTab = mgr.getTabs().size() - 1;
                rebuildWidgets();
            }));

        // Закрыть
        this.addDrawableChild(makeBtn(px() + W - 94, fy, 84, 20,
            Text.literal("Закрыть"), b -> client.setScreen(parent)));
    }

    // ── Render ────────────────────────────────────────────────────────────────
    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        this.renderDarkening(ctx);

        int x = px(), y = py();
        ChatTabManager mgr  = ChatTabManager.get();
        List<ChatTab>  tabs = mgr.getTabs();

        // Main panel
        RenderUtil.drawRoundRect(ctx, x, y, W, H, C_PANEL, C_BORDER);

        // Accent stripe
        ctx.fill(x + 1, y + 1, x + W - 1, y + 3, C_ACCENT);
        RenderUtil.fillGradientV(ctx, x + 1, y + 3, x + W - 1, y + HEADER_H,
            C_ACCENT_DIM, 0x00000000);

        // Header
        ctx.drawTextWithShadow(textRenderer,
            Text.literal("⚡ Чат-вкладки").styled(s -> s.withColor(C_ACCENT).withBold(true)),
            x + PAD + 2, y + 8, C_TEXT);
        ctx.drawTextWithShadow(textRenderer,
            Text.literal("Настройка фильтров и режима отображения").styled(s -> s.withColor(C_MUTED)),
            x + PAD + 2, y + 20, C_MUTED);

        // Dividers
        ctx.fill(x + 1,       y + HEADER_H,           x + W - 1,  y + HEADER_H + 1,        C_BORDER);
        ctx.fill(x + LIST_W,  y + HEADER_H,            x + LIST_W + 1, y + H - FOOTER_H,    C_BORDER);
        ctx.fill(x + 1,       y + H - FOOTER_H,        x + W - 1,  y + H - FOOTER_H + 1,   C_BORDER);

        // Sidebar background
        ctx.fill(x + 1, y + HEADER_H + 1, x + LIST_W, y + H - FOOTER_H, C_SIDEBAR);

        // ── Tab list ─────────────────────────────────────────────────────────
        int listY = y + HEADER_H + 4;
        int maxVisible = (contentH() - 30) / ROW_H;
        tabListScroll = MathHelper.clamp(tabListScroll, 0,
            Math.max(0, tabs.size() - maxVisible));

        hoveredTabRow = -1;
        for (int i = tabListScroll; i < Math.min(tabs.size(), tabListScroll + maxVisible); i++) {
            ChatTab tab = tabs.get(i);
            int rowY = listY + (i - tabListScroll) * ROW_H;
            boolean active = selectedTab == i;
            boolean hover  = mouseX >= x + 2 && mouseX < x + LIST_W - 2
                          && mouseY >= rowY   && mouseY < rowY + ROW_H;
            if (hover) hoveredTabRow = i;

            if (active) {
                ctx.fill(x + 2, rowY, x + LIST_W - 2, rowY + ROW_H, C_ROW_ACTIVE);
                ctx.fill(x + 2, rowY, x + 4, rowY + ROW_H, C_ACCENT);
            } else if (hover) {
                ctx.fill(x + 2, rowY, x + LIST_W - 2, rowY + ROW_H, C_ROW_HOVER);
            }

            // showAll badge
            String prefix = tab.showAll ? "◉ " : "◎ ";
            int nameColor = active ? C_ACCENT : (hover ? C_TEXT : C_MUTED);
            ctx.drawTextWithShadow(textRenderer,
                Text.literal(prefix + tab.name).styled(s -> s.withColor(nameColor)),
                x + 8, rowY + (ROW_H - 7) / 2, nameColor);

            // Delete button [×] for non-first tabs
            if (i > 0 || tabs.size() > 1) {
                int delX = x + LIST_W - 14;
                boolean delHover = mouseX >= delX && mouseX < delX + 10
                                && mouseY >= rowY  && mouseY < rowY + ROW_H;
                ctx.drawTextWithShadow(textRenderer,
                    Text.literal("×").styled(s -> s.withColor(delHover ? C_ACCENT : C_MUTED2)),
                    delX, rowY + (ROW_H - 7) / 2, C_TEXT);
            }
        }

        // ── Detail panel ─────────────────────────────────────────────────────
        if (tabs.isEmpty()) {
            ctx.drawCenteredTextWithShadow(textRenderer,
                Text.literal("Нет вкладок — создайте первую").styled(s -> s.withColor(C_MUTED)),
                detailX() + detailW() / 2, contentY() + contentH() / 2, C_MUTED);
        } else {
            ChatTab tab = tabs.get(Math.min(selectedTab, tabs.size() - 1));
            int dx = detailX() + PAD;
            int dy = contentY() + PAD;
            int dw = detailW() - PAD * 2;

            // Name label
            ctx.drawTextWithShadow(textRenderer,
                Text.literal("Название").styled(s -> s.withColor(C_MUTED)),
                dx, dy, C_MUTED);
            // nameField рендерится через super.render

            // ShowAll toggle
            int saY = dy + 34;
            boolean saHover = mouseX >= dx && mouseX < dx + dw
                           && mouseY >= saY && mouseY < saY + 12;
            int saColor = tab.showAll ? C_ON : C_MUTED;
            ctx.drawTextWithShadow(textRenderer,
                Text.literal((tab.showAll ? "☑" : "☐") + " Принимать все сообщения")
                    .styled(s -> s.withColor(saColor)),
                dx, saY, saColor);

            // UseRegex toggle
            int reY = dy + 50;
            boolean reHover = mouseX >= dx && mouseX < dx + dw
                           && mouseY >= reY && mouseY < reY + 12;
            int reColor = tab.useRegex ? C_ON : C_MUTED;
            ctx.drawTextWithShadow(textRenderer,
                Text.literal((tab.useRegex ? "☑" : "☐") + " Фильтры как Regex")
                    .styled(s -> s.withColor(reColor)),
                dx, reY, reColor);

            // Filters label
            int filtersLabelY = dy + 66;
            ctx.drawTextWithShadow(textRenderer,
                Text.literal("Фильтры (" + tab.filters.size() + ")").styled(s -> s.withColor(C_MUTED)),
                dx, filtersLabelY, C_MUTED);
            ctx.fill(dx, filtersLabelY + 9, dx + dw, filtersLabelY + 10, C_MUTED2);

            // Filter list
            int filterAreaY = filtersLabelY + 12;
            int maxF = (contentH() - 90) / ROW_H;
            filterScroll = MathHelper.clamp(filterScroll, 0,
                Math.max(0, tab.filters.size() - maxF));

            hoveredFilterRow = -1;
            for (int i = filterScroll; i < Math.min(tab.filters.size(), filterScroll + maxF); i++) {
                String f    = tab.filters.get(i);
                int    rowY = filterAreaY + (i - filterScroll) * ROW_H;
                boolean fHover = mouseX >= dx && mouseX < dx + dw
                              && mouseY >= rowY && mouseY < rowY + ROW_H;
                if (fHover) hoveredFilterRow = i;

                if (fHover) ctx.fill(dx, rowY, dx + dw, rowY + ROW_H, C_ROW_HOVER);

                // filter text
                String display = f.length() > 28 ? f.substring(0, 25) + "…" : f;
                ctx.drawTextWithShadow(textRenderer,
                    Text.literal("▸ " + display).styled(s -> s.withColor(C_TEXT)),
                    dx + 2, rowY + (ROW_H - 7) / 2, C_TEXT);

                // delete [×]
                int fdx = dx + dw - 12;
                boolean fdHover = mouseX >= fdx && mouseX < fdx + 10
                               && mouseY >= rowY && mouseY < rowY + ROW_H;
                ctx.drawTextWithShadow(textRenderer,
                    Text.literal("×").styled(s -> s.withColor(fdHover ? C_ACCENT : C_MUTED2)),
                    fdx, rowY + (ROW_H - 7) / 2, C_TEXT);
            }
        }

        super.render(ctx, mouseX, mouseY, delta);
    }

    // ── Mouse ─────────────────────────────────────────────────────────────────
    @Override
    public boolean mouseClicked(net.minecraft.client.gui.Click click, boolean bl) {
        double mx = click.x(), my = click.y();
        int x = px(), y = py();
        ChatTabManager mgr  = ChatTabManager.get();
        List<ChatTab>  tabs = mgr.getTabs();

        // Tab list clicks
        int listY   = y + HEADER_H + 4;
        int maxVis  = (contentH() - 30) / ROW_H;
        for (int i = tabListScroll; i < Math.min(tabs.size(), tabListScroll + maxVis); i++) {
            int rowY = listY + (i - tabListScroll) * ROW_H;
            if (mx < x + 2 || mx >= x + LIST_W - 2) continue;
            if (my < rowY   || my >= rowY + ROW_H)  continue;

            // Delete button
            int delX = x + LIST_W - 14;
            if (mx >= delX && mx < delX + 10) {
                mgr.removeTab(tabs.get(i));
                selectedTab = Math.min(selectedTab, Math.max(0, mgr.getTabs().size() - 1));
                rebuildWidgets();
                return true;
            }

            // Select tab
            selectedTab = i;
            rebuildWidgets();
            return true;
        }

        // Detail: showAll toggle
        if (!tabs.isEmpty() && selectedTab < tabs.size()) {
            ChatTab tab = tabs.get(selectedTab);
            int dx = detailX() + PAD, dy = contentY() + PAD;
            int saY = dy + 34;
            if (mx >= dx && mx < dx + detailW() - PAD * 2 && my >= saY && my < saY + 12) {
                tab.showAll = !tab.showAll;
                mgr.save();
                return true;
            }
            int reY = dy + 50;
            if (mx >= dx && mx < dx + detailW() - PAD * 2 && my >= reY && my < reY + 12) {
                tab.useRegex = !tab.useRegex;
                mgr.save();
                return true;
            }

            // Filter delete
            int filtersLabelY = dy + 66;
            int filterAreaY   = filtersLabelY + 12;
            int maxF   = (contentH() - 90) / ROW_H;
            int dw     = detailW() - PAD * 2;
            for (int i = filterScroll; i < Math.min(tab.filters.size(), filterScroll + maxF); i++) {
                int rowY = filterAreaY + (i - filterScroll) * ROW_H;
                int fdx  = dx + dw - 12;
                if (mx >= fdx && mx < fdx + 10 && my >= rowY && my < rowY + ROW_H) {
                    tab.filters.remove(i);
                    mgr.save();
                    rebuildWidgets();
                    return true;
                }
            }
        }

        return super.mouseClicked(click, bl);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double hAmt, double vAmt) {
        int x = px(), y = py();
        ChatTabManager mgr = ChatTabManager.get();
        // Scroll tab list
        if (mx >= x && mx < x + LIST_W && my >= y + HEADER_H && my < y + H - FOOTER_H) {
            tabListScroll = MathHelper.clamp(
                tabListScroll - (int) Math.signum(vAmt),
                0, Math.max(0, mgr.getTabs().size() - (contentH() - 30) / ROW_H));
            return true;
        }
        // Scroll filter list
        if (mx >= detailX() && my >= y + HEADER_H && my < y + H - FOOTER_H
                && !mgr.getTabs().isEmpty() && selectedTab < mgr.getTabs().size()) {
            int maxF = (contentH() - 90) / ROW_H;
            filterScroll = MathHelper.clamp(
                filterScroll - (int) Math.signum(vAmt),
                0, Math.max(0, mgr.getTabs().get(selectedTab).filters.size() - maxF));
            return true;
        }
        return super.mouseScrolled(mx, my, hAmt, vAmt);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────
    private net.minecraft.client.gui.widget.ButtonWidget makeBtn(
            int x, int y, int w, int h, Text label,
            java.util.function.Consumer<net.minecraft.client.gui.widget.ButtonWidget> action) {
        return net.minecraft.client.gui.widget.ButtonWidget
            .builder(label, action::accept)
            .dimensions(x, y, w, h)
            .build();
    }

    @Override public boolean shouldPause() { return true; }
}
