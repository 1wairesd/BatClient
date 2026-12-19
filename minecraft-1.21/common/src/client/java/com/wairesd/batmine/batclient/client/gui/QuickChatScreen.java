package com.wairesd.batmine.batclient.client.gui;

import com.wairesd.batmine.batclient.client.BatClientConfig;
import com.wairesd.batmine.batclient.client.BindCodec;
import com.wairesd.batmine.batclient.core.quickchat.BindCode;
import com.wairesd.batmine.batclient.core.quickchat.QuickChatBind;
import com.wairesd.batmine.batclient.core.quickchat.QuickChatBinds;
import com.wairesd.batmine.batclient.core.quickchat.QuickChatConflicts;
import com.wairesd.batmine.batclient.core.quickchat.QuickChatFilter;
import com.wairesd.batmine.batclient.core.quickchat.QuickChatRepeats;
import com.wairesd.batmine.batclient.core.ui.RepeatIcon;
import com.wairesd.batmine.batclient.core.ui.UiTheme;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Редактор биндов 1.21.x: виджеты и отрисовка версионные, модель бинда, фильтр,
 * окно прокрутки и запись настроек — в {@code core/quickchat}.
 */
public class QuickChatScreen extends Screen {

    private static final int W           = 500;
    private static final int PAD         = 12;
    private static final int HEADER_H    = 44;
    private static final int SEARCH_H    = 28;   // строка поиска под шапкой
    private static final int FOOTER_H    = 72;
    private static final int ROW_H       = 32;
    private static final int VISIBLE_ROWS = 8;


    // Значения живут в UiTheme (общее для 1.21.11 и 26.x), здесь только короткие
    // имена. Приставка RGB- — цвета без альфы, их ждёт withColor(int).
    private static final int C_PANEL      = UiTheme.EDITOR_PANEL;
    private static final int C_BG         = UiTheme.EDITOR_BG;
    private static final int C_BORDER     = UiTheme.EDITOR_BORDER;
    private static final int C_ACCENT     = UiTheme.ACCENT;
    private static final int C_ACCENT_DIM = UiTheme.ACCENT_DIM;
    private static final int C_TEXT       = UiTheme.EDITOR_TEXT;
    private static final int C_MUTED      = UiTheme.EDITOR_MUTED;
    private static final int C_SEARCH_BG  = UiTheme.EDITOR_SEARCH_BG;
    private static final int C_ROW_A      = UiTheme.EDITOR_ROW_A;
    private static final int C_ROW_B      = UiTheme.EDITOR_ROW_B;
    private static final int RGB_ACCENT      = UiTheme.ACCENT_RGB;
    private static final int RGB_ON          = UiTheme.ON_RGB;
    private static final int RGB_HINT        = UiTheme.EDITOR_HINT;
    private static final int RGB_FIELD_HINT  = UiTheme.EDITOR_FIELD_HINT;
    private static final int RGB_SEARCH_ICON = UiTheme.EDITOR_ICON;
    private static final int RGB_FAINT       = UiTheme.EDITOR_FAINT;
    private static final int RGB_LISTENING   = UiTheme.EDITOR_LISTENING;

    private final Screen parent;
    /** Единая модель биндов вместо трёх параллельных списков (§8). */
    private final List<QuickChatBind> binds = new ArrayList<>();
    private final List<TextFieldWidget> fields  = new ArrayList<>();
    private final List<ButtonWidget>    keyBtns = new ArrayList<>();
    private final List<ButtonWidget>    delBtns = new ArrayList<>();
    private final List<ButtonWidget>    repBtns = new ArrayList<>();

    /** Локальная копия глобального интервала повтора (в тиках), редактируется на экране. */
    private int repeatIntervalTicks = 4;

    private int listeningSlot = -1;
    private int scrollOffset  = 0;

    private TextFieldWidget searchField;
    private String searchQuery = "";
    /** Реальные индексы биндов, попавшие под фильтр поиска (порядок = как в binds). */
    private final List<Integer> filtered = new ArrayList<>();

    public QuickChatScreen(Screen parent) {
        super(Text.literal("Бинды"));
        this.parent = parent;
        BatClientConfig cfg = BatClientConfig.get();
        binds.addAll(QuickChatBinds.read(cfg));
        repeatIntervalTicks = QuickChatRepeats.effectiveInterval(cfg.quickChatRepeatIntervalTicks);
    }

    private int px()        { return this.width  / 2 - W / 2; }
    private int py()        { return this.height / 2 - totalH() / 2; }
    private int listAreaH() { return VISIBLE_ROWS * ROW_H; }
    private int totalH()    { return HEADER_H + 1 + SEARCH_H + PAD + listAreaH() + PAD + FOOTER_H; }

    /** Начало списка строк: под шапкой и строкой поиска. */
    private int listTop()   { return py() + HEADER_H + 1 + SEARCH_H + PAD; }
    /** Верх подвала: список закончен. */
    private int footerTop() { return listTop() + listAreaH() + PAD; }

    @Override
    protected void init() { rebuild(); }

    /** Имя бинда слота для отображения и поиска (таблица имён — версионная). */
    private String keyName(int slot) {
        return BindCodec.displayName(binds.get(slot).code());
    }

    /** Пересчитывает список отфильтрованных индексов по строке поиска. */
    private void recomputeFilter() {
        filtered.clear();
        filtered.addAll(QuickChatFilter.filter(binds, searchQuery, this::keyName));
        scrollOffset = QuickChatFilter.clampScroll(scrollOffset, filtered.size(), VISIBLE_ROWS);
    }

    private void rebuild() {
        this.clearChildren();
        fields.clear(); keyBtns.clear(); delBtns.clear(); repBtns.clear();

        recomputeFilter();

        int x = px(), y = py();

        // Строка поиска
        int searchY = y + HEADER_H + 1 + (SEARCH_H - 18) / 2;
        searchField = new TextFieldWidget(this.textRenderer,
            x + PAD + 16, searchY, W - PAD * 2 - 16, 18, Text.literal("Поиск"));
        searchField.setText(searchQuery);
        searchField.setPlaceholder(Text.literal("Поиск по команде или клавише…")
            .styled(s -> s.withColor(RGB_HINT)));
        searchField.setChangedListener(t -> {
            searchQuery = t;
            scrollOffset = 0;
            rebuild();
        });
        this.addDrawableChild(searchField);

        int listY   = listTop();
        int footerY = footerTop();

        int start = scrollOffset;
        int end   = QuickChatFilter.windowEnd(start, filtered.size(), VISIBLE_ROWS);
        for (int vis = start; vis < end; vis++) {
            int realIdx = filtered.get(vis);
            addRowWidgets(realIdx, x, listY + (vis - start) * ROW_H);
        }

        this.addDrawableChild(ButtonWidget.builder(
                Text.literal("+ Добавить бинд").styled(s -> s.withColor(RGB_ON)),
                btn -> { binds.add(QuickChatBind.empty()); scrollToBottom(); rebuild(); }
            ).dimensions(x + PAD, footerY, 130, 20).build());

        if (filtered.size() > VISIBLE_ROWS) {
            this.addDrawableChild(ButtonWidget.builder(Text.literal("▲"), btn -> {
                if (scrollOffset > 0) { scrollOffset--; rebuild(); }
            }).dimensions(x + W - PAD - 44, footerY, 20, 20).build());
            this.addDrawableChild(ButtonWidget.builder(Text.literal("▼"), btn -> {
                if (scrollOffset + VISIBLE_ROWS < filtered.size()) { scrollOffset++; rebuild(); }
            }).dimensions(x + W - PAD - 22, footerY, 20, 20).build());
        }

        // ── Глобальный интервал повтора (для режима "зажать и спамить") ──────────
        // Подпись рисуется в render(); здесь только кнопки −/+.
        int intY = footerY + 22;
        this.addDrawableChild(ButtonWidget.builder(Text.literal("−"), btn -> {
            repeatIntervalTicks = QuickChatRepeats.clampInterval(repeatIntervalTicks - 1);
            rebuild();
        }).dimensions(x + PAD + 150, intY, 20, 20).build());
        this.addDrawableChild(ButtonWidget.builder(Text.literal("+"), btn -> {
            repeatIntervalTicks = QuickChatRepeats.clampInterval(repeatIntervalTicks + 1);
            rebuild();
        }).dimensions(x + PAD + 172 + 40, intY, 20, 20).build());

        this.addDrawableChild(ButtonWidget.builder(Text.literal("✓  Сохранить"), btn -> save())
            .dimensions(x + W / 2 - 54, footerY + 46, 108, 20).build());
    }

    private void addRowWidgets(int idx, int panelX, int ry) {
        int keyW = 64, repW = 22, delW = 22, gap = 4;
        int fieldX = panelX + PAD + keyW + gap;
        // Поле команды сузили, чтобы влезли тумблер повтора и кнопка удаления.
        int fieldW = W - PAD * 2 - keyW - gap - repW - gap - delW - gap;

        final int i = idx;

        ButtonWidget keyBtn = ButtonWidget.builder(keyText(idx), btn -> {
            listeningSlot = idx;
            btn.setMessage(Text.literal("[ ... ]").styled(s -> s.withColor(RGB_LISTENING).withBold(true)));
        }).dimensions(panelX + PAD, ry + 6, keyW, 20).build();
        keyBtns.add(keyBtn);
        this.addDrawableChild(keyBtn);

        TextFieldWidget field = new TextFieldWidget(
            this.textRenderer, fieldX, ry + 6, fieldW, 20, Text.literal("Команда")
        );
        field.setMaxLength(128);
        field.setText(binds.get(idx).command());
        field.setPlaceholder(Text.literal("/команда или текст").styled(s -> s.withColor(RGB_FIELD_HINT)));
        field.setChangedListener(t -> { if (i < binds.size()) binds.get(i).setCommand(t); });
        fields.add(field);
        this.addDrawableChild(field);

        // Тумблер "зажать и спамить": пиктограмма зелёная = вкл, серая = выкл.
        // Шрифтовой глиф ↻ слишком мелкий, поэтому иконку рисует render() по маске
        // RepeatIcon поверх кнопки; сама кнопка несёт только нажатие и подсказку.
        int repX = fieldX + fieldW + gap;
        ButtonWidget repBtn = ButtonWidget.builder(Text.empty(), btn -> {
            if (i < binds.size()) binds.get(i).toggleRepeat();
        }).dimensions(repX, ry + 6, repW, 20).build();
        repBtn.setTooltip(net.minecraft.client.gui.tooltip.Tooltip.of(
            Text.literal("Зажать и спамить: повторять команду, пока клавиша зажата")));
        repBtns.add(repBtn);
        this.addDrawableChild(repBtn);

        ButtonWidget delBtn = ButtonWidget.builder(
            Text.literal("✕").styled(s -> s.withColor(RGB_ACCENT)),
            btn -> {
                if (i >= binds.size()) return;
                binds.remove(i);
                listeningSlot = -1;
                scrollOffset = QuickChatFilter.clampScroll(scrollOffset, binds.size(), VISIBLE_ROWS);
                rebuild();
            }
        ).dimensions(repX + repW + gap, ry + 6, delW, 20).build();
        delBtns.add(delBtn);
        this.addDrawableChild(delBtn);
    }

    private void scrollToBottom() {
        // Новый бинд добавляется в конец. Сбрасываем поиск, чтобы он был виден.
        searchQuery = "";
        if (searchField != null) searchField.setText("");
        recomputeFilter();
        scrollOffset = QuickChatFilter.maxScroll(filtered.size(), VISIBLE_ROWS);
    }

    /** Присваивает слоту, который сейчас слушает, указанный код бинда. */
    private void assignBind(int code) {
        if (listeningSlot < 0 || listeningSlot >= binds.size()) return;
        binds.get(listeningSlot).setCode(code);
        listeningSlot = -1;
        refreshKeyButtons();
    }

    /**
     * Обновляет подписи всех видимых кнопок бинда: после смены кода занятость
     * могла измениться не только у назначенного слота, но и у соседей.
     */
    private void refreshKeyButtons() {
        for (int row = 0; row < keyBtns.size(); row++) {
            int vis = scrollOffset + row;
            if (vis < filtered.size()) keyBtns.get(row).setMessage(keyText(filtered.get(vis)));
        }
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyInput input) {
        if (listeningSlot >= 0) {
            int keyCode = input.key();
            // ESC = сбросить бинд (не назначено).
            assignBind(keyCode == GLFW.GLFW_KEY_ESCAPE ? BindCode.UNSET : keyCode);
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        // Если слушаем бинд — колёсико назначается как бинд, а не прокручивает список.
        if (listeningSlot >= 0 && verticalAmount != 0) {
            assignBind(verticalAmount > 0 ? BindCode.SCROLL_UP : BindCode.SCROLL_DOWN);
            return true;
        }
        if (verticalAmount > 0 && scrollOffset > 0) { scrollOffset--; rebuild(); return true; }
        if (verticalAmount < 0 && scrollOffset + VISIBLE_ROWS < filtered.size()) { scrollOffset++; rebuild(); return true; }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.gui.Click click, boolean doubled) {
        // Если слушаем бинд — назначаем кнопку мыши. ЛКМ по кнопке "keyBtn"
        // сначала запускает прослушивание (обычный клик), а следующий клик мышью
        // назначится сюда. Правой/средней/боковой можно назначать сразу.
        if (listeningSlot >= 0) {
            // ЛКМ (0) пропускаем в обычную обработку, чтобы можно было докликать
            // по интерфейсу; но если хочется биндить ЛКМ — она тоже сработает,
            // т.к. клик по kей-кнопке уже был обработан ранее и listeningSlot стоит.
            assignBind(BindCode.encodeMouse(click.button()));
            return true;
        }
        return super.mouseClicked(click, doubled);
    }

    private void save() {
        // Минимум интервала навязывает модель (ClientSettings.validate), а не экран
        BatClientConfig.get().update(cfg -> {
            QuickChatBinds.write(cfg, binds);
            cfg.quickChatRepeatIntervalTicks = repeatIntervalTicks;
        });
        this.close();
    }

    private Text keyText(int slot) {
        if (slot >= binds.size()) return Text.literal("[ — ]").styled(s -> s.withColor(RGB_HINT));
        int code = binds.get(slot).code();
        if (BindCode.isUnset(code)) return Text.literal("[ — ]").styled(s -> s.withColor(RGB_HINT));
        // Свободная клавиша — белая, занятая (дубль или управление игры) — жёлтая, как в ванили.
        boolean occupied = QuickChatConflicts.isOccupied(binds, slot, BindCodec::usedByGame);
        return Text.literal("[" + keyName(slot) + "]")
            .styled(s -> s.withColor(UiTheme.bindKeyText(occupied)));
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        this.renderDarkening(ctx);
        int x = px(), y = py(), h = totalH();

        ctx.fill(x, y, x + W, y + h, C_PANEL);
        drawBorder(ctx, x, y, W, h, C_BORDER);
        ctx.fill(x + 1, y + 1, x + W - 1, y + 4, C_ACCENT);
        ctx.fill(x + 1, y + 4, x + W - 1, y + HEADER_H, C_BG);
        ctx.fill(x + 1, y + HEADER_H, x + W - 1, y + HEADER_H + 1, C_BORDER);
        ctx.drawTextWithShadow(this.textRenderer,
            Text.literal("⌨  Бинды").styled(s -> s.withColor(RGB_ACCENT).withBold(true)),
            x + 16, y + 12, C_TEXT);
        ctx.drawTextWithShadow(this.textRenderer,
            Text.literal("[Бинд] → клавиша, кнопка мыши или колесо  •  ESC = сбросить"),
            x + 16, y + 26, C_MUTED);

        // Иконка поиска слева от поля
        int searchRowY = y + HEADER_H + 1;
        ctx.fill(x + PAD, searchRowY + 3, x + W - PAD, searchRowY + SEARCH_H - 3, C_SEARCH_BG);
        ctx.drawTextWithShadow(this.textRenderer,
            Text.literal("🔍").styled(s -> s.withColor(RGB_SEARCH_ICON)),
            x + PAD + 3, searchRowY + (SEARCH_H - 8) / 2, C_MUTED);

        int listY = listTop();
        int start = scrollOffset;
        int end   = QuickChatFilter.windowEnd(start, filtered.size(), VISIBLE_ROWS);
        for (int vis = start; vis < end; vis++) {
            int realIdx = filtered.get(vis);
            int row = vis - start;
            int ry  = listY + row * ROW_H;
            ctx.fill(x + PAD, ry, x + W - PAD, ry + ROW_H - 2, realIdx % 2 == 0 ? C_ROW_A : C_ROW_B);
            if (listeningSlot == realIdx) ctx.fill(x + PAD, ry, x + W - PAD, ry + ROW_H - 2, C_ACCENT_DIM);
        }

        if (binds.isEmpty()) {
            ctx.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("Нет биндов. Нажмите «+ Добавить бинд»").styled(s -> s.withColor(RGB_HINT).withItalic(true)),
                x + W / 2, listY + listAreaH() / 2 - 4, C_MUTED);
        } else if (filtered.isEmpty()) {
            ctx.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("Ничего не найдено по запросу «" + searchQuery + "»")
                    .styled(s -> s.withColor(RGB_HINT).withItalic(true)),
                x + W / 2, listY + listAreaH() / 2 - 4, C_MUTED);
        }

        ctx.fill(x + 1, y + h - FOOTER_H, x + W - 1, y + h - FOOTER_H + 1, C_BORDER);

        // Подпись интервала повтора (кнопки −/+ добавлены в rebuild()).
        int footerY = footerTop();
        int intY = footerY + 22;
        ctx.drawTextWithShadow(this.textRenderer,
            Text.literal("Интервал спама:").styled(s -> s.withColor(C_MUTED)),
            x + PAD, intY + 6, C_MUTED);
        // Значение между кнопками − и +.
        double perSec = 20.0 / Math.max(1, repeatIntervalTicks);
        String valTxt = repeatIntervalTicks + "т";
        int valCx = x + PAD + 172 + 20;
        ctx.drawCenteredTextWithShadow(this.textRenderer,
            Text.literal(valTxt).styled(s -> s.withColor(C_TEXT).withBold(true)),
            valCx, intY + 6, C_TEXT);
        ctx.drawTextWithShadow(this.textRenderer,
            Text.literal(String.format("≈ %.1f/сек", perSec)).styled(s -> s.withColor(RGB_FAINT)),
            x + PAD + 172 + 64, intY + 6, C_MUTED);

        super.render(ctx, mouseX, mouseY, delta);
        // поверх кнопок строк — пиктограммы повтора (шрифтовой глиф слишком мелкий)
        drawRepeatIcons(ctx);
    }

    /**
     * Рисует пиктограмму «зажать и спамить» по маске {@link RepeatIcon} по центру
     * кнопок повтора: цвет зависит от состояния билда — {@link UiTheme#repeatIconFill}.
     */
    private void drawRepeatIcons(DrawContext ctx) {
        for (int row = 0; row < repBtns.size(); row++) {
            int vis = scrollOffset + row;
            if (vis >= filtered.size()) continue;
            boolean on = binds.get(filtered.get(vis)).repeat();
            int color = UiTheme.repeatIconFill(on);
            ButtonWidget btn = repBtns.get(row);
            int ox = btn.getX() + (btn.getWidth() - RepeatIcon.WIDTH) / 2;
            int oy = btn.getY() + (btn.getHeight() - RepeatIcon.HEIGHT) / 2;
            for (int y = 0; y < RepeatIcon.HEIGHT; y++) {
                int[] runs = RepeatIcon.runs(y);
                for (int r = 0; r < runs.length; r += 2) {
                    ctx.fill(ox + runs[r], oy + y, ox + runs[r + 1], oy + y + 1, color);
                }
            }
        }
    }

    private void drawBorder(DrawContext ctx, int x, int y, int w, int h, int c) {
        ctx.fill(x,         y,         x + w,     y + 1,     c);
        ctx.fill(x,         y + h - 1, x + w,     y + h,     c);
        ctx.fill(x,         y,         x + 1,     y + h,     c);
        ctx.fill(x + w - 1, y,         x + w,     y + h,     c);
    }

    @Override public void close() { this.client.setScreen(parent); }
    @Override public boolean shouldPause() { return true; }
}
