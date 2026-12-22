package com.wairesd.batmine.batclient.client.gui;

import com.wairesd.batmine.batclient.client.chat.ChatManager;
import com.wairesd.batmine.batclient.core.chat.ChatSoundLabel;
import com.wairesd.batmine.batclient.core.chat.ChatTimeFormat;
import com.wairesd.batmine.batclient.core.ui.ChatFeaturesLayout;
import com.wairesd.batmine.batclient.core.ui.ScrollGeometry;
import com.wairesd.batmine.batclient.core.ui.UiTheme;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Экран настройки фич чата: timestamps, пинг, плавное появление, копирование.
 * Простой вертикальный список тоглов + текстовые поля для звука и переход к списку ключевых слов.
 * Геометрия панели и окно видимых строк — в {@link ChatFeaturesLayout}: на маленьком
 * экране панель сужается и показывает меньше строк, остальные доступны прокруткой.
 */
public class ChatFeaturesScreen extends Screen {

    // Значения живут в UiTheme (общее для 1.21.11 и 26.x), здесь только короткие имена.
    private static final int C_PANEL  = UiTheme.PANEL;
    private static final int C_BORDER = UiTheme.BORDER;
    private static final int C_ACCENT = UiTheme.ACCENT;
    private static final int C_ACC_DIM= UiTheme.ACCENT_DIM;
    private static final int C_TEXT   = UiTheme.TEXT;

    private final Screen parent;

    public ChatFeaturesScreen(Screen parent) {
        super(Component.literal("Фичи чата"));
        this.parent = parent;
    }

    /** Макет под текущий размер экрана: пересчитывается при изменении width/height. */
    private ChatFeaturesLayout layout;
    /** Смещение прокрутки списка строк (в строках). */
    private int scroll;
    /** Сколько всего строк построено в последней сборке — граница прокрутки. */
    private int rowCount;

    /** Геометрия окна под текущий размер экрана (числа строк и отступы — в ядре). */
    private ChatFeaturesLayout layout() {
        ChatFeaturesLayout l = layout;
        if (l == null || l.screenWidth() != width || l.screenHeight() != height) {
            l = ChatFeaturesLayout.fit(width, height);
            layout = l;
        }
        return l;
    }

    @Override
    protected void init() { rebuild(); }

    /** Строка списка: подпись, вложенность и действие по клику. */
    private record Row(String label, boolean indented, Runnable action) {}

    private void rebuild() {
        clearWidgets();
        ChatManager m = ChatManager.get();
        ChatFeaturesLayout l = layout();
        List<Row> rows = new ArrayList<>();

        // Timestamps
        rows.add(toggleRow("Время сообщений", m.showTimestamps, () -> {
            m.edit(s -> s.showTimestamps = !s.showTimestamps); rebuild();
        }));

        // Формат времени — циклер (появляется когда время включено)
        if (m.showTimestamps) {
            rows.add(subRow("Формат: " + ChatTimeFormat.label(m.timestampFormat), () -> {
                m.edit(s -> s.timestampFormat = ChatTimeFormat.next(s.timestampFormat));
                rebuild();
            }));
        }

        // Пинг
        rows.add(toggleRow("Пинг (звук при упоминании)", m.pingEnabled, () -> {
            m.edit(s -> s.pingEnabled = !s.pingEnabled); rebuild();
        }));

        if (m.pingEnabled) {
            // Пинг по нику игрока
            rows.add(toggleRow("Реагировать на мой ник", m.pingUsePlayerName, () -> {
                m.edit(s -> s.pingUsePlayerName = !s.pingUsePlayerName); rebuild();
            }, true));

            // Ключевые слова — список редактируется на отдельном экране
            rows.add(subRow("Ключевые слова: " + ChatSoundLabel.keywordsLabel(m.pingKeywords),
                () -> minecraft.gui.setScreen(new PingKeywordsScreen(this))));

            // Звук
            rows.add(subRow("Звук: " + ChatSoundLabel.shortLabel(m.pingSound),
                () -> minecraft.gui.setScreen(new TextEditScreen(this, "ID звука (minecraft:...)",
                    m.pingSound, val -> {
                        if (!val.isBlank()) { m.edit(s -> s.pingSound = val); }
                    }))));
        }

        // Плавное появление
        rows.add(toggleRow("Плавное появление сообщений", m.smoothAppear, () -> {
            m.edit(s -> s.smoothAppear = !s.smoothAppear); rebuild();
        }));

        // Копирование (правой кнопкой мыши по сообщению)
        rows.add(toggleRow("Копирование (ПКМ по сообщению)", m.copyEnabled, () -> {
            m.edit(s -> s.copyEnabled = !s.copyEnabled); rebuild();
        }));

        // Стакание одинаковых сообщений
        rows.add(toggleRow("Стакать одинаковые сообщения (xN)", m.stackMessages, () -> {
            m.edit(s -> s.stackMessages = !s.stackMessages); rebuild();
        }));

        // Исключать отфильтрованное из "Все"
        rows.add(toggleRow("Скрывать отфильтрованное из «Все»", m.excludeFilteredFromAll, () -> {
            m.edit(s -> s.excludeFilteredFromAll = !s.excludeFilteredFromAll); rebuild();
        }));

        rowCount = rows.size();
        scroll = l.clampScroll(scroll, rowCount);
        int end = l.windowEnd(scroll, rowCount);
        for (int i = scroll; i < end; i++) {
            Row row = rows.get(i);
            int rowY = l.rowY(i - scroll);
            addButton(l.rowX(row.indented()), rowY, l.rowWidth(row.indented()), l.buttonHeight(),
                row.label(), row.action());
        }

        // Footer — закрыть
        addButton(l.closeX(), l.closeY(), l.closeWidth(), l.buttonHeight(), "Закрыть",
            () -> minecraft.gui.setScreen(parent));
    }

    /** Обычная строка-тумблер. */
    private static Row toggleRow(String label, boolean state, Runnable action) {
        return toggleRow(label, state, action, false);
    }

    /** Строка-тумблер; {@code indented} — вложенная опция (сдвиг вправо). */
    private static Row toggleRow(String label, boolean state, Runnable action, boolean indented) {
        return new Row((state ? "§a☑ " : "§7☐ ") + label, indented, action);
    }

    /** Вложенная строка-кнопка (формат, ключевые слова, звук). */
    private static Row subRow(String label, Runnable action) {
        return new Row(label, true, action);
    }

    private void addButton(int x, int y, int w, int h, String label, Runnable onClick) {
        addButton(x, y, w, h, Component.literal(label), onClick);
    }
    private void addButton(int x, int y, int w, int h, Component label, Runnable onClick) {
        addRenderableWidget(Button.builder(label, b -> onClick.run())
            .bounds(x, y, w, h).build());
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (verticalAmount != 0 && rowCount > layout().visibleRows()) {
            int next = layout().clampScroll(scroll + (verticalAmount < 0 ? 1 : -1), rowCount);
            if (next != scroll) {
                scroll = next;
                rebuild();
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        extractMenuBackground(ctx);
        ChatFeaturesLayout l = layout();
        int x = l.x(), y = l.y();
        RenderUtil.drawRoundRect(ctx, x, y, l.width(), l.height(), C_PANEL, C_BORDER);
        ctx.fill(x + 1, y + 1, x + l.width() - 1, y + 3, C_ACCENT);
        RenderUtil.fillGradientV(ctx, x + 1, y + 3, x + l.width() - 1, l.headerBottom(), C_ACC_DIM, UiTheme.TRANSPARENT);
        ctx.text(font,
            Component.literal("⚡ Фичи чата").withStyle(s -> s.withColor(C_ACCENT).withBold(true)),
            l.titleX(), l.titleY(), C_TEXT);
        ctx.fill(x + 1, l.headerBottom(), x + l.width() - 1, l.headerBottom() + 1, C_BORDER);
        ctx.fill(x + 1, l.footerTop(), x + l.width() - 1, l.footerTop() + 1, C_BORDER);
        super.extractRenderState(ctx, mouseX, mouseY, delta);
        if (rowCount > l.visibleRows()) drawScrollbar(ctx, l);
    }

    /** Полоса прокрутки списка, когда строк больше, чем помещается по высоте. */
    private void drawScrollbar(GuiGraphicsExtractor ctx, ChatFeaturesLayout l) {
        int barX = l.scrollbarX();
        int top = l.scrollbarTop();
        int trackH = l.scrollbarHeight();
        int thumbH = ScrollGeometry.thumb(trackH, l.visibleRows(), rowCount, 10);
        int thumbY = top + ScrollGeometry.thumbOffset(trackH, thumbH, scroll, l.maxScroll(rowCount));
        ctx.fill(barX, top, barX + 2, top + trackH, C_BORDER);
        ctx.fill(barX, thumbY, barX + 2, thumbY + thumbH, C_ACCENT);
    }

    @Override public boolean isPauseScreen() { return true; }
}
