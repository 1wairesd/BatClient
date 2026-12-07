package com.wairesd.batmine.batclient.client.gui;

import com.wairesd.batmine.batclient.client.BatClientConfig;
import com.mojang.blaze3d.platform.InputConstants;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class QuickChatScreen extends Screen {

    private static final int W           = 500;
    private static final int PAD         = 12;
    private static final int HEADER_H    = 44;
    private static final int SEARCH_H    = 28;   // строка поиска под шапкой
    private static final int FOOTER_H    = 72;
    private static final int ROW_H       = 32;
    private static final int VISIBLE_ROWS = 8;


    private static final int C_PANEL  = 0xFF1A1A1A;
    private static final int C_BG     = 0xFF111111;
    private static final int C_BORDER = 0xFF333333;
    private static final int C_ACCENT = 0xFFEF4444;
    private static final int C_TEXT   = 0xFFF0F0F0;
    private static final int C_MUTED  = 0xFF888888;

    private final Screen parent;
    private final List<String>  commands = new ArrayList<>();
    private final List<Integer> keys     = new ArrayList<>();
    private final List<Boolean> repeats  = new ArrayList<>();
    private final List<EditBox> fields  = new ArrayList<>();
    private final List<Button>    keyBtns = new ArrayList<>();
    private final List<Button>    delBtns = new ArrayList<>();

    /** Локальная копия глобального интервала повтора (в тиках), редактируется на экране. */
    private int repeatIntervalTicks = 4;

    private int listeningSlot = -1;
    private int scrollOffset  = 0;

    private EditBox searchField;
    private String searchQuery = "";
    /** Реальные индексы биндов, попавшие под фильтр поиска (порядок = как в commands). */
    private final List<Integer> filtered = new ArrayList<>();

    public QuickChatScreen(Screen parent) {
        super(Component.literal("Бинды"));
        this.parent = parent;
        BatClientConfig cfg = BatClientConfig.get();
        for (int i = 0; i < cfg.quickChatCommands.length; i++) {
            String cmd = cfg.quickChatCommands[i];
            if (cmd != null && !cmd.isBlank()) {
                commands.add(cmd);
                keys.add(cfg.quickChatKeys[i]);
                repeats.add(i < cfg.quickChatRepeat.length && cfg.quickChatRepeat[i]);
            }
        }
        repeatIntervalTicks = Math.max(1, cfg.quickChatRepeatIntervalTicks);
    }

    private int px()        { return this.width  / 2 - W / 2; }
    private int py()        { return this.height / 2 - totalH() / 2; }
    private int listAreaH() { return VISIBLE_ROWS * ROW_H; }
    private int totalH()    { return HEADER_H + 1 + SEARCH_H + PAD + listAreaH() + PAD + FOOTER_H; }

    @Override
    protected void init() { rebuild(); }

    /** Пересчитывает список отфильтрованных индексов по строке поиска. */
    private void recomputeFilter() {
        filtered.clear();
        String q = searchQuery.trim().toLowerCase();
        for (int i = 0; i < commands.size(); i++) {
            if (q.isEmpty()) { filtered.add(i); continue; }
            String cmd = commands.get(i) == null ? "" : commands.get(i).toLowerCase();
            String key = keys.get(i) < 0 ? "" : getKeyName(keys.get(i)).toLowerCase();
            if (cmd.contains(q) || key.contains(q)) filtered.add(i);
        }
        int maxScroll = Math.max(0, filtered.size() - VISIBLE_ROWS);
        if (scrollOffset > maxScroll) scrollOffset = maxScroll;
    }

    private void rebuild() {
        this.clearWidgets();
        fields.clear(); keyBtns.clear(); delBtns.clear();

        recomputeFilter();

        int x = px(), y = py();

        // Строка поиска
        int searchY = y + HEADER_H + 1 + (SEARCH_H - 18) / 2;
        searchField = new EditBox(this.font,
            x + PAD + 16, searchY, W - PAD * 2 - 16, 18, Component.literal("Поиск"));
        searchField.setValue(searchQuery);
        searchField.setHint(Component.literal("Поиск по команде или клавише…")
            .withStyle(s -> s.withColor(0x555555)));
        searchField.setResponder(t -> {
            searchQuery = t;
            scrollOffset = 0;
            rebuild();
        });
        this.addRenderableWidget(searchField);

        int listY   = y + HEADER_H + 1 + SEARCH_H + PAD;
        int footerY = listY + listAreaH() + PAD;

        int start = scrollOffset;
        int end   = Math.min(start + VISIBLE_ROWS, filtered.size());
        for (int vis = start; vis < end; vis++) {
            int realIdx = filtered.get(vis);
            addRowWidgets(realIdx, x, listY + (vis - start) * ROW_H);
        }

        this.addRenderableWidget(Button.builder(
                Component.literal("+ Добавить бинд").withStyle(s -> s.withColor(0x22C55E)),
                btn -> { commands.add(""); keys.add(-1); repeats.add(false); scrollToBottom(); rebuild(); }
            ).bounds(x + PAD, footerY, 130, 20).build());

        if (filtered.size() > VISIBLE_ROWS) {
            this.addRenderableWidget(Button.builder(Component.literal("▲"), btn -> {
                if (scrollOffset > 0) { scrollOffset--; rebuild(); }
            }).bounds(x + W - PAD - 44, footerY, 20, 20).build());
            this.addRenderableWidget(Button.builder(Component.literal("▼"), btn -> {
                if (scrollOffset + VISIBLE_ROWS < filtered.size()) { scrollOffset++; rebuild(); }
            }).bounds(x + W - PAD - 22, footerY, 20, 20).build());
        }

        // ── Глобальный интервал повтора (для режима "зажать и спамить") ──────────
        // Подпись рисуется в render(); здесь только кнопки −/+.
        int intY = footerY + 22;
        this.addRenderableWidget(Button.builder(Component.literal("−"), btn -> {
            repeatIntervalTicks = Math.max(1, repeatIntervalTicks - 1);
            rebuild();
        }).bounds(x + PAD + 150, intY, 20, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal("+"), btn -> {
            repeatIntervalTicks = Math.min(100, repeatIntervalTicks + 1);
            rebuild();
        }).bounds(x + PAD + 172 + 40, intY, 20, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("✓  Сохранить"), btn -> save())
            .bounds(x + W / 2 - 54, footerY + 46, 108, 20).build());
    }

    private void addRowWidgets(int idx, int panelX, int ry) {
        int keyW = 64, repW = 22, delW = 22, gap = 4;
        int fieldX = panelX + PAD + keyW + gap;
        // Поле команды сузили, чтобы влезли тумблер повтора и кнопка удаления.
        int fieldW = W - PAD * 2 - keyW - gap - repW - gap - delW - gap;

        final int i = idx;

        Button keyBtn = Button.builder(keyText(idx), btn -> {
            listeningSlot = idx;
            btn.setMessage(Component.literal("[ ... ]").withStyle(s -> s.withColor(0xFFFF55).withBold(true)));
        }).bounds(panelX + PAD, ry + 6, keyW, 20).build();
        keyBtns.add(keyBtn);
        this.addRenderableWidget(keyBtn);

        EditBox field = new EditBox(
            this.font, fieldX, ry + 6, fieldW, 20, Component.literal("Команда")
        );
        field.setMaxLength(128);
        field.setValue(commands.get(idx));
        field.setHint(Component.literal("/команда или текст").withStyle(s -> s.withColor(0x444444)));
        field.setResponder(t -> { if (i < commands.size()) commands.set(i, t); });
        fields.add(field);
        this.addRenderableWidget(field);

        // Тумблер "зажать и спамить": ↻ зелёный = вкл, серый = выкл.
        int repX = fieldX + fieldW + gap;
        Button repBtn = Button.builder(repeatText(idx), btn -> {
            if (i < repeats.size()) {
                repeats.set(i, !repeats.get(i));
                btn.setMessage(repeatText(i));
            }
        }).bounds(repX, ry + 6, repW, 20).build();
        repBtn.setTooltip(net.minecraft.client.gui.components.Tooltip.create(
            Component.literal("Зажать и спамить: повторять команду, пока клавиша зажата")));
        this.addRenderableWidget(repBtn);

        Button delBtn = Button.builder(
            Component.literal("✕").withStyle(s -> s.withColor(0xEF4444)),
            btn -> {
                commands.remove(i);
                keys.remove(i);
                if (i < repeats.size()) repeats.remove(i);
                if (scrollOffset > 0 && scrollOffset >= commands.size()) scrollOffset--;
                listeningSlot = -1;
                rebuild();
            }
        ).bounds(repX + repW + gap, ry + 6, delW, 20).build();
        delBtns.add(delBtn);
        this.addRenderableWidget(delBtn);
    }

    /** Текст тумблера повтора для слота. */
    private Component repeatText(int slot) {
        boolean on = slot >= 0 && slot < repeats.size() && repeats.get(slot);
        return Component.literal("↻").withStyle(s -> s.withColor(on ? 0x22C55E : 0x555555).withBold(on));
    }

    private void scrollToBottom() {
        // Новый бинд добавляется в конец. Сбрасываем поиск, чтобы он был виден.
        searchQuery = "";
        if (searchField != null) searchField.setValue("");
        recomputeFilter();
        scrollOffset = Math.max(0, filtered.size() - VISIBLE_ROWS);
    }

    /** Присваивает слоту, который сейчас слушает, указанный код бинда. */
    private void assignBind(int code) {
        if (listeningSlot < 0 || listeningSlot >= keys.size()) return;
        keys.set(listeningSlot, code);
        int slot = listeningSlot;
        listeningSlot = -1;
        int filterPos = filtered.indexOf(slot);
        int visRow = filterPos - scrollOffset;
        if (visRow >= 0 && visRow < keyBtns.size())
            keyBtns.get(visRow).setMessage(keyText(slot));
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent input) {
        if (listeningSlot >= 0) {
            int keyCode = input.key();
            // ESC = сбросить бинд (не назначено).
            assignBind(keyCode == InputConstants.KEY_ESCAPE ? -1 : keyCode);
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        // Если слушаем бинд — колёсико назначается как бинд, а не прокручивает список.
        if (listeningSlot >= 0 && verticalAmount != 0) {
            assignBind(verticalAmount > 0
                ? com.wairesd.batmine.batclient.client.BindCodec.SCROLL_UP
                : com.wairesd.batmine.batclient.client.BindCodec.SCROLL_DOWN);
            return true;
        }
        if (verticalAmount > 0 && scrollOffset > 0) { scrollOffset--; rebuild(); return true; }
        if (verticalAmount < 0 && scrollOffset + VISIBLE_ROWS < filtered.size()) { scrollOffset++; rebuild(); return true; }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent click, boolean doubled) {
        // Если слушаем бинд — назначаем кнопку мыши. ЛКМ по кнопке "keyBtn"
        // сначала запускает прослушивание (обычный клик), а следующий клик мышью
        // назначится сюда. Правой/средней/боковой можно назначать сразу.
        if (listeningSlot >= 0) {
            int button = click.button();
            // ЛКМ (0) пропускаем в обычную обработку, чтобы можно было докликать
            // по интерфейсу; но если хочется биндить ЛКМ — она тоже сработает,
            // т.к. клик по kей-кнопке уже был обработан ранее и listeningSlot стоит.
            assignBind(com.wairesd.batmine.batclient.client.BindCodec.encodeMouse(button));
            return true;
        }
        return super.mouseClicked(click, doubled);
    }

    private void save() {
        int size = commands.size();
        String[]  cmds = new String[size];
        int[]     ks   = new int[size];
        boolean[] rep  = new boolean[size];
        for (int i = 0; i < size; i++) {
            cmds[i] = commands.get(i);
            ks[i]   = keys.get(i);
            rep[i]  = i < repeats.size() && repeats.get(i);
        }
        BatClientConfig cfg = BatClientConfig.get();
        cfg.quickChatCommands = cmds;
        cfg.quickChatKeys     = ks;
        cfg.quickChatRepeat   = rep;
        cfg.quickChatRepeatIntervalTicks = Math.max(1, repeatIntervalTicks);
        cfg.save();
        this.onClose();
    }

    private Component keyText(int slot) {
        if (slot >= keys.size()) return Component.literal("[ — ]").withStyle(s -> s.withColor(0x555555));
        int key = keys.get(slot);
        if (key < 0) return Component.literal("[ — ]").withStyle(s -> s.withColor(0x555555));
        return Component.literal("[" + getKeyName(key) + "]").withStyle(s -> s.withColor(0xEF4444));
    }

    private String getKeyName(int key) {
        return com.wairesd.batmine.batclient.client.BindCodec.displayName(key);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        this.extractMenuBackground(ctx);
        int x = px(), y = py(), h = totalH();

        ctx.fill(x, y, x + W, y + h, C_PANEL);
        drawBorder(ctx, x, y, W, h, C_BORDER);
        ctx.fill(x + 1, y + 1, x + W - 1, y + 4, C_ACCENT);
        ctx.fill(x + 1, y + 4, x + W - 1, y + HEADER_H, C_BG);
        ctx.fill(x + 1, y + HEADER_H, x + W - 1, y + HEADER_H + 1, C_BORDER);
        ctx.text(this.font,
            Component.literal("⌨  Бинды").withStyle(s -> s.withColor(0xEF4444).withBold(true)),
            x + 16, y + 12, C_TEXT);
        ctx.text(this.font,
            Component.literal("[Бинд] → клавиша, кнопка мыши или колесо  •  ESC = сбросить"),
            x + 16, y + 26, C_MUTED);

        // Иконка поиска слева от поля
        int searchRowY = y + HEADER_H + 1;
        ctx.fill(x + PAD, searchRowY + 3, x + W - PAD, searchRowY + SEARCH_H - 3, 0xFF181818);
        ctx.text(this.font,
            Component.literal("🔍").withStyle(s -> s.withColor(0x777777)),
            x + PAD + 3, searchRowY + (SEARCH_H - 8) / 2, C_MUTED);

        int listY = y + HEADER_H + 1 + SEARCH_H + PAD;
        int start = scrollOffset;
        int end   = Math.min(start + VISIBLE_ROWS, filtered.size());
        for (int vis = start; vis < end; vis++) {
            int realIdx = filtered.get(vis);
            int row = vis - start;
            int ry  = listY + row * ROW_H;
            ctx.fill(x + PAD, ry, x + W - PAD, ry + ROW_H - 2, realIdx % 2 == 0 ? 0xFF1E1E1E : 0xFF222222);
            if (listeningSlot == realIdx) ctx.fill(x + PAD, ry, x + W - PAD, ry + ROW_H - 2, 0x33EF4444);
        }

        if (commands.isEmpty()) {
            ctx.centeredText(this.font,
                Component.literal("Нет биндов. Нажмите «+ Добавить бинд»").withStyle(s -> s.withColor(0x555555).withItalic(true)),
                x + W / 2, listY + listAreaH() / 2 - 4, C_MUTED);
        } else if (filtered.isEmpty()) {
            ctx.centeredText(this.font,
                Component.literal("Ничего не найдено по запросу «" + searchQuery + "»")
                    .withStyle(s -> s.withColor(0x555555).withItalic(true)),
                x + W / 2, listY + listAreaH() / 2 - 4, C_MUTED);
        }

        ctx.fill(x + 1, y + h - FOOTER_H, x + W - 1, y + h - FOOTER_H + 1, C_BORDER);

        // Подпись интервала повтора (кнопки −/+ добавлены в rebuild()).
        int footerY = listY + listAreaH() + PAD;
        int intY = footerY + 22;
        ctx.text(this.font,
            Component.literal("Интервал спама:").withStyle(s -> s.withColor(C_MUTED)),
            x + PAD, intY + 6, C_MUTED);
        // Значение между кнопками − и +.
        double perSec = 20.0 / Math.max(1, repeatIntervalTicks);
        String valTxt = repeatIntervalTicks + "т";
        int valCx = x + PAD + 172 + 20;
        ctx.centeredText(this.font,
            Component.literal(valTxt).withStyle(s -> s.withColor(C_TEXT).withBold(true)),
            valCx, intY + 6, C_TEXT);
        ctx.text(this.font,
            Component.literal(String.format("≈ %.1f/сек", perSec)).withStyle(s -> s.withColor(0x666666)),
            x + PAD + 172 + 64, intY + 6, C_MUTED);

        super.extractRenderState(ctx, mouseX, mouseY, delta);
    }

    private void drawBorder(GuiGraphicsExtractor ctx, int x, int y, int w, int h, int c) {
        ctx.fill(x,         y,         x + w,     y + 1,     c);
        ctx.fill(x,         y + h - 1, x + w,     y + h,     c);
        ctx.fill(x,         y,         x + 1,     y + h,     c);
        ctx.fill(x + w - 1, y,         x + w,     y + h,     c);
    }

    @Override public void onClose() { this.minecraft.gui.setScreen(parent); }
    @Override public boolean isPauseScreen() { return true; }
}
