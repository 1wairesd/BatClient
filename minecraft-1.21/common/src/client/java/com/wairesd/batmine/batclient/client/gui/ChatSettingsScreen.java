package com.wairesd.batmine.batclient.client.gui;

import com.wairesd.batmine.batclient.client.chat.ChatManager;
import com.wairesd.batmine.batclient.core.chat.ChatTab;
import com.wairesd.batmine.batclient.core.chat.ChatWindow;
import com.wairesd.batmine.batclient.core.ui.HitTest;
import com.wairesd.batmine.batclient.core.ui.ListSelection;
import com.wairesd.batmine.batclient.core.ui.PanelLayout;
import com.wairesd.batmine.batclient.core.ui.UiTheme;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

import java.util.List;

/**
 * Экран управления чат-окнами и вкладками.
 *
 * Layout:
 *  ┌──────────────────────────────────────────────┐
 *  │  ⚡ Чат — окна и вкладки                       │
 *  ├───────────────┬──────────────────────────────┤
 *  │  ОКНА         │  ВКЛАДКИ окна                  │
 *  │  [окно 1]     │  [вкладка] ...                │
 *  │  [окно 2]     │  фильтры выбранной вкладки    │
 *  │  [+ окно]     │  [+ вкладка] [+ фильтр]       │
 *  └───────────────┴──────────────────────────────┘
 */
public class ChatSettingsScreen extends Screen {

    private static final int W = 470, H = 300;
    private static final int HEADER_H = 34, FOOTER_H = 32;
    private static final int LIST_W = 130, PAD = 10, ROW_H = 18;

    // Значения живут в UiTheme (общее для 1.21.11 и 26.x), здесь только короткие имена.
    private static final int C_PANEL   = UiTheme.PANEL;
    private static final int C_SIDE    = UiTheme.SIDEBAR;
    private static final int C_BORDER  = UiTheme.BORDER;
    private static final int C_ACCENT  = UiTheme.ACCENT;
    private static final int C_ACC_DIM = UiTheme.ACCENT_DIM;
    private static final int C_TEXT    = UiTheme.TEXT;
    private static final int C_MUTED   = UiTheme.MUTED;
    private static final int C_MUTED2  = UiTheme.MUTED2;
    private static final int C_ACTIVE  = UiTheme.NAV_ACTIVE;
    private static final int C_HOVER   = UiTheme.LIST_HOVER;

    private final Screen parent;
    private int selWindow = 0;
    private int selTab    = 0;

    public ChatSettingsScreen(Screen parent) {
        super(Text.literal("Чат — окна и вкладки"));
        this.parent = parent;
    }

    /** Макет считается в {@link PanelLayout}; левая колонка списка = её ширина. */
    private PanelLayout layout;

    private PanelLayout layout() {
        PanelLayout l = layout;
        if (l == null || l.screenW() != width || l.screenH() != height) {
            l = new PanelLayout(width, height, W, H, HEADER_H, FOOTER_H, PAD, LIST_W);
            layout = l;
        }
        return l;
    }

    private int px() { return layout().x(); }
    private int py() { return layout().y(); }
    private int detX() { return layout().contentX(); }
    private int detW() { return layout().contentW(); }
    private int cY()   { return layout().contentY(); }
    private int cH()   { return layout().contentH(); }

    /** Верх первой строки списка окон: на 16px ниже разделителя шапки. */
    private int listTop() { return layout().headerBottom() + 16; }

    @Override
    protected void init() { rebuild(); }

    private ChatWindow curWindow() {
        List<ChatWindow> ws = ChatManager.get().getWindows();
        if (ws.isEmpty()) return null;
        return ws.get(ListSelection.clamp(selWindow, ws.size()));
    }

    private ChatTab curTab() {
        ChatWindow w = curWindow();
        if (w == null || w.tabs.isEmpty()) return null;
        return w.tabs.get(ListSelection.clamp(selTab, w.tabs.size()));
    }

    private void rebuild() {
        clearChildren();
        ChatManager mgr = ChatManager.get();
        int x = px();

        // + окно
        addBtn(x + 6, layout().footerTop() - 24, LIST_W - 12, 18, "+ Окно", b -> {
            mgr.edit(s -> s.addWindow("Окно " + (s.getWindows().size() + 1), 2, 40, 300, 90)
                             .addTab("Все", true));
            selWindow = mgr.getWindows().size() - 1;
            selTab = 0;
            rebuild();
        });

        ChatWindow win = curWindow();
        int dx = layout().contentLeft();
        int dw = layout().contentInnerW();

        if (win != null) {
            // + вкладка
            addBtn(dx, layout().footerTop() - 24, dw / 2 - 2, 18, "+ Вкладка", b -> {
                mgr.edit(s -> win.addTab("Вкладка", false));
                selTab = win.tabs.size() - 1;
                rebuild();
            });
            // + фильтр (для выбранной вкладки)
            ChatTab tab = curTab();
            if (tab != null && !tab.showAll) {
                addBtn(dx + dw / 2 + 2, layout().footerTop() - 24, dw / 2 - 2, 18, "+ Фильтр", b -> {
                    client.setScreen(new TextEditScreen(this, "Новый фильтр", "", val -> {
                        if (!val.isBlank()) { mgr.edit(s -> tab.filters.add(val)); }
                    }));
                });
            }
        }

        // Footer
        addBtn(layout().rightInsetX(84), layout().footerButtonY(20), 84, 20, "Закрыть",
            b -> client.setScreen(parent));
    }

    private void addBtn(int x, int y, int w, int h, String label,
                        java.util.function.Consumer<net.minecraft.client.gui.widget.ButtonWidget> a) {
        addDrawableChild(net.minecraft.client.gui.widget.ButtonWidget
            .builder(Text.literal(label), a::accept)
            .dimensions(x, y, w, h).build());
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        renderDarkening(ctx);
        int x = px(), y = py();
        ChatManager mgr = ChatManager.get();

        RenderUtil.drawRoundRect(ctx, x, y, W, H, C_PANEL, C_BORDER);
        ctx.fill(x + 1, y + 1, x + W - 1, y + 3, C_ACCENT);
        RenderUtil.fillGradientV(ctx, x + 1, y + 3, x + W - 1, y + HEADER_H, C_ACC_DIM, UiTheme.TRANSPARENT);

        ctx.drawTextWithShadow(textRenderer,
            Text.literal("⚡ Чат — окна и вкладки").styled(s -> s.withColor(C_ACCENT).withBold(true)),
            x + PAD, y + 12, C_TEXT);

        // Dividers
        ctx.fill(x + 1, y + HEADER_H, x + W - 1, y + HEADER_H + 1, C_BORDER);
        ctx.fill(x + LIST_W, y + HEADER_H, x + LIST_W + 1, y + H - FOOTER_H, C_BORDER);
        ctx.fill(x + 1, y + H - FOOTER_H, x + W - 1, y + H - FOOTER_H + 1, C_BORDER);
        ctx.fill(x + 1, y + HEADER_H + 1, x + LIST_W, y + H - FOOTER_H, C_SIDE);

        // ── Список окон ───────────────────────────────────────────────────────
        ctx.drawTextWithShadow(textRenderer,
            Text.literal("ОКНА").styled(s -> s.withColor(C_MUTED2)), x + PAD, y + HEADER_H + 4, C_MUTED);
        List<ChatWindow> ws = mgr.getWindows();
        int listY = listTop();
        for (int i = 0; i < ws.size(); i++) {
            ChatWindow win = ws.get(i);
            int rowY = listY + i * ROW_H;
            boolean active = selWindow == i;
            boolean hover = HitTest.inRect(mouseX, mouseY, x + 2, rowY, LIST_W - 4, ROW_H);
            if (active) { ctx.fill(x + 2, rowY, x + LIST_W - 2, rowY + ROW_H, C_ACTIVE); ctx.fill(x + 2, rowY, x + 4, rowY + ROW_H, C_ACCENT); }
            else if (hover) ctx.fill(x + 2, rowY, x + LIST_W - 2, rowY + ROW_H, C_HOVER);
            int col = UiTheme.listRowText(active, hover);
            ctx.drawTextWithShadow(textRenderer, Text.literal(win.name).styled(s -> s.withColor(col)),
                x + 8, rowY + (ROW_H - 7) / 2, col);
            // delete (если окон > 1)
            if (ws.size() > 1) {
                int dX = x + LIST_W - 14;
                boolean dHover = HitTest.inRect(mouseX, mouseY, dX, rowY, 10, ROW_H);
                ctx.drawTextWithShadow(textRenderer, Text.literal("×").styled(s -> s.withColor(UiTheme.listDeleteGlyph(dHover))),
                    dX, rowY + (ROW_H - 7) / 2, C_TEXT);
            }
        }

        // ── Детали окна: вкладки + фильтры ───────────────────────────────────
        ChatWindow win = curWindow();
        int dx = layout().contentLeft(), dy = layout().contentTop(), dw = layout().contentInnerW();
        if (win == null) {
            ctx.drawCenteredTextWithShadow(textRenderer,
                Text.literal("Создайте окно").styled(s -> s.withColor(C_MUTED)),
                detX() + detW() / 2, cY() + cH() / 2, C_MUTED);
        } else {
            ctx.drawTextWithShadow(textRenderer,
                Text.literal("ВКЛАДКИ §8(клик по выбранной = переименовать)")
                    .styled(s -> s.withColor(C_MUTED2)), dx, dy, C_MUTED);
            int ty = dy + 12;
            for (int i = 0; i < win.tabs.size(); i++) {
                ChatTab t = win.tabs.get(i);
                int rowY = ty + i * ROW_H;
                boolean active = selTab == i;
                boolean hover = HitTest.inRect(mouseX, mouseY, dx, rowY, dw, ROW_H);
                if (active) ctx.fill(dx, rowY, dx + dw, rowY + ROW_H, C_ACTIVE);
                else if (hover) ctx.fill(dx, rowY, dx + dw, rowY + ROW_H, C_HOVER);
                int col = UiTheme.listRowText(active, hover);
                String prefix = t.showAll ? "◉ " : "◎ ";
                ctx.drawTextWithShadow(textRenderer, Text.literal(prefix + t.name).styled(s -> s.withColor(col)),
                    dx + 4, rowY + (ROW_H - 7) / 2, col);
                if (win.tabs.size() > 1) {
                    int dX = dx + dw - 12;
                    boolean dHover = HitTest.inRect(mouseX, mouseY, dX, rowY, 10, ROW_H);
                    ctx.drawTextWithShadow(textRenderer, Text.literal("×").styled(s -> s.withColor(UiTheme.listDeleteGlyph(dHover))),
                        dX, rowY + (ROW_H - 7) / 2, C_TEXT);
                }
            }

            // Фильтры выбранной вкладки
            ChatTab tab = curTab();
            if (tab != null) {
                int fLabelY = ty + win.tabs.size() * ROW_H + 8;
                ctx.drawTextWithShadow(textRenderer,
                    Text.literal(tab.showAll ? "◉ Принимает все сообщения"
                        : "Фильтры (" + tab.filters.size() + "):").styled(s -> s.withColor(C_MUTED)),
                    dx, fLabelY, C_MUTED);

                if (!tab.showAll) {
                    for (int i = 0; i < tab.filters.size(); i++) {
                        int rowY = fLabelY + 12 + i * ROW_H;
                        if (rowY > cY() + cH() - ROW_H) break;
                        boolean hover = HitTest.inRect(mouseX, mouseY, dx, rowY, dw, ROW_H);
                        if (hover) ctx.fill(dx, rowY, dx + dw, rowY + ROW_H, C_HOVER);
                        String f = tab.filters.get(i);
                        ctx.drawTextWithShadow(textRenderer, Text.literal("▸ " + f).styled(s -> s.withColor(C_TEXT)),
                            dx + 2, rowY + (ROW_H - 7) / 2, C_TEXT);
                        int dX = dx + dw - 12;
                        boolean dHover = HitTest.inRect(mouseX, mouseY, dX, rowY, 10, ROW_H);
                        ctx.drawTextWithShadow(textRenderer, Text.literal("×").styled(s -> s.withColor(UiTheme.listDeleteGlyph(dHover))),
                            dX, rowY + (ROW_H - 7) / 2, C_TEXT);
                    }
                }
            }
        }

        super.render(ctx, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.gui.Click click, boolean bl) {
        double mx = click.x(), my = click.y();
        int x = px();
        ChatManager mgr = ChatManager.get();
        List<ChatWindow> ws = mgr.getWindows();

        // Клики по списку окон
        int listY = listTop();
        for (int i = 0; i < ws.size(); i++) {
            int rowY = listY + i * ROW_H;
            if (!HitTest.inRect(mx, my, x + 2, rowY, LIST_W - 4, ROW_H)) continue;
            int dX = x + LIST_W - 14;
            if (ws.size() > 1 && HitTest.inRect(mx, my, dX, rowY, 10, ROW_H)) {
                mgr.removeWindow(ws.get(i));
                selWindow = ListSelection.clamp(selWindow, mgr.getWindows().size());
                selTab = 0;
                rebuild();
                return true;
            }
            // Клик по уже выбранному окну — переименование
            if (selWindow == i) {
                ChatWindow renWin = ws.get(i);
                client.setScreen(new TextEditScreen(this, "Название окна",
                    renWin.name, val -> {
                        if (!val.isBlank()) { mgr.edit(s -> renWin.name = val); }
                    }));
                return true;
            }
            selWindow = i; selTab = 0; rebuild();
            return true;
        }

        // Клики по вкладкам и фильтрам
        ChatWindow win = curWindow();
        if (win != null) {
            int dx = layout().contentLeft(), dy = layout().contentTop(), dw = layout().contentInnerW();
            int ty = dy + 12;
            for (int i = 0; i < win.tabs.size(); i++) {
                int rowY = ty + i * ROW_H;
                if (!HitTest.inRect(mx, my, dx, rowY, dw, ROW_H)) continue;
                int dX = dx + dw - 12;
                if (win.tabs.size() > 1 && HitTest.inRect(mx, my, dX, rowY, 10, ROW_H)) {
                    ChatTab removed = win.tabs.get(i);
                    mgr.edit(s -> win.removeTab(removed));
                    selTab = ListSelection.clamp(selTab, win.tabs.size());
                    rebuild();
                    return true;
                }
                // Клик по уже выбранной вкладке — переименование
                if (selTab == i) {
                    ChatTab renTab = win.tabs.get(i);
                    client.setScreen(new TextEditScreen(this, "Название вкладки",
                        renTab.name, val -> {
                            if (!val.isBlank()) { mgr.edit(s -> renTab.name = val); }
                        }));
                    return true;
                }
                selTab = i; rebuild(); return true;
            }

            // Клики по фильтрам (удаление / переключение showAll+regex через двойной функционал)
            ChatTab tab = curTab();
            if (tab != null) {
                int fLabelY = ty + win.tabs.size() * ROW_H + 8;
                // Клик по лейблу "Принимает все" переключает showAll
                if (HitTest.inRect(mx, my, dx, fLabelY, dw, 9)) {
                    mgr.edit(s -> tab.showAll = !tab.showAll);
                    rebuild();
                    return true;
                }
                if (!tab.showAll) {
                    for (int i = 0; i < tab.filters.size(); i++) {
                        final int fi = i;
                        int rowY = fLabelY + 12 + fi * ROW_H;
                        int dX = dx + dw - 12;
                        if (!HitTest.inRect(mx, my, dx, rowY, dw, ROW_H)) continue;
                        // Клик по × — удалить
                        if (HitTest.inRect(mx, my, dX, rowY, 10, ROW_H)) {
                            mgr.edit(s -> tab.filters.remove(fi));
                            rebuild();
                            return true;
                        }
                        // Клик по тексту фильтра — редактировать
                        client.setScreen(new TextEditScreen(this, "Изменить фильтр",
                            tab.filters.get(fi), val -> mgr.edit(s -> {
                                if (val.isBlank()) tab.filters.remove(fi);
                                else               tab.filters.set(fi, val);
                            })));
                        return true;
                    }
                }
            }
        }

        return super.mouseClicked(click, bl);
    }

    @Override public boolean shouldPause() { return true; }
}
