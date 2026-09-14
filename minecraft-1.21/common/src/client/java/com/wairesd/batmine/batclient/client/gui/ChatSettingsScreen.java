package com.wairesd.batmine.batclient.client.gui;

import com.wairesd.batmine.batclient.client.chat.ChatManager;
import com.wairesd.batmine.batclient.client.chat.ChatTab;
import com.wairesd.batmine.batclient.client.chat.ChatWindow;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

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

    private static final int C_PANEL   = 0xFF141416;
    private static final int C_SIDE    = 0xFF0F0F11;
    private static final int C_BORDER  = 0xFF2A2A2E;
    private static final int C_ACCENT  = 0xFFEF4444;
    private static final int C_ACC_DIM = 0x33EF4444;
    private static final int C_TEXT    = 0xFFF2F2F2;
    private static final int C_MUTED   = 0xFF777780;
    private static final int C_MUTED2  = 0xFF444448;
    private static final int C_ACTIVE  = 0xFF1C1416;
    private static final int C_HOVER   = 0x14FFFFFF;
    private static final int C_ON      = 0xFF22C55E;

    private final Screen parent;
    private int selWindow = 0;
    private int selTab    = 0;

    public ChatSettingsScreen(Screen parent) {
        super(Text.literal("Чат — окна и вкладки"));
        this.parent = parent;
    }

    private int px() { return width / 2 - W / 2; }
    private int py() { return height / 2 - H / 2; }
    private int detX() { return px() + LIST_W; }
    private int detW() { return W - LIST_W; }
    private int cY()   { return py() + HEADER_H; }
    private int cH()   { return H - HEADER_H - FOOTER_H; }

    @Override
    protected void init() { rebuild(); }

    private ChatWindow curWindow() {
        List<ChatWindow> ws = ChatManager.get().getWindows();
        if (ws.isEmpty()) return null;
        return ws.get(Math.min(selWindow, ws.size() - 1));
    }

    private ChatTab curTab() {
        ChatWindow w = curWindow();
        if (w == null || w.tabs.isEmpty()) return null;
        return w.tabs.get(Math.min(selTab, w.tabs.size() - 1));
    }

    private void rebuild() {
        clearChildren();
        ChatManager mgr = ChatManager.get();
        int x = px(), y = py();

        // + окно
        addBtn(x + 6, y + H - FOOTER_H - 24, LIST_W - 12, 18, "+ Окно", b -> {
            mgr.addWindow("Окно " + (mgr.getWindows().size() + 1), 2, 40, 300, 90)
               .addTab("Все", true);
            selWindow = mgr.getWindows().size() - 1;
            selTab = 0;
            mgr.save();
            rebuild();
        });

        ChatWindow win = curWindow();
        int dx = detX() + PAD;
        int dy = cY() + PAD;
        int dw = detW() - PAD * 2;

        if (win != null) {
            // + вкладка
            addBtn(dx, y + H - FOOTER_H - 24, dw / 2 - 2, 18, "+ Вкладка", b -> {
                win.addTab("Вкладка", false);
                selTab = win.tabs.size() - 1;
                mgr.save();
                rebuild();
            });
            // + фильтр (для выбранной вкладки)
            ChatTab tab = curTab();
            if (tab != null && !tab.showAll) {
                addBtn(dx + dw / 2 + 2, y + H - FOOTER_H - 24, dw / 2 - 2, 18, "+ Фильтр", b -> {
                    client.setScreen(new TextEditScreen(this, "Новый фильтр", "", val -> {
                        if (!val.isBlank()) { tab.filters.add(val); mgr.save(); }
                    }));
                });
            }
        }

        // Footer
        int fy = y + H - FOOTER_H + (FOOTER_H - 20) / 2;
        addBtn(x + W - 94, fy, 84, 20, "Закрыть", b -> client.setScreen(parent));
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
        RenderUtil.fillGradientV(ctx, x + 1, y + 3, x + W - 1, y + HEADER_H, C_ACC_DIM, 0);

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
        int listY = y + HEADER_H + 16;
        for (int i = 0; i < ws.size(); i++) {
            ChatWindow win = ws.get(i);
            int rowY = listY + i * ROW_H;
            boolean active = selWindow == i;
            boolean hover = mouseX >= x + 2 && mouseX < x + LIST_W - 2 && mouseY >= rowY && mouseY < rowY + ROW_H;
            if (active) { ctx.fill(x + 2, rowY, x + LIST_W - 2, rowY + ROW_H, C_ACTIVE); ctx.fill(x + 2, rowY, x + 4, rowY + ROW_H, C_ACCENT); }
            else if (hover) ctx.fill(x + 2, rowY, x + LIST_W - 2, rowY + ROW_H, C_HOVER);
            int col = active ? C_ACCENT : (hover ? C_TEXT : C_MUTED);
            ctx.drawTextWithShadow(textRenderer, Text.literal(win.name).styled(s -> s.withColor(col)),
                x + 8, rowY + (ROW_H - 7) / 2, col);
            // delete (если окон > 1)
            if (ws.size() > 1) {
                int dX = x + LIST_W - 14;
                boolean dHover = mouseX >= dX && mouseX < dX + 10 && mouseY >= rowY && mouseY < rowY + ROW_H;
                ctx.drawTextWithShadow(textRenderer, Text.literal("×").styled(s -> s.withColor(dHover ? C_ACCENT : C_MUTED2)),
                    dX, rowY + (ROW_H - 7) / 2, C_TEXT);
            }
        }

        // ── Детали окна: вкладки + фильтры ───────────────────────────────────
        ChatWindow win = curWindow();
        int dx = detX() + PAD, dy = cY() + PAD, dw = detW() - PAD * 2;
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
                boolean hover = mouseX >= dx && mouseX < dx + dw && mouseY >= rowY && mouseY < rowY + ROW_H;
                if (active) ctx.fill(dx, rowY, dx + dw, rowY + ROW_H, C_ACTIVE);
                else if (hover) ctx.fill(dx, rowY, dx + dw, rowY + ROW_H, C_HOVER);
                int col = active ? C_ACCENT : (hover ? C_TEXT : C_MUTED);
                String prefix = t.showAll ? "◉ " : "◎ ";
                ctx.drawTextWithShadow(textRenderer, Text.literal(prefix + t.name).styled(s -> s.withColor(col)),
                    dx + 4, rowY + (ROW_H - 7) / 2, col);
                if (win.tabs.size() > 1) {
                    int dX = dx + dw - 12;
                    boolean dHover = mouseX >= dX && mouseX < dX + 10 && mouseY >= rowY && mouseY < rowY + ROW_H;
                    ctx.drawTextWithShadow(textRenderer, Text.literal("×").styled(s -> s.withColor(dHover ? C_ACCENT : C_MUTED2)),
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
                        boolean hover = mouseX >= dx && mouseX < dx + dw && mouseY >= rowY && mouseY < rowY + ROW_H;
                        if (hover) ctx.fill(dx, rowY, dx + dw, rowY + ROW_H, C_HOVER);
                        String f = tab.filters.get(i);
                        ctx.drawTextWithShadow(textRenderer, Text.literal("▸ " + f).styled(s -> s.withColor(C_TEXT)),
                            dx + 2, rowY + (ROW_H - 7) / 2, C_TEXT);
                        int dX = dx + dw - 12;
                        boolean dHover = mouseX >= dX && mouseX < dX + 10 && mouseY >= rowY && mouseY < rowY + ROW_H;
                        ctx.drawTextWithShadow(textRenderer, Text.literal("×").styled(s -> s.withColor(dHover ? C_ACCENT : C_MUTED2)),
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
        int x = px(), y = py();
        ChatManager mgr = ChatManager.get();
        List<ChatWindow> ws = mgr.getWindows();

        // Клики по списку окон
        int listY = y + HEADER_H + 16;
        for (int i = 0; i < ws.size(); i++) {
            int rowY = listY + i * ROW_H;
            if (mx < x + 2 || mx >= x + LIST_W - 2 || my < rowY || my >= rowY + ROW_H) continue;
            int dX = x + LIST_W - 14;
            if (ws.size() > 1 && mx >= dX && mx < dX + 10) {
                mgr.removeWindow(ws.get(i));
                selWindow = Math.min(selWindow, Math.max(0, mgr.getWindows().size() - 1));
                selTab = 0;
                rebuild();
                return true;
            }
            // Клик по уже выбранному окну — переименование
            if (selWindow == i) {
                ChatWindow renWin = ws.get(i);
                client.setScreen(new TextEditScreen(this, "Название окна",
                    renWin.name, val -> {
                        if (!val.isBlank()) { renWin.name = val; mgr.save(); }
                    }));
                return true;
            }
            selWindow = i; selTab = 0; rebuild();
            return true;
        }

        // Клики по вкладкам и фильтрам
        ChatWindow win = curWindow();
        if (win != null) {
            int dx = detX() + PAD, dy = cY() + PAD, dw = detW() - PAD * 2;
            int ty = dy + 12;
            for (int i = 0; i < win.tabs.size(); i++) {
                int rowY = ty + i * ROW_H;
                if (mx < dx || mx >= dx + dw || my < rowY || my >= rowY + ROW_H) continue;
                int dX = dx + dw - 12;
                if (win.tabs.size() > 1 && mx >= dX && mx < dX + 10) {
                    win.removeTab(win.tabs.get(i)); selTab = Math.min(selTab, win.tabs.size() - 1);
                    mgr.save(); rebuild(); return true;
                }
                // Клик по уже выбранной вкладке — переименование
                if (selTab == i) {
                    ChatTab renTab = win.tabs.get(i);
                    client.setScreen(new TextEditScreen(this, "Название вкладки",
                        renTab.name, val -> {
                            if (!val.isBlank()) { renTab.name = val; mgr.save(); }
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
                if (my >= fLabelY && my < fLabelY + 9 && mx >= dx && mx < dx + dw) {
                    tab.showAll = !tab.showAll; mgr.save(); rebuild(); return true;
                }
                if (!tab.showAll) {
                    for (int i = 0; i < tab.filters.size(); i++) {
                        int rowY = fLabelY + 12 + i * ROW_H;
                        int dX = dx + dw - 12;
                        if (my < rowY || my >= rowY + ROW_H || mx < dx || mx >= dx + dw) continue;
                        // Клик по × — удалить
                        if (mx >= dX && mx < dX + 10) {
                            tab.filters.remove(i); mgr.save(); rebuild(); return true;
                        }
                        // Клик по тексту фильтра — редактировать
                        final int idx = i;
                        client.setScreen(new TextEditScreen(this, "Изменить фильтр",
                            tab.filters.get(i), val -> {
                                if (val.isBlank()) tab.filters.remove(idx);
                                else               tab.filters.set(idx, val);
                                mgr.save();
                            }));
                        return true;
                    }
                }
            }
        }

        return super.mouseClicked(click, bl);
    }

    @Override public boolean shouldPause() { return true; }
}
