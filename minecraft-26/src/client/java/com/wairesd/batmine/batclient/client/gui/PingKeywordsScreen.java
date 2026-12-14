package com.wairesd.batmine.batclient.client.gui;

import com.wairesd.batmine.batclient.client.chat.ChatManager;
import com.wairesd.batmine.batclient.core.ui.HitTest;
import com.wairesd.batmine.batclient.core.ui.PanelLayout;
import com.wairesd.batmine.batclient.core.ui.UiTheme;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Экран управления ключевыми словами пинга: добавление, изменение и удаление.
 * Список живёт в {@code ChatState.pingKeywords}; здесь только отрисовка и ввод.
 */
public class PingKeywordsScreen extends Screen {

    private static final int W = 300, H = 240;
    private static final int HEADER_H = 34, FOOTER_H = 32, PAD = 10, ROW_H = 18;

    // Значения живут в UiTheme (общее для 1.21.11 и 26.x), здесь только короткие имена.
    private static final int C_PANEL   = UiTheme.PANEL;
    private static final int C_BORDER  = UiTheme.BORDER;
    private static final int C_ACCENT  = UiTheme.ACCENT;
    private static final int C_ACC_DIM = UiTheme.ACCENT_DIM;
    private static final int C_TEXT    = UiTheme.TEXT;
    private static final int C_MUTED   = UiTheme.MUTED;
    private static final int C_MUTED2  = UiTheme.MUTED2;
    private static final int C_HOVER   = UiTheme.LIST_HOVER;

    private final Screen parent;
    private int scroll;

    public PingKeywordsScreen(Screen parent) {
        super(Component.literal("Ключевые слова пинга"));
        this.parent = parent;
    }

    /** Макет считается в {@link PanelLayout}; объект пересоздаётся только при resize. */
    private PanelLayout layout;

    private PanelLayout layout() {
        PanelLayout l = layout;
        if (l == null || l.screenW() != width || l.screenH() != height) {
            l = new PanelLayout(width, height, W, H, HEADER_H, FOOTER_H, PAD, 0);
            layout = l;
        }
        return l;
    }

    private int px() { return layout().x(); }
    private int py() { return layout().y(); }

    @Override
    protected void init() { rebuild(); }

    private static List<String> keywords() {
        return ChatManager.get().pingKeywords;
    }

    /** Верх первой строки списка: на 12px ниже подписи раздела. */
    private int listTop() { return layout().contentTop() + 12; }

    /** Сколько строк помещается в области контента до разделителя подвала. */
    private int maxVisible() {
        return Math.max(1, (layout().footerTop() - listTop() - 4) / ROW_H);
    }

    private void clampScroll() {
        int max = Math.max(0, keywords().size() - maxVisible());
        if (scroll > max) scroll = max;
        if (scroll < 0) scroll = 0;
    }

    private void rebuild() {
        clearWidgets();
        clampScroll();
        int dx = layout().contentLeft();

        addBtn(dx, layout().footerButtonY(20), 84, 20, "+ Добавить", b ->
            minecraft.gui.setScreen(new TextEditScreen(this, "Новое ключевое слово", "",
                val -> addKeyword(val))));

        addBtn(layout().rightInsetX(84), layout().footerButtonY(20), 84, 20, "Закрыть",
            b -> minecraft.gui.setScreen(parent));
    }

    private void addKeyword(String raw) {
        String val = raw == null ? "" : raw.trim();
        if (val.isBlank()) return;
        ChatManager mgr = ChatManager.get();
        mgr.edit(s -> {
            for (String existing : s.pingKeywords) {
                if (existing != null && existing.equalsIgnoreCase(val)) return;
            }
            s.pingKeywords.add(val);
        });
        scroll = Math.max(0, keywords().size() - maxVisible());
        rebuild();
    }

    private void addBtn(int x, int y, int w, int h, String label,
                        java.util.function.Consumer<Button> a) {
        addRenderableWidget(Button.builder(Component.literal(label), a::accept)
            .bounds(x, y, w, h).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        extractMenuBackground(ctx);
        clampScroll();
        int x = px(), y = py();
        List<String> words = keywords();
        int dx = layout().contentLeft(), dw = layout().contentInnerW();

        RenderUtil.drawRoundRect(ctx, x, y, W, H, C_PANEL, C_BORDER);
        ctx.fill(x + 1, y + 1, x + W - 1, y + 3, C_ACCENT);
        RenderUtil.fillGradientV(ctx, x + 1, y + 3, x + W - 1, y + HEADER_H, C_ACC_DIM, UiTheme.TRANSPARENT);
        ctx.text(font,
            Component.literal("⚡ Ключевые слова пинга").withStyle(s -> s.withColor(C_ACCENT).withBold(true)),
            x + PAD, y + 12, C_TEXT);

        ctx.fill(x + 1, y + HEADER_H, x + W - 1, y + HEADER_H + 1, C_BORDER);
        ctx.fill(x + 1, y + H - FOOTER_H, x + W - 1, y + H - FOOTER_H + 1, C_BORDER);

        ctx.text(font,
            Component.literal("КЛЮЧЕВЫЕ СЛОВА (" + words.size() + ") §8(клик = изменить)")
                .withStyle(s -> s.withColor(C_MUTED2)),
            dx, layout().contentTop(), C_MUTED);

        if (words.isEmpty()) {
            ctx.centeredText(font,
                Component.literal("Нажмите «+ Добавить», чтобы добавить слово")
                    .withStyle(s -> s.withColor(C_MUTED)),
                layout().contentX() + layout().contentW() / 2, listTop() + 24, C_MUTED);
        } else {
            int visible = maxVisible();
            for (int row = 0; row < visible; row++) {
                int index = scroll + row;
                if (index >= words.size()) break;
                int rowY = listTop() + row * ROW_H;
                boolean hover = HitTest.inRect(mouseX, mouseY, dx, rowY, dw, ROW_H);
                if (hover) ctx.fill(dx, rowY, dx + dw, rowY + ROW_H, C_HOVER);
                String word = words.get(index);
                ctx.text(font,
                    Component.literal("▸ " + word).withStyle(s -> s.withColor(C_TEXT)),
                    dx + 2, rowY + (ROW_H - 7) / 2, C_TEXT);
                int dX = dx + dw - 12;
                boolean dHover = HitTest.inRect(mouseX, mouseY, dX, rowY, 10, ROW_H);
                ctx.text(font,
                    Component.literal("×").withStyle(s -> s.withColor(UiTheme.listDeleteGlyph(dHover))),
                    dX, rowY + (ROW_H - 7) / 2, C_TEXT);
            }
            drawScrollbar(ctx, listTop(), visible, words.size());
        }
        super.extractRenderState(ctx, mouseX, mouseY, delta);
    }

    private void drawScrollbar(GuiGraphicsExtractor ctx, int top, int visible, int total) {
        if (total <= visible) return;
        int barX = layout().contentX() + layout().contentW() - 4;
        int trackH = visible * ROW_H;
        int thumbH = Math.max(10, trackH * visible / total);
        int thumbY = top + (trackH - thumbH) * scroll / Math.max(1, total - visible);
        ctx.fill(barX, top, barX + 2, top + trackH, UiTheme.BORDER);
        ctx.fill(barX, thumbY, barX + 2, thumbY + thumbH, UiTheme.ACCENT);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent click, boolean bl) {
        double mx = click.x(), my = click.y();
        List<String> words = keywords();
        int dx = layout().contentLeft(), dw = layout().contentInnerW();
        int visible = maxVisible();
        for (int row = 0; row < visible; row++) {
            int index = scroll + row;
            if (index >= words.size()) break;
            int rowY = listTop() + row * ROW_H;
            if (!HitTest.inRect(mx, my, dx, rowY, dw, ROW_H)) continue;
            ChatManager mgr = ChatManager.get();
            int dX = dx + dw - 12;
            if (HitTest.inRect(mx, my, dX, rowY, 10, ROW_H)) {
                mgr.edit(s -> s.pingKeywords.remove(index));
                rebuild();
                return true;
            }
            String current = words.get(index);
            minecraft.gui.setScreen(new TextEditScreen(this, "Ключевое слово", current, val ->
                mgr.edit(s -> {
                    if (val.isBlank()) {
                        if (index < s.pingKeywords.size()) s.pingKeywords.remove(index);
                    } else if (index < s.pingKeywords.size()) {
                        s.pingKeywords.set(index, val);
                    }
                })));
            return true;
        }
        return super.mouseClicked(click, bl);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double hAmt, double vAmt) {
        int max = Math.max(0, keywords().size() - maxVisible());
        if (max > 0 && vAmt != 0) {
            int next = Math.max(0, Math.min(max, scroll + (vAmt < 0 ? 1 : -1)));
            if (next != scroll) {
                scroll = next;
                return true;
            }
        }
        return super.mouseScrolled(mx, my, hAmt, vAmt);
    }

    @Override public boolean isPauseScreen() { return true; }
}
