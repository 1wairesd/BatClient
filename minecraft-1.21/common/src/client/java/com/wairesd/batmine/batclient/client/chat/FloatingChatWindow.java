package com.wairesd.batmine.batclient.client.chat;

import com.wairesd.batmine.batclient.client.gui.BatClientScreen;
import com.wairesd.batmine.batclient.client.gui.RenderUtil;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

import java.util.List;

/**
 * Плавающее окно чата (режим А).
 * Каждая вкладка имеет своё окно: drag по заголовку, resize за правый/нижний край.
 * renderAll() вызывается из ChatTabHudMixin каждый кадр.
 */
public class FloatingChatWindow {

    // ── Palette ───────────────────────────────────────────────────────────────
    private static final int C_BG         = 0xCC0D0D0F;
    private static final int C_HEADER     = 0xDD141416;
    private static final int C_BORDER     = 0xFF2A2A2E;
    private static final int C_ACCENT     = 0xFFEF4444;
    private static final int C_ACCENT_DIM = 0x44EF4444;
    private static final int C_TEXT       = 0xFFF2F2F2;
    private static final int C_MUTED      = 0xFF777780;
    private static final int C_RESIZE     = 0x88EF4444;
    private static final int C_CLOSE      = 0xFFEF4444;
    private static final int C_SCROLLBAR  = 0xFF444448;
    private static final int C_SCROLLKNOB = 0xFF888890;

    private static final int HEADER_H  = 14;
    private static final int RESIZE_HIT = 6; // зона захвата resize по краям
    private static final int MIN_W      = 120;
    private static final int MIN_H      = 60;

    // ── Drag / Resize state (глобальный — только одно окно может двигаться) ──
    private static FloatingChatWindow dragging   = null;
    private static FloatingChatWindow resizing   = null;
    private static int dragOffX, dragOffY;
    private static int resizeStartX, resizeStartY;
    private static int resizeStartW, resizeStartH;

    // ── Per-window state ──────────────────────────────────────────────────────
    private final ChatTab tab;
    private int scroll = 0; // строки прокрутки сверху (0 = последние сообщения)

    public FloatingChatWindow(ChatTab tab) {
        this.tab = tab;
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Static render entry
    // ═════════════════════════════════════════════════════════════════════════

    public static void renderAll(DrawContext ctx, int mouseX, int mouseY, TextRenderer tr) {
        ChatTabManager mgr = ChatTabManager.get();
        List<ChatTab> tabs = mgr.getTabs();
        for (ChatTab tab : tabs) {
            ensureWindow(tab);
            tab.window.render(ctx, mouseX, mouseY, tr);
        }
    }

    /** Создаёт FloatingChatWindow для вкладки если его ещё нет. */
    private static void ensureWindow(ChatTab tab) {
        if (tab.window == null) tab.window = new FloatingChatWindow(tab);
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Render
    // ═════════════════════════════════════════════════════════════════════════

    private void render(DrawContext ctx, int mouseX, int mouseY, TextRenderer tr) {
        int x = tab.floatX, y = tab.floatY;
        int w = tab.floatW, h = tab.floatH;

        // ── Outer shadow ─────────────────────────────────────────────────────
        ctx.fill(x + 2, y + 2, x + w + 2, y + h + 2, 0x44000000);

        // ── Main panel ───────────────────────────────────────────────────────
        RenderUtil.drawRoundRect(ctx, x, y, w, h, C_BG, C_BORDER);

        // ── Header ───────────────────────────────────────────────────────────
        ctx.fill(x + 1, y + 1, x + w - 1, y + HEADER_H, C_HEADER);
        // Accent stripe
        ctx.fill(x + 1, y + 1, x + w - 1, y + 3, C_ACCENT);
        RenderUtil.fillGradientV(ctx, x + 1, y + 3, x + w - 1, y + HEADER_H,
            C_ACCENT_DIM, 0x00000000);

        // Title
        ctx.drawTextWithShadow(tr,
            Text.literal(tab.name).styled(s -> s.withColor(C_TEXT)),
            x + 5, y + 3, C_TEXT);

        // Unread badge
        if (tab.unread > 0) {
            String badge = tab.unread > 99 ? "99+" : String.valueOf(tab.unread);
            int bw = tr.getWidth(badge) + 4;
            int bx = x + w - bw - 16;
            ctx.fill(bx, y + 3, bx + bw, y + 11, C_ACCENT);
            ctx.drawTextWithShadow(tr, Text.literal(badge), bx + 2, y + 4, 0xFFFFFFFF);
        }

        // Close button [×]
        int closeX = x + w - 12;
        boolean closeHover = mouseX >= closeX && mouseX < closeX + 10
                          && mouseY >= y + 2  && mouseY < y + 12;
        ctx.drawTextWithShadow(tr,
            Text.literal("×").styled(s -> s.withColor(closeHover ? C_CLOSE : C_MUTED)),
            closeX, y + 3, C_TEXT);

        // ── Divider header/content ────────────────────────────────────────────
        ctx.fill(x + 1, y + HEADER_H, x + w - 1, y + HEADER_H + 1, C_BORDER);

        // ── Messages ──────────────────────────────────────────────────────────
        int contentY = y + HEADER_H + 2;
        int contentH = h - HEADER_H - 3;
        int lineH    = tr.fontHeight + 2;
        int maxLines = contentH / lineH;

        List<Text> msgs = tab.messages;
        int total = msgs.size();

        scroll = MathHelper.clamp(scroll, 0, Math.max(0, total - maxLines));

        // Render visible lines (newest at bottom)
        int startIdx = Math.max(0, total - maxLines - scroll);
        int endIdx   = Math.max(0, total - scroll);

        // Scissor to content area
        ctx.enableScissor(x + 1, contentY, x + w - 3, y + h - 1);
        for (int i = startIdx; i < endIdx; i++) {
            int lineY = contentY + (i - startIdx) * lineH;
            ctx.drawTextWithShadow(tr, msgs.get(i), x + 4, lineY, C_TEXT);
        }
        ctx.disableScissor();

        // ── Scrollbar ─────────────────────────────────────────────────────────
        if (total > maxLines) {
            int sbX    = x + w - 3;
            int sbH    = contentH;
            int knobH  = Math.max(10, sbH * maxLines / total);
            int travel = sbH - knobH;
            int knobY  = contentY + (total - maxLines > 0
                ? travel * scroll / (total - maxLines) : 0);
            ctx.fill(sbX, contentY, sbX + 2, contentY + sbH, C_SCROLLBAR);
            ctx.fill(sbX, knobY,    sbX + 2, knobY + knobH,  C_SCROLLKNOB);
        }

        // ── Resize handle (bottom-right corner) ───────────────────────────────
        int rx = x + w - RESIZE_HIT;
        int ry = y + h - RESIZE_HIT;
        boolean resizeHover = mouseX >= rx && mouseX <= x + w
                           && mouseY >= ry && mouseY <= y + h;
        if (resizeHover || resizing == this) {
            ctx.fill(x + w - 5, y + h - 1, x + w, y + h,     C_RESIZE);
            ctx.fill(x + w - 1, y + h - 5, x + w, y + h - 1, C_RESIZE);
        }
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Mouse input (вызывается из ChatScreenMixin / GameRendererMixin)
    // ═════════════════════════════════════════════════════════════════════════

    public static boolean onMousePressed(double mx, double my, int button) {
        ChatTabManager mgr = ChatTabManager.get();
        if (!mgr.enabled || !mgr.floatingMode) return false;

        int x = (int) mx, y = (int) my;

        // Reverse order — верхнее окно получает клик первым
        List<ChatTab> tabs = mgr.getTabs();
        for (int i = tabs.size() - 1; i >= 0; i--) {
            ChatTab tab = tabs.get(i);
            ensureWindow(tab);
            FloatingChatWindow win = tab.window;

            int wx = tab.floatX, wy = tab.floatY;
            int ww = tab.floatW, wh = tab.floatH;

            if (x < wx || x > wx + ww || y < wy || y > wy + wh) continue;

            // Close button
            int closeX = wx + ww - 12;
            if (x >= closeX && x < closeX + 10 && y >= wy + 2 && y < wy + 12) {
                mgr.removeTab(tab);
                return true;
            }

            // Resize — правый или нижний край
            boolean onRight  = x >= wx + ww - RESIZE_HIT;
            boolean onBottom = y >= wy + wh - RESIZE_HIT;
            if (onRight || onBottom) {
                resizing         = win;
                resizeStartX     = x;
                resizeStartY     = y;
                resizeStartW     = ww;
                resizeStartH     = wh;
                resizing.resizeRight  = onRight;
                resizing.resizeBottom = onBottom;
                return true;
            }

            // Drag — header
            if (y >= wy && y < wy + HEADER_H) {
                dragging = win;
                dragOffX = x - wx;
                dragOffY = y - wy;
                return true;
            }

            return true; // поглощаем клик внутри окна
        }
        return false;
    }

    public static boolean onMouseReleased(double mx, double my, int button) {
        if (dragging != null || resizing != null) {
            if (dragging  != null) { ChatTabManager.get().save(); dragging  = null; }
            if (resizing  != null) { ChatTabManager.get().save(); resizing  = null; }
            return true;
        }
        return false;
    }

    public static boolean onMouseDragged(double mx, double my, int button,
                                          double dx, double dy) {
        int x = (int) mx, y = (int) my;
        if (dragging != null) {
            dragging.tab.floatX = Math.max(0, x - dragOffX);
            dragging.tab.floatY = Math.max(0, y - dragOffY);
            return true;
        }
        if (resizing != null) {
            int dw = x - resizeStartX;
            int dh = y - resizeStartY;
            if (resizing.resizeRight)  resizing.tab.floatW = Math.max(MIN_W, resizeStartW + dw);
            if (resizing.resizeBottom) resizing.tab.floatH = Math.max(MIN_H, resizeStartH + dh);
            return true;
        }
        return false;
    }

    public static boolean onMouseScrolled(double mx, double my, double amount) {
        ChatTabManager mgr = ChatTabManager.get();
        if (!mgr.enabled || !mgr.floatingMode) return false;
        int x = (int) mx, y = (int) my;
        for (ChatTab tab : mgr.getTabs()) {
            if (tab.window == null) continue;
            if (x >= tab.floatX && x <= tab.floatX + tab.floatW
             && y >= tab.floatY && y <= tab.floatY + tab.floatH) {
                tab.window.scroll = Math.max(0, tab.window.scroll - (int) Math.signum(amount));
                return true;
            }
        }
        return false;
    }

    // ── Per-instance resize flags (нужны для хранения состояния) ─────────────
    private boolean resizeRight  = false;
    private boolean resizeBottom = false;
}
