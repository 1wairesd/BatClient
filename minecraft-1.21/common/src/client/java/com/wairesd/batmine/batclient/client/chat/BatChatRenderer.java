package com.wairesd.batmine.batclient.client.chat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * Собственный рендер чата, визуально идентичный ванильному.
 * Рисует сообщения снизу вверх, фон каждой строки, fade для старых,
 * scrollbar, полосу вкладок сверху.
 *
 * Вызывается из ChatTabHudMixin для каждого окна.
 */
public class BatChatRenderer {

    private static final int   LINE_HEIGHT   = 9;
    private static final int   TAB_H         = 12;
    public  static final int   TITLE_H       = 11;   // высота title bar (заголовок окна)
    private static final int   FADE_TICKS    = 200;   // как в ванили
    private static final int   TAB_PAD       = 5;

    // Цвета вкладок
    private static final int C_TAB_ACTIVE   = 0xEE1A1A1F;
    private static final int C_TAB_INACTIVE = 0x881A1A1F;
    private static final int C_ACCENT       = 0xFFEF4444;
    private static final int C_TAB_TXT_ACT  = 0xFFFFFFFF;
    private static final int C_TAB_TXT_INA  = 0xFF888890;
    private static final int C_BADGE        = 0xFFEF4444;
    // Title bar
    private static final int C_TITLE_BG     = 0xF01A1A1F;
    private static final int C_TITLE_TXT    = 0xFFCCCCCC;

    /**
     * Границы title bar окна (для перетаскивания). Возвращает [x1,y1,x2,y2].
     * Title bar находится над вкладками.
     */
    public static int[] titleBarBounds(ChatWindow win) {
        MinecraftClient mc = MinecraftClient.getInstance();
        int screenH = mc.getWindow().getScaledHeight();
        int winTop  = (screenH - win.y) - (int)(win.height * win.scale);
        int tabsY   = winTop - TAB_H - 1;
        int titleY  = tabsY - TITLE_H;
        return new int[]{ win.x, titleY, win.x + win.width, titleY + TITLE_H };
    }

    // ── Результаты layout для hit-test (заполняются при рендере) ──────────────
    // используется ChatScreenMixin для кликов по вкладкам
    public static class TabHit {
        public ChatWindow window;
        public int index, x, y, w, h;
    }
    public final List<TabHit> tabHits = new ArrayList<>();

    /** Кликабельные строки для копирования + стилей (заполняется при рендере в фокусе). */
    public static class LineHit {
        public ChatMessage msg;
        public int x, y, w, h;      // область строки в экранных координатах
        public OrderedText text;    // содержимое строки (для getStyleAt)
        public int textX;           // X начала текста в экранных координатах
        public double scale;        // масштаб окна
    }
    public final List<LineHit> lineHits = new ArrayList<>();

    private static final BatChatRenderer INSTANCE = new BatChatRenderer();
    public static BatChatRenderer get() { return INSTANCE; }

    // ══════════════════════════════════════════════════════════════════════════
    //  Render всех окон
    // ══════════════════════════════════════════════════════════════════════════
    public void renderAll(DrawContext ctx, int currentTick, boolean focused) {
        tabHits.clear();
        lineHits.clear();
        for (ChatWindow win : ChatManager.get().getWindows()) {
            renderWindow(ctx, win, currentTick, focused);
        }
        // Тост поверх всего чата
        ChatToast.get().render(ctx);
    }

    private void renderWindow(DrawContext ctx, ChatWindow win, int currentTick, boolean focused) {
        MinecraftClient mc = MinecraftClient.getInstance();
        TextRenderer tr    = mc.textRenderer;
        ChatTab tab        = win.getSelectedTab();
        if (tab == null) return;

        double scale = win.scale;

        // Геометрия: win.y — расстояние от НИЗА экрана до нижнего края чата
        int screenH = mc.getWindow().getScaledHeight();
        int winX = win.x;
        int winY = screenH - win.y;   // абсолютный Y нижнего края (снизу экрана)
        int winW = win.width;
        int winH = win.height;

        int lineHeightScaled = (int)(LINE_HEIGHT);
        int maxLines = Math.max(1, (int)(winH / (LINE_HEIGHT * scale)));

        // ── Собираем видимые строки (с переносом длинных) ─────────────────────
        List<RenderedLine> lines = buildLines(win, tab, tr);
        int total = lines.size();

        tab.scroll = MathHelper.clamp(tab.scroll, 0, Math.max(0, total - maxLines));

        // ── Рисуем строки (снизу вверх) ───────────────────────────────────────
        ctx.getMatrices().pushMatrix();
        ctx.getMatrices().scale((float) scale, (float) scale);

        // рабочие координаты в "scaled space"
        float sx = (float)(winX / scale);
        float sBottom = (float)(winY / scale);   // нижняя граница (Y последней строки)
        float sw = (float)(winW / scale);

        int bgOpacityBase = (int)(mc.options.getTextBackgroundOpacity().getValue() * 255) << 24;
        double textOpacityOpt = mc.options.getChatOpacity().getValue() * 0.9 + 0.1;

        // Когда чат в фокусе — заливаем фоном ВСЮ область окна (как окно),
        // а не только под строками. В расфокусе — ванильное поведение (фон под строками).
        if (focused) {
            int baseAlpha = (bgOpacityBase >>> 24) & 0xFF;
            int fullBg = (baseAlpha << 24);
            int topY = (int)(sBottom - maxLines * LINE_HEIGHT);
            ctx.fill((int) sx, topY, (int)(sx + sw), (int) sBottom, fullBg);
        }

        ChatManager cfg = ChatManager.get();
        long now = System.currentTimeMillis();

        int shown = 0;
        for (int i = 0; i < maxLines && (i + tab.scroll) < total; i++) {
            RenderedLine rl = lines.get(total - 1 - i - tab.scroll);

            // fade
            int ticksLived = currentTick - rl.addedTick;
            double fade;
            if (focused) {
                fade = 1.0;
            } else {
                if (ticksLived >= FADE_TICKS) continue;
                fade = getFade(ticksLived);
            }

            // ── Плавное появление: смещение по Y + доп. прозрачность ──────────
            float appearOffset = 0f;
            double appearFade  = 1.0;
            if (cfg.smoothAppear) {
                long age = now - rl.msg.appearMillis;
                if (age < 200) {
                    double t = age / 200.0;          // 0..1
                    double ease = 1.0 - Math.pow(1.0 - t, 3); // easeOutCubic
                    appearOffset = (float)((1.0 - ease) * LINE_HEIGHT); // сдвиг снизу вверх
                    appearFade   = ease;
                }
            }

            int lineY = (int)(sBottom - (i + 1) * LINE_HEIGHT + appearOffset);

            double effFade = fade * appearFade;

            // Фон строки — только в расфокусе (в фокусе залита вся область)
            if (!focused) {
                int bgAlpha = (int)(((bgOpacityBase >>> 24) & 0xFF) * effFade);
                int bg = (bgAlpha << 24);
                ctx.fill((int) sx, lineY, (int)(sx + sw), lineY + LINE_HEIGHT, bg);
            }

            // Ping-подсветка: красноватый фон под упомянутым сообщением
            if (rl.msg.pinged) {
                int pingAlpha = (int)(0x33 * effFade);
                ctx.fill((int) sx, lineY, (int)(sx + sw), lineY + LINE_HEIGHT,
                    (pingAlpha << 24) | 0xEF4444);
            }

            int textAlpha = (int)(255 * effFade * textOpacityOpt);
            if (textAlpha < 4) { shown++; continue; }
            int color = 0xFFFFFF | (textAlpha << 24);

            int textX = (int)(sx + 1);

            // Timestamp — префикс только на первой строке сообщения
            if (cfg.showTimestamps && rl.firstLine) {
                String ts = "[" + rl.msg.timestamp(cfg.timestampFormat) + "] ";
                int tsColor = (textAlpha << 24) | 0xAAAAAA;
                ctx.drawTextWithShadow(tr, ts, textX, lineY + 1, tsColor);
                textX += tr.getWidth(ts);
            }

            ctx.drawTextWithShadow(tr, rl.text, textX, lineY + 1, color);

            // Счётчик стака (xN) — на первой строке, серым, после текста
            if (rl.firstLine && rl.msg.stackCount > 1) {
                int lineW = tr.getWidth(rl.text);
                String cnt = " §7(x" + rl.msg.stackCount + ")";
                int cntColor = (textAlpha << 24) | 0xAAAAAA;
                ctx.drawTextWithShadow(tr, cnt, textX + lineW, lineY + 1, cntColor);
            }

            // Регистрируем кликабельную область строки (копирование + стили)
            if (focused) {
                LineHit lh = new LineHit();
                lh.msg   = rl.msg;
                lh.x     = (int)(sx * scale);
                lh.y     = (int)(lineY * scale);
                lh.w     = (int)(sw * scale);
                lh.h     = (int)(LINE_HEIGHT * scale);
                lh.text  = rl.text;
                lh.textX = (int)(textX * scale);
                lh.scale = scale;
                lineHits.add(lh);
            }

            shown++;
        }

        // ── Scrollbar ─────────────────────────────────────────────────────────
        if (focused && total > maxLines) {
            int barX = (int)(sx + sw);
            int areaTop = (int)(sBottom - maxLines * LINE_HEIGHT);
            int areaH = maxLines * LINE_HEIGHT;
            int knobH = Math.max(8, areaH * maxLines / total);
            int knobY = areaTop + (areaH - knobH) * (total - maxLines - tab.scroll)
                        / Math.max(1, total - maxLines);
            ctx.fill(barX, areaTop, barX + 2, areaTop + areaH, 0x33FFFFFF);
            ctx.fill(barX, knobY, barX + 2, knobY + knobH, 0x88FFFFFF);
        }

        ctx.getMatrices().popMatrix();

        // ── Вкладки (только когда фокус — как панель управления) ──────────────
        if (focused) {
            renderTabs(ctx, win, tr);
        }
    }

    // ── Вкладки над окном ──────────────────────────────────────────────────────
    private void renderTabs(DrawContext ctx, ChatWindow win, TextRenderer tr) {
        MinecraftClient mc = MinecraftClient.getInstance();
        int screenH = mc.getWindow().getScaledHeight();
        int winTop  = (screenH - win.y) - (int)(win.height * win.scale);
        int tabsY = winTop - TAB_H - 1;

        // ── Title bar (заголовок окна — как в Windows) ────────────────────────
        int titleY = tabsY - TITLE_H;
        ctx.fill(win.x, titleY, win.x + win.width, titleY + TITLE_H, C_TITLE_BG);
        // акцентная полоска сверху
        ctx.fill(win.x, titleY, win.x + win.width, titleY + 1, C_ACCENT);
        // иконка перетаскивания (⠿ точки) слева
        ctx.drawTextWithShadow(tr, Text.literal("⣿").styled(s -> s.withColor(0xFF666670)),
            win.x + 3, titleY + 2, 0xFF666670);
        // имя окна по центру
        ctx.drawTextWithShadow(tr,
            Text.literal(win.name).styled(s -> s.withColor(C_TITLE_TXT)),
            win.x + 12, titleY + 2, C_TITLE_TXT);

        int curX  = win.x;

        for (int i = 0; i < win.tabs.size(); i++) {
            ChatTab t = win.tabs.get(i);
            boolean active = win.selectedTab == i;
            int w = TAB_PAD * 2 + tr.getWidth(t.name)
                  + (t.unread > 0 ? tr.getWidth(String.valueOf(t.unread)) + 6 : 0);

            // фон
            ctx.fill(curX, tabsY, curX + w, tabsY + TAB_H, active ? C_TAB_ACTIVE : C_TAB_INACTIVE);
            if (active) ctx.fill(curX, tabsY, curX + w, tabsY + 1, C_ACCENT);

            int txtColor = active ? C_TAB_TXT_ACT : C_TAB_TXT_INA;
            ctx.drawTextWithShadow(tr, Text.literal(t.name).styled(s -> s.withColor(txtColor)),
                curX + TAB_PAD, tabsY + (TAB_H - 7) / 2, txtColor);

            // бейджик непрочитанных
            if (t.unread > 0) {
                String badge = t.unread > 99 ? "99+" : String.valueOf(t.unread);
                int bw = tr.getWidth(badge) + 4;
                int bx = curX + w - bw - 2;
                ctx.fill(bx, tabsY + 1, bx + bw, tabsY + 9, C_BADGE);
                ctx.drawTextWithShadow(tr, Text.literal(badge), bx + 2, tabsY + 1, 0xFFFFFFFF);
            }

            // регистрируем hit-box
            TabHit hit = new TabHit();
            hit.window = win; hit.index = i; hit.x = curX; hit.y = tabsY; hit.w = w; hit.h = TAB_H;
            tabHits.add(hit);

            curX += w + 2;
        }
    }

    // ── Построение строк (с переносом длинных сообщений) ──────────────────────
    private List<RenderedLine> buildLines(ChatWindow win, ChatTab tab, TextRenderer tr) {
        List<RenderedLine> result = new ArrayList<>();
        ChatManager cfg = ChatManager.get();

        // Доступная ширина в scaled-пространстве:
        //  -1 отступ текста слева, -4 под скроллбар/паддинг справа
        int wrapW = (int)(win.width / win.scale) - 5;

        // Если включены timestamps — резервируем место под префикс на первой строке
        int tsW = 0;
        if (cfg.showTimestamps) {
            tsW = tr.getWidth("[00:00] ");
        }

        if (wrapW < 20) wrapW = 20;

        for (ChatMessage msg : tab.messages) {
            // Первую строку переносим по (wrapW - tsW), остальные по wrapW.
            // Прощё: переносим всё по (wrapW - tsW) чтобы гарантированно влезло с префиксом.
            int effW = Math.max(20, wrapW - tsW);
            List<OrderedText> wrapped = tr.wrapLines(msg.text, effW);
            boolean first = true;
            for (OrderedText ot : wrapped) {
                result.add(new RenderedLine(ot, msg.addedTick, msg, first));
                first = false;
            }
        }
        return result;
    }

    private static double getFade(int ticksLived) {
        double d = ticksLived / (double) FADE_TICKS;
        d = 1.0 - d;
        d *= 10.0;
        d = MathHelper.clamp(d, 0.0, 1.0);
        return d * d;
    }

    /**
     * Копирование: клик по строке копирует её текст в буфер обмена.
     * Возвращает true если попали по строке.
     */
    public boolean handleCopyClick(double mouseX, double mouseY) {
        ChatManager cfg = ChatManager.get();
        if (!cfg.copyEnabled) return false;
        for (LineHit lh : lineHits) {
            if (mouseX >= lh.x && mouseX < lh.x + lh.w
             && mouseY >= lh.y && mouseY < lh.y + lh.h) {
                MinecraftClient mc = MinecraftClient.getInstance();
                mc.keyboard.setClipboard(lh.msg.plain());
                // Кастомный тост вместо actionbar
                ChatToast.get().show("✔ Скопировано в буфер");
                return true;
            }
        }
        return false;
    }

    /**
     * Определяет Style под курсором версионно-независимым способом:
     * проходим по символам OrderedText, накапливаем ширину, находим символ
     * под курсором и возвращаем его стиль.
     */
    public net.minecraft.text.Style getStyleAt(double mouseX, double mouseY) {
        MinecraftClient mc = MinecraftClient.getInstance();
        TextRenderer tr = mc.textRenderer;
        for (LineHit lh : lineHits) {
            if (mouseX >= lh.x && mouseX < lh.x + lh.w
             && mouseY >= lh.y && mouseY < lh.y + lh.h) {
                int targetX = (int)((mouseX - lh.textX) / lh.scale);
                net.minecraft.text.Style st = targetX < 0 ? null : styleAtOffset(tr, lh.text, targetX);
                org.slf4j.LoggerFactory.getLogger("BatClient/ClickDBG")
                    .info("[getStyleAt] hit line, targetX={} style={}", targetX, st);
                return st;
            }
        }
        org.slf4j.LoggerFactory.getLogger("BatClient/ClickDBG")
            .info("[getStyleAt] no line under cursor ({},{}), lineHits={}",
                (int)mouseX, (int)mouseY, lineHits.size());
        return null;
    }

    /** Проходит по символам OrderedText, ищет стиль на позиции targetX (px). */
    private static net.minecraft.text.Style styleAtOffset(TextRenderer tr,
            OrderedText text, int targetX) {
        // accept(index, style, codePoint) вызывается для каждого глифа по порядку
        net.minecraft.text.Style[] found = { null };
        float[] widthAcc = { 0f };
        text.accept((index, style, codePoint) -> {
            float w = tr.getWidth(net.minecraft.text.Text.literal(
                new String(Character.toChars(codePoint))).setStyle(style));
            if (targetX >= widthAcc[0] && targetX < widthAcc[0] + w) {
                found[0] = style;
                return false; // прекращаем обход
            }
            widthAcc[0] += w;
            return true;
        });
        return found[0];
    }

    /**
     * Хук обработки клика по стилю. Реализуется версионным модулем (mc12111)
     * который вызывает нативный Screen.handleClickEvent без рефлексии.
     * Принимает Style, возвращает true если клик обработан.
     */
    public interface StyleClickHandler {
        boolean handle(net.minecraft.text.Style style);
    }
    private StyleClickHandler styleClickHandler = null;
    public void setStyleClickHandler(StyleClickHandler h) { this.styleClickHandler = h; }

    /**
     * Обрабатывает клик по стилю (ссылка/команда).
     * Возвращает true если под курсором был кликабельный стиль.
     */
    public boolean handleStyleClick(double mouseX, double mouseY) {
        net.minecraft.text.Style style;
        try {
            style = getStyleAt(mouseX, mouseY);
        } catch (Throwable t) {
            return false;
        }
        if (style == null) return false;
        if (styleClickHandler == null) {
            org.slf4j.LoggerFactory.getLogger("BatClient/ClickDBG")
                .warn("[handleStyleClick] styleClickHandler НЕ установлен!");
            return false;
        }
        boolean handled = styleClickHandler.handle(style);
        org.slf4j.LoggerFactory.getLogger("BatClient/ClickDBG")
            .info("[handleStyleClick] handled={}", handled);
        return handled;
    }

    /** Рисует hover-подсказку (tooltip ссылки/предмета) под курсором. */
    public void renderHover(DrawContext ctx, double mouseX, double mouseY) {
        try {
            net.minecraft.text.Style style = getStyleAt(mouseX, mouseY);
            if (style != null) {
                MinecraftClient mc = MinecraftClient.getInstance();
                ctx.drawHoverEvent(mc.textRenderer, style, (int) mouseX, (int) mouseY);
            }
        } catch (Throwable ignored) {
            // версионные различия API — hover не критичен
        }
    }

    // ── Хелпер: щёлкнули по вкладке? ──────────────────────────────────────────
    public boolean handleTabClick(double mouseX, double mouseY) {
        for (TabHit h : tabHits) {
            if (mouseX >= h.x && mouseX < h.x + h.w && mouseY >= h.y && mouseY < h.y + h.h) {
                h.window.setSelectedTab(h.index);
                ChatManager.get().save();
                return true;
            }
        }
        return false;
    }

    private record RenderedLine(OrderedText text, int addedTick, ChatMessage msg, boolean firstLine) {}
}
