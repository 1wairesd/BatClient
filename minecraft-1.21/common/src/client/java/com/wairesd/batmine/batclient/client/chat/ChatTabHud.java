package com.wairesd.batmine.batclient.client.chat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

import java.util.List;

/**
 * Рендерит вкладки над стандартным чатом (режим Б).
 * Вызывается из HUD mixin каждый кадр пока чат открыт ИЛИ всегда если включён показ.
 *
 * Вкладки рисуются горизонтально над полем ввода чата.
 * Активная вкладка — акцентный цвет, неактивные — приглушённые.
 * Счётчик непрочитанных отображается красным бейджиком справа от названия.
 */
public class ChatTabHud {

    // ── Palette ───────────────────────────────────────────────────────────────
    private static final int C_BG_ACTIVE   = 0xCC1A1A1F;
    private static final int C_BG_INACTIVE = 0x881A1A1F;
    private static final int C_BG_HOVER    = 0xAA252528;
    private static final int C_ACCENT      = 0xFFEF4444;
    private static final int C_TEXT_ACTIVE = 0xFFF2F2F2;
    private static final int C_TEXT_MUTED  = 0xFF888890;
    private static final int C_BADGE       = 0xFFEF4444;
    private static final int C_BADGE_TEXT  = 0xFFFFFFFF;
    private static final int C_BORDER_TOP  = 0xFF2A2A2E;
    private static final int TAB_H         = 14;
    private static final int TAB_PAD_X     = 6;
    private static final int TAB_GAP       = 2;

    // ── Singleton ─────────────────────────────────────────────────────────────
    private static final ChatTabHud INSTANCE = new ChatTabHud();
    public  static ChatTabHud get() { return INSTANCE; }

    // ── State ─────────────────────────────────────────────────────────────────
    /** Координаты вкладок последнего кадра — используются для hit-test кликов. */
    private final int[] tabX     = new int[32];
    private final int[] tabW     = new int[32];
    private int tabY;
    private int renderedCount;

    private ChatTabHud() {}

    // ── Render ────────────────────────────────────────────────────────────────

    /**
     * Рисует полосу вкладок.
     * @param ctx    DrawContext текущего кадра
     * @param mouseX позиция мыши X
     * @param mouseY позиция мыши Y
     * @param chatY  Y-координата верхнего края поля ввода чата (вкладки рисуются над ним)
     * @param chatW  ширина области чата
     * @param chatX  X-координата левого края чата
     */
    public void render(DrawContext ctx, int mouseX, int mouseY,
                       int chatX, int chatY, int chatW) {
        ChatTabManager mgr = ChatTabManager.get();
        if (!mgr.enabled || mgr.floatingMode) return;

        List<ChatTab> tabs = mgr.getTabs();
        if (tabs.isEmpty()) return;

        MinecraftClient mc = MinecraftClient.getInstance();
        TextRenderer    tr = mc.textRenderer;

        int x   = chatX;
        int y   = chatY - TAB_H - 1;
        tabY    = y;
        renderedCount = Math.min(tabs.size(), tabX.length);

        int curX = x;
        for (int i = 0; i < renderedCount; i++) {
            ChatTab tab    = tabs.get(i);
            boolean active = mgr.getActiveIndex() == i;
            boolean hover  = mouseX >= curX && mouseX < curX + tabWidth(tr, tab)
                          && mouseY >= y    && mouseY < y + TAB_H;

            int w = tabWidth(tr, tab);
            tabX[i] = curX;
            tabW[i] = w;

            // Фон вкладки
            int bg = active ? C_BG_ACTIVE : (hover ? C_BG_HOVER : C_BG_INACTIVE);
            ctx.fill(curX, y, curX + w, y + TAB_H, bg);

            // Акцентная полоска сверху для активной
            if (active) {
                ctx.fill(curX, y, curX + w, y + 2, C_ACCENT);
            }

            // Название
            int textColor = active ? C_TEXT_ACTIVE : C_TEXT_MUTED;
            ctx.drawTextWithShadow(tr,
                Text.literal(tab.name).styled(s -> s.withColor(textColor)),
                curX + TAB_PAD_X, y + (TAB_H - 7) / 2 + 1, textColor);

            // Счётчик непрочитанных
            if (tab.unread > 0) {
                String badge   = tab.unread > 99 ? "99+" : String.valueOf(tab.unread);
                int    badgeW  = tr.getWidth(badge) + 4;
                int    badgeX  = curX + w - badgeW - 2;
                int    badgeY  = y + 2;
                ctx.fill(badgeX, badgeY, badgeX + badgeW, badgeY + 9, C_BADGE);
                ctx.drawTextWithShadow(tr,
                    Text.literal(badge).styled(s -> s.withColor(C_BADGE_TEXT)),
                    badgeX + 2, badgeY + 1, C_BADGE_TEXT);
            }

            // Разделитель между вкладками
            if (i < renderedCount - 1) {
                ctx.fill(curX + w, y + 2, curX + w + TAB_GAP, y + TAB_H - 2, C_BORDER_TOP);
            }

            curX += w + TAB_GAP;
        }
    }

    // ── Click handling ────────────────────────────────────────────────────────

    /**
     * Обрабатывает клик мыши. Возвращает true если клик попал по вкладке.
     */
    public boolean onClick(double mouseX, double mouseY) {
        ChatTabManager mgr = ChatTabManager.get();
        if (!mgr.enabled || mgr.floatingMode) return false;

        int mx = (int) mouseX;
        int my = (int) mouseY;

        if (my < tabY || my > tabY + TAB_H) return false;

        for (int i = 0; i < renderedCount; i++) {
            if (mx >= tabX[i] && mx < tabX[i] + tabW[i]) {
                mgr.setActive(i);
                return true;
            }
        }
        return false;
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /** Ширина вкладки = padding + текст + (badge если есть). */
    private int tabWidth(TextRenderer tr, ChatTab tab) {
        int w = TAB_PAD_X * 2 + tr.getWidth(tab.name);
        if (tab.unread > 0) {
            String badge = tab.unread > 99 ? "99+" : String.valueOf(tab.unread);
            w += tr.getWidth(badge) + 6;
        }
        return w;
    }

    /**
     * Возвращает Y верхнего края полосы вкладок.
     * Используется FloatingChatWindow и ChatTabSettingsScreen.
     */
    public int getTabY() { return tabY; }
    public int getTabH() { return TAB_H; }
}
