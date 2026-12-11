package com.wairesd.batmine.batclient.client.gui;

import com.wairesd.batmine.batclient.client.chat.ChatManager;
import com.wairesd.batmine.batclient.core.chat.ChatSoundLabel;
import com.wairesd.batmine.batclient.core.chat.ChatTimeFormat;
import com.wairesd.batmine.batclient.core.ui.PanelLayout;
import com.wairesd.batmine.batclient.core.ui.UiTheme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Экран настройки фич чата: timestamps, пинг, плавное появление, копирование.
 * Простой вертикальный список тоглов + текстовые поля для звука/ключевого слова.
 */
public class ChatFeaturesScreen extends Screen {

    private static final int W = 340, H = 356;
    private static final int HEADER_H = 34, FOOTER_H = 32, PAD = 12, ROW = 26;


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

    private void rebuild() {
        clearWidgets();
        ChatManager m = ChatManager.get();
        int x = layout().left();
        int y = layout().contentTop();
        int w = layout().contentInnerW();

        // Timestamps
        addToggle(x, y, w, "Время сообщений", m.showTimestamps, () -> {
            m.edit(s -> s.showTimestamps = !s.showTimestamps); rebuild();
        });
        y += ROW;

        // Формат времени — циклер (появляется когда время включено)
        if (m.showTimestamps) {
            addButton(x + 12, y, w - 12, "Формат: " + ChatTimeFormat.label(m.timestampFormat),
                () -> {
                    m.edit(s -> s.timestampFormat = ChatTimeFormat.next(s.timestampFormat));
                    rebuild();
                });
            y += ROW;
        }

        // Пинг
        addToggle(x, y, w, "Пинг (звук при упоминании)", m.pingEnabled, () -> {
            m.edit(s -> s.pingEnabled = !s.pingEnabled); rebuild();
        });
        y += ROW;

        if (m.pingEnabled) {
            // Пинг по нику игрока
            addToggle(x + 12, y, w - 12, "Реагировать на мой ник", m.pingUsePlayerName, () -> {
                m.edit(s -> s.pingUsePlayerName = !s.pingUsePlayerName); rebuild();
            });
            y += ROW;

            // Ключевое слово
            addButton(x + 12, y, w - 12, "Ключевое слово: " + ChatSoundLabel.orNone(m.pingKeyword),
                () -> minecraft.gui.setScreen(new TextEditScreen(this, "Ключевое слово",
                    m.pingKeyword == null ? "" : m.pingKeyword, val -> {
                        m.edit(s -> s.pingKeyword = val);
                    })));
            y += ROW;

            // Звук
            addButton(x + 12, y, w - 12, "Звук: " + ChatSoundLabel.shortLabel(m.pingSound),
                () -> minecraft.gui.setScreen(new TextEditScreen(this, "ID звука (minecraft:...)",
                    m.pingSound, val -> {
                        if (!val.isBlank()) { m.edit(s -> s.pingSound = val); }
                    })));
            y += ROW;
        }

        // Плавное появление
        addToggle(x, y, w, "Плавное появление сообщений", m.smoothAppear, () -> {
            m.edit(s -> s.smoothAppear = !s.smoothAppear); rebuild();
        });
        y += ROW;

        // Копирование (правой кнопкой мыши по сообщению)
        addToggle(x, y, w, "Копирование (ПКМ по сообщению)", m.copyEnabled, () -> {
            m.edit(s -> s.copyEnabled = !s.copyEnabled); rebuild();
        });
        y += ROW;

        // Стакание одинаковых сообщений
        addToggle(x, y, w, "Стакать одинаковые сообщения (xN)", m.stackMessages, () -> {
            m.edit(s -> s.stackMessages = !s.stackMessages); rebuild();
        });
        y += ROW;

        // Исключать отфильтрованное из "Все"
        addToggle(x, y, w, "Скрывать отфильтрованное из «Все»", m.excludeFilteredFromAll, () -> {
            m.edit(s -> s.excludeFilteredFromAll = !s.excludeFilteredFromAll); rebuild();
        });
        y += ROW;

        // Footer — закрыть
        addButton(layout().centeredX(84), layout().footerTop() + 6, 84, 20, "Закрыть",
            () -> minecraft.gui.setScreen(parent));
    }

    private void addToggle(int x, int y, int w, String label, boolean state, Runnable onClick) {
        Component txt = Component.literal((state ? "§a☑ " : "§7☐ ") + label);
        addButton(x, y, w, 20, txt, onClick);
    }

    private void addButton(int x, int y, int w, String label, Runnable onClick) {
        addButton(x, y, w, 20, Component.literal(label), onClick);
    }
    private void addButton(int x, int y, int w, int h, String label, Runnable onClick) {
        addButton(x, y, w, h, Component.literal(label), onClick);
    }
    private void addButton(int x, int y, int w, int h, Component label, Runnable onClick) {
        addRenderableWidget(Button.builder(label, b -> onClick.run())
            .bounds(x, y, w, h).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        extractMenuBackground(ctx);
        int x = px(), y = py();
        RenderUtil.drawRoundRect(ctx, x, y, W, H, C_PANEL, C_BORDER);
        ctx.fill(x + 1, y + 1, x + W - 1, y + 3, C_ACCENT);
        RenderUtil.fillGradientV(ctx, x + 1, y + 3, x + W - 1, y + HEADER_H, C_ACC_DIM, UiTheme.TRANSPARENT);
        ctx.text(font,
            Component.literal("⚡ Фичи чата").withStyle(s -> s.withColor(C_ACCENT).withBold(true)),
            x + PAD, y + 12, C_TEXT);
        ctx.fill(x + 1, y + HEADER_H, x + W - 1, y + HEADER_H + 1, C_BORDER);
        ctx.fill(x + 1, y + H - FOOTER_H, x + W - 1, y + H - FOOTER_H + 1, C_BORDER);
        super.extractRenderState(ctx, mouseX, mouseY, delta);
    }

    @Override public boolean isPauseScreen() { return true; }
}
