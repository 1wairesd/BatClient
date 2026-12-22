package com.wairesd.batmine.batclient.client.chat;

import com.wairesd.batmine.batclient.core.chat.ChatGeometry;
import com.wairesd.batmine.batclient.core.chat.ChatLineCache;
import com.wairesd.batmine.batclient.core.chat.ChatMessage;
import com.wairesd.batmine.batclient.core.chat.ChatTab;
import com.wairesd.batmine.batclient.core.chat.ChatWindow;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

/**
 * Собственный рендер чата, визуально идентичный ванильному.
 * Рисует сообщения снизу вверх, фон каждой строки, fade для старых,
 * scrollbar, полосу вкладок сверху.
 *
 * Вызывается из ChatTabHudMixin для каждого окна.
 */
public class BatChatRenderer {

    private static final int   LINE_HEIGHT   = 9;
    // Единая строка-шапка: имя окна + вкладки в одном ряду.
    private static final int   HEADER_H      = 12;   // высота объединённой шапки
    public  static final int   TITLE_H       = HEADER_H; // зона захвата окна при перетаскивании
    private static final int   FADE_TICKS    = 200;   // как в ванили
    private static final int   TAB_PAD       = 6;

    // Цвета — приглушённые, один акцент-сигнал (индикатор под активной вкладкой)
    private static final int C_HEADER_BG    = 0xB8141416;  // ~72% фон шапки
    private static final int C_ACCENT       = 0xE6EF4444;  // индикатор активной вкладки
    private static final int C_NAME_TXT     = 0xFF5A5A62;  // имя окна — приглушённое
    private static final int C_TAB_TXT_ACT  = 0xFFECECF0;  // активная вкладка
    private static final int C_TAB_TXT_INA  = 0xFF6F6F78;  // неактивная вкладка
    private static final int C_BADGE        = 0xFFEF4444;
    private static final int C_ACCENT_IND_H = 2;           // толщина индикатора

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
        public FormattedCharSequence text;    // содержимое строки (для getStyleAt)
        public int textX;           // X начала текста в экранных координатах
        public double scale;        // масштаб окна
    }
    public final List<LineHit> lineHits = new ArrayList<>();

    private static final BatChatRenderer INSTANCE = new BatChatRenderer();
    public static BatChatRenderer get() { return INSTANCE; }

    /**
     * Кеш разобранных строк на вкладку (§13). Перенос зависит только от содержимого
     * ленты, ширины и шрифта: прокрутка, тик и подсветка на него не влияют. До C7
     * {@code Font.split} вызывался на каждое сообщение буфера каждый кадр.
     */
    private final ChatLineCache<List<RenderedLine>> lineCache = new ChatLineCache<>();

    // Мемо последнего hover-стиля: он зависит только от сообщения и X внутри него (§13).
    private Object styleSource;
    private int styleTargetX;
    private Style styleResult;
    private boolean styleComputed;

    // ══════════════════════════════════════════════════════════════════════════
    //  Жизненный цикл кешированного состояния
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Забыть посчитанное: в новом мире компоненты прежнего не действительны (§13).
     * Вызывается из {@code RenderCaches.reset()} на входе и выходе из мира.
     */
    public void reset() {
        lineCache.clear();
        tabHits.clear();
        lineHits.clear();
        styleSource = null;
        styleResult = null;
        styleComputed = false;
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  Render всех окон
    // ══════════════════════════════════════════════════════════════════════════
    public void renderAll(GuiGraphicsExtractor ctx, int currentTick, boolean focused) {
        tabHits.clear();
        lineHits.clear();
        ChatManager mgr = ChatManager.get();
        Minecraft mc = Minecraft.getInstance();
        // Старые конфиги: окно у правого/верхнего края запоминается привязанным к нему,
        // чтобы при растягивании окна игры не уезжать в середину экрана.
        mgr.adoptEdgeAnchors(mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
        for (ChatWindow win : mgr.getWindows()) {
            renderWindow(ctx, win, currentTick, focused);
        }
        // Тост поверх всего чата
        ChatToast.get().render(ctx);
    }

    private void renderWindow(GuiGraphicsExtractor ctx, ChatWindow win, int currentTick, boolean focused) {
        Minecraft mc = Minecraft.getInstance();
        Font tr    = mc.font;
        ChatTab tab        = win.getSelectedTab();
        if (tab == null) return;

        // Окно прижимается к границам экрана; сохранённые win.x/y/width/height не трогаем.
        int screenH = mc.getWindow().getGuiScaledHeight();
        int screenW = mc.getWindow().getGuiScaledWidth();
        ChatGeometry.Placement place = ChatGeometry.place(win, screenW, screenH);

        double scale = place.scale();

        // Геометрия: окно прижимается к экрану, не меняя сохранённых значений (ChatGeometry.place)
        int winX = place.x();
        int winY = place.bottom(screenH);   // абсолютный Y нижнего края (снизу экрана)
        int winW = place.width();
        int winH = place.height();

        int lineHeightScaled = (int)(LINE_HEIGHT);
        int maxLines = Math.max(1, (int)(winH / (LINE_HEIGHT * scale)));

        // ── Собираем видимые строки (с переносом длинных) ─────────────────────
        List<RenderedLine> lines = buildLines(tab, tr, place.textWidth());
        int total = lines.size();

        tab.scroll = Mth.clamp(tab.scroll, 0, Math.max(0, total - maxLines));

        // ── Рисуем строки (снизу вверх) ───────────────────────────────────────
        ctx.pose().pushMatrix();
        ctx.pose().scale((float) scale, (float) scale);

        // рабочие координаты в "scaled space"
        float sx = (float)(winX / scale);
        float sBottom = (float)(winY / scale);   // нижняя граница (Y последней строки)
        float sw = (float)(winW / scale);

        int bgOpacityBase = (int)(mc.options.textBackgroundOpacity().get() * 255) << 24;
        double textOpacityOpt = mc.options.chatOpacity().get() * 0.9 + 0.1;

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
                ctx.text(tr, ts, textX, lineY + 1, tsColor);
                textX += tr.width(ts);
            }

            ctx.text(tr, rl.text, textX, lineY + 1, color);

            // Счётчик стака (xN) — на первой строке, серым, после текста
            if (rl.firstLine && rl.msg.stackCount > 1) {
                int lineW = tr.width(rl.text);
                String cnt = " §7(x" + rl.msg.stackCount + ")";
                int cntColor = (textAlpha << 24) | 0xAAAAAA;
                ctx.text(tr, cnt, textX + lineW, lineY + 1, cntColor);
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

        ctx.pose().popMatrix();

        // ── Вкладки (только когда фокус — как панель управления) ──────────────
        if (focused) {
            renderTabs(ctx, win, place, screenH, tr);
        }
    }

    // ── Единая шапка над окном: имя окна + вкладки в одном ряду ────────────────
    private void renderTabs(GuiGraphicsExtractor ctx, ChatWindow win, ChatGeometry.Placement place,
                            int screenH, Font tr) {
        int headerX = place.x();
        int headerRight = place.x() + place.width();
        int headerY = place.headerTop(screenH, HEADER_H);

        // Фон одной полупрозрачной полосой на всю ширину окна.
        ctx.fill(headerX, headerY, headerRight, headerY + HEADER_H, C_HEADER_BG);

        int textY = headerY + (HEADER_H - 7) / 2 + 1;

        // Имя окна слева с приглушённой иконкой перетаскивания. В узком окне
        // обрезается, чтобы не вылезать за шапку и оставить место вкладкам.
        String namePrefix = fitToWidth(tr, "⋮ " + win.name, nameMaxWidth(place.width()));
        if (!namePrefix.isEmpty()) {
            ctx.text(tr, Component.literal(namePrefix).withStyle(s -> s.withColor(C_NAME_TXT)),
                headerX + 4, textY, C_NAME_TXT, false);
        }

        // Вкладки идут после имени; что не влезло в ширину окна —
        // прокручивается колесом над шапкой (scrollTabs), лишнее не рисуется.
        int stripX = tabsStripX(tr, place, namePrefix);
        ChatGeometry.TabStrip strip = ChatGeometry.tabStrip(tabWidths(win, tr), stripX,
                headerRight, win.selectedTab, win.tabScroll);
        if (strip.hiddenLeft()) {
            ctx.text(tr, Component.literal("…"), headerX + 2, textY, C_NAME_TXT, false);
        }
        if (strip.hiddenRight()) {
            ctx.text(tr, Component.literal("…"), headerRight - ChatGeometry.TAB_ELLIPSIS + 2, textY, C_NAME_TXT, false);
        }

        int curX = strip.startX();
        for (int i = strip.first(); i < strip.end(); i++) {
            ChatTab t = win.tabs.get(i);
            boolean active = win.selectedTab == i;

            String badge = t.unread > 0 ? (t.unread > 99 ? "99+" : String.valueOf(t.unread)) : null;

            int labelW  = tr.width(t.name);
            // Бейдж-пилл: 4px зазор после лейбла + ширина цифры + 4px внутренние поля.
            int badgeGap = 4;
            int badgePillW = badge != null ? tr.width(badge) + 4 : 0;
            int badgeW = badge != null ? badgeGap + badgePillW : 0;
            int w = TAB_PAD * 2 + labelW + badgeW;
            // Последняя вкладка в совсем узком окне обрезается по правой границе.
            int drawW = Math.min(w, headerRight - curX);
            if (drawW <= 0) break;

            // Текст вкладки (без своей заливки — фон общий).
            int txtColor = active ? C_TAB_TXT_ACT : C_TAB_TXT_INA;
            if (drawW >= w) {
                ctx.text(tr, Component.literal(t.name).withStyle(s -> s.withColor(txtColor)),
                    curX + TAB_PAD, textY, txtColor, false);

                // Бейджик непрочитанных — СРАЗУ после названия, вплотную к своей вкладке,
                // компактным красным пиллом, чтобы было ясно к какой вкладке относится.
                if (badge != null) {
                    int bx = curX + TAB_PAD + labelW + badgeGap;
                    int by = headerY + 2;
                    int bh = HEADER_H - 4;
                    ctx.fill(bx, by, bx + badgePillW, by + bh, C_BADGE);
                    ctx.text(tr, Component.literal(badge), bx + 2, headerY + 3, 0xFFFFFFFF, false);
                }
            } else {
                String label = fitToWidth(tr, t.name, drawW - TAB_PAD * 2);
                if (!label.isEmpty()) {
                    ctx.text(tr, Component.literal(label).withStyle(s -> s.withColor(txtColor)),
                        curX + TAB_PAD, textY, txtColor, false);
                }
            }

            // Единственный акцент: тонкий индикатор под всей вкладкой (лейбл + бейдж).
            if (active) {
                int indEnd = Math.min(curX + TAB_PAD + labelW + badgeW, headerRight);
                ctx.fill(curX + TAB_PAD, headerY + HEADER_H - C_ACCENT_IND_H,
                         indEnd, headerY + HEADER_H, C_ACCENT);
            }

            // Hit-box только для реально нарисованной части вкладки.
            TabHit hit = new TabHit();
            hit.window = win; hit.index = i; hit.x = curX; hit.y = headerY; hit.w = drawW; hit.h = HEADER_H;
            tabHits.add(hit);

            curX += w + ChatGeometry.TAB_GAP;
        }
    }

    /**
     * Прокрутка полосы вкладок в шапке колесом мыши.
     *
     * <p>{@code dir > 0} — к следующим вкладкам, {@code dir < 0} — к предыдущим.
     * Состояние живёт в {@link ChatWindow#tabScroll} (runtime-поле, в JSON не
     * попадает); если все вкладки помещаются в окно, прокрутка сбрасывается.</p>
     *
     * @return true, если полоса вкладок действительно сдвинулась
     */
    public boolean scrollTabs(ChatWindow win, int dir) {
        if (win.tabs.isEmpty()) return false;
        Minecraft mc = Minecraft.getInstance();
        Font tr = mc.font;
        ChatGeometry.Placement place = ChatGeometry.place(win,
                mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
        int stripX = tabsStripX(tr, place, fitToWidth(tr, "⋮ " + win.name, nameMaxWidth(place.width())));
        ChatGeometry.TabStrip strip = ChatGeometry.tabStrip(tabWidths(win, tr), stripX,
                place.x() + place.width(), win.selectedTab, win.tabScroll);
        if (!strip.hiddenLeft() && !strip.hiddenRight()) {
            win.tabScroll = 0;
            return false;
        }
        // Раскладка могла сдвинуть начало к активной вкладке — фиксируем фактическое.
        int from = strip.first();
        int next = Math.max(0, Math.min(win.tabs.size() - 1, from + dir));
        win.tabScroll = next;
        return next != from;
    }

    /** Ширина каждой вкладки в шапке (без зазора) — для раскладки полосы. */
    private int[] tabWidths(ChatWindow win, Font tr) {
        int[] widths = new int[win.tabs.size()];
        for (int i = 0; i < widths.length; i++) {
            ChatTab t = win.tabs.get(i);
            String badge = t.unread > 0 ? (t.unread > 99 ? "99+" : String.valueOf(t.unread)) : null;
            int badgeW = badge != null ? 4 + tr.width(badge) + 4 : 0;
            widths[i] = TAB_PAD * 2 + tr.width(t.name) + badgeW;
        }
        return widths;
    }

    /** Сколько пикселей шапки отведено под имя окна (не больше трети ширины). */
    private static int nameMaxWidth(int windowWidth) {
        return Math.max(0, (windowWidth - 8) / 3);
    }

    /** X, с которого начинается полоса вкладок (после имени окна). */
    private static int tabsStripX(Font tr, ChatGeometry.Placement place, String namePrefix) {
        return place.x() + 4 + (namePrefix.isEmpty() ? 0 : tr.width(namePrefix) + 10);
    }

    /** Обрезает строку многоточием, чтобы она уместилась в {@code maxWidth}. */
    private static String fitToWidth(Font tr, String text, int maxWidth) {
        if (maxWidth <= 0) return "";
        if (tr.width(text) <= maxWidth) return text;
        String ellipsis = "…";
        int ellipsisW = tr.width(ellipsis);
        if (ellipsisW > maxWidth) return "";
        int lo = 0, hi = text.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (tr.width(text.substring(0, mid)) + ellipsisW <= maxWidth) lo = mid;
            else hi = mid - 1;
        }
        // Не разрезаем суррогатную пару посреди символа.
        if (lo > 0 && Character.isHighSurrogate(text.charAt(lo - 1))) lo--;
        return lo == 0 ? ellipsis : text.substring(0, lo) + ellipsis;
    }

    // ── Построение строк (с переносом длинных сообщений) ──────────────────────
    private List<RenderedLine> buildLines(ChatTab tab, Font tr, int textW) {
        ChatManager cfg = ChatManager.get();

        // Ширина в scaled-пространстве приходит из подгонки окна под экран
        // (ChatGeometry.Placement#textWidth); резерв под префикс времени — как раньше.
        int tsW   = cfg.showTimestamps ? tr.width("[00:00] ") : 0;
        // Шрифт живёт вне вкладки: после перезагрузки ресурсов перенос считается заново.
        int fontStamp = System.identityHashCode(tr);

        List<RenderedLine> cached = lineCache.lines(tab, textW, tsW, fontStamp);
        if (cached != null) return cached;

        List<RenderedLine> result = new ArrayList<>();
        int effW = ChatGeometry.messageWidth(textW, tsW);

        for (ChatMessage msg : tab.messages) {
            // Единственное место, где ядровое сообщение снова становится Minecraft-компонентом.
            List<FormattedCharSequence> wrapped = tr.split((Component) msg.rich, effW);
            if (wrapped.isEmpty()) {
                // Пустое сообщение (сервер шлёт пустые строки для отступов) —
                // добавляем одну пустую строку, как в ванильном чате.
                result.add(new RenderedLine(FormattedCharSequence.EMPTY, msg.addedTick, msg, true));
            } else {
                boolean first = true;
                for (FormattedCharSequence ot : wrapped) {
                    result.add(new RenderedLine(ot, msg.addedTick, msg, first));
                    first = false;
                }
            }
        }
        // Лента пересобрана — замеры X внутри прежних строк больше не действительны.
        styleComputed = false;
        lineCache.remember(tab, textW, tsW, fontStamp, result);
        return result;
    }

    private static double getFade(int ticksLived) {
        double d = ticksLived / (double) FADE_TICKS;
        d = 1.0 - d;
        d *= 10.0;
        d = Mth.clamp(d, 0.0, 1.0);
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
            if (ChatGeometry.hit(lh.x, lh.y, lh.w, lh.h, mouseX, mouseY)) {
                Minecraft mc = Minecraft.getInstance();
                mc.keyboardHandler.setClipboard(lh.msg.plain());
                // Кастомный тост вместо actionbar
                ChatToast.get().show("✔ Скопировано в буфер");
                return true;
            }
        }
        return false;
    }

    /**
     * Определяет Style под курсором.
     *
     * <p>Меряем позицию внутри самой визуальной строки ({@link LineHit#text}), а не
     * внутри всего сообщения. Прежний путь — обход {@code toFlatList} всего компонента
     * со смещением {@code leadWidth} — давал накопленный сдвиг: ширина строки
     * считается со стилями (жирный/курсив шире), а плоский обход мерил символы
     * через {@code Font.width(String)} без стиля, плюс {@code Font.split} режет
     * длинные строки на пробелах. Ошибки складывались по мере роста числа строк —
     * тем сильнее, чем больше флагов в сообщении (WorldGuard {@code /rg region info}).
     * 26.3: {@code FormattedCharSequence.accept} отдаёт настоящий {@link Style}
     * (не id), поэтому идём по строке так же, как в ветке 1.21.</p>
     */
    public net.minecraft.network.chat.Style getStyleAt(double mouseX, double mouseY) {
        Minecraft mc = Minecraft.getInstance();
        Font tr = mc.font;
        for (LineHit lh : lineHits) {
            if (ChatGeometry.hit(lh.x, lh.y, lh.w, lh.h, mouseX, mouseY)) {
                int targetX = (int)((mouseX - lh.textX) / lh.scale);
                if (targetX < 0) return null;
                // Строка и X не изменились — ответ тот же: пока курсор стоит, идём
                // по символам один раз, а не каждый кадр (§13).
                FormattedCharSequence source = lh.text;
                if (styleComputed && styleSource == source && styleTargetX == targetX) {
                    return styleResult;
                }
                Style style = styleAtWidth(tr, source, targetX);
                styleSource   = source;
                styleTargetX  = targetX;
                styleResult   = style;
                styleComputed = true;
                return style;
            }
        }
        return null;
    }

    /** Стиль символа, на который приходится X-смещение targetX внутри строки. */
    private static Style styleAtWidth(Font tr, FormattedCharSequence text, int targetX) {
        if (targetX < 0) return null;
        float[] acc = { 0f };
        Style[] result = { null };
        // Замер с учётом стиля символа (жирный/курсив шире) — та же метрика, что и у
        // Font.split, поэтому позиция не расходится с тем, что реально нарисовано.
        text.accept((index, style, codePoint) -> {
            acc[0] += tr.width(FormattedCharSequence.codepoint(codePoint, style));
            if (acc[0] > targetX) {
                result[0] = style;
                return false;
            }
            return true;
        });
        return result[0];
    }

    /**
     * Хук обработки клика по стилю. Реализуется версионным модулем (mc12111)
     * который вызывает нативный Screen.handleClickEvent без рефлексии.
     * Принимает Style, возвращает true если клик обработан.
     */
    public interface StyleClickHandler {
        boolean handle(net.minecraft.network.chat.Style style);
    }
    private StyleClickHandler styleClickHandler = null;
    public void setStyleClickHandler(StyleClickHandler h) { this.styleClickHandler = h; }

    /**
     * Обрабатывает клик по стилю (ссылка/команда).
     * Возвращает true если под курсором был кликабельный стиль.
     */
    public boolean handleStyleClick(double mouseX, double mouseY) {
        net.minecraft.network.chat.Style style;
        try {
            style = getStyleAt(mouseX, mouseY);
        } catch (Throwable t) {
            return false;
        }
        if (style == null) return false;
        if (styleClickHandler == null) return false;
        return styleClickHandler.handle(style);
    }

    /** Рисует hover-подсказку (tooltip ссылки/предмета) под курсором. */
    public void renderHover(GuiGraphicsExtractor ctx, double mouseX, double mouseY) {
        try {
            net.minecraft.network.chat.Style style = getStyleAt(mouseX, mouseY);
            if (style == null) return;
            net.minecraft.network.chat.HoverEvent hover = style.getHoverEvent();
            // 26.3: renderComponentHoverEffect убран — показываем только текстовый
            // hover (ссылки/команды), он и используется в чате BatMine.
            if (hover instanceof net.minecraft.network.chat.HoverEvent.ShowText showText) {
                // Перегрутка setTooltipForNextFrame(Component, ...) не разбивает текст
                // по переносам — заворачивает компонент в одну визуальную строку
                // (getVisualOrderText), и многострочный hover (как в чатах ChatPlus)
                // слипается в одну строку. Разбиваем так же, как это делает ванильный
                // GuiGraphicsExtractor#componentHoverEffect: Font.split сам режет по
                // '\n' и переносит по ширине.
                Minecraft mc = Minecraft.getInstance();
                List<FormattedCharSequence> lines =
                    mc.font.split(showText.value(), Math.max(ctx.guiWidth() / 2, 200));
                ctx.setTooltipForNextFrame(mc.font, lines, (int) mouseX, (int) mouseY);
            }
        } catch (Throwable ignored) {
            // версионные различия API — hover не критичен
        }
    }

    // ── Хелпер: щёлкнули по вкладке? ──────────────────────────────────────────
    /**
     * Вкладка под курсором либо {@code null}.
     *
     * <p>Только вопрос геометрии: выбор вкладки и сохранение конфига делает
     * {@code ChatManager.selectTab(...)} — рендер не владеет жизненным циклом чата.</p>
     */
    public TabHit tabAt(double mouseX, double mouseY) {
        for (TabHit h : tabHits) {
            if (ChatGeometry.hit(h.x, h.y, h.w, h.h, mouseX, mouseY)) return h;
        }
        return null;
    }

    /** Одна визуальная строка сообщения (после переноса). Поля открыты — доступ как к полям. */
    private static final class RenderedLine {
        final FormattedCharSequence text;
        final int addedTick;
        final ChatMessage msg;
        final boolean firstLine;

        RenderedLine(FormattedCharSequence text, int addedTick, ChatMessage msg,
                     boolean firstLine) {
            this.text      = text;
            this.addedTick = addedTick;
            this.msg       = msg;
            this.firstLine = firstLine;
        }
    }
}
