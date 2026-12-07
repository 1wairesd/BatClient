package com.wairesd.batmine.batclient.client.gui;

import com.wairesd.batmine.batclient.client.chat.ChatManager;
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


    private static final int C_PANEL  = 0xFF141416;
    private static final int C_BORDER = 0xFF2A2A2E;
    private static final int C_ACCENT = 0xFFEF4444;
    private static final int C_ACC_DIM= 0x33EF4444;
    private static final int C_TEXT   = 0xFFF2F2F2;
    private static final int C_MUTED  = 0xFF777780;
    private static final int C_ON     = 0xFF22C55E;

    private final Screen parent;

    public ChatFeaturesScreen(Screen parent) {
        super(Component.literal("Фичи чата"));
        this.parent = parent;
    }

    private int px() { return width / 2 - W / 2; }
    private int py() { return height / 2 - H / 2; }

    @Override
    protected void init() { rebuild(); }

    private void rebuild() {
        clearWidgets();
        ChatManager m = ChatManager.get();
        int x = px() + PAD;
        int y = py() + HEADER_H + PAD;
        int w = W - PAD * 2;

        // Timestamps
        addToggle(x, y, w, "Время сообщений", m.showTimestamps, () -> {
            m.showTimestamps = !m.showTimestamps; m.save(); rebuild();
        });
        y += ROW;

        // Формат времени — циклер (появляется когда время включено)
        if (m.showTimestamps) {
            addButton(x + 12, y, w - 12, "Формат: " + timeFormatLabel(m.timestampFormat),
                () -> {
                    m.timestampFormat = nextTimeFormat(m.timestampFormat);
                    m.save();
                    rebuild();
                });
            y += ROW;
        }

        // Пинг
        addToggle(x, y, w, "Пинг (звук при упоминании)", m.pingEnabled, () -> {
            m.pingEnabled = !m.pingEnabled; m.save(); rebuild();
        });
        y += ROW;

        if (m.pingEnabled) {
            // Пинг по нику игрока
            addToggle(x + 12, y, w - 12, "Реагировать на мой ник", m.pingUsePlayerName, () -> {
                m.pingUsePlayerName = !m.pingUsePlayerName; m.save(); rebuild();
            });
            y += ROW;

            // Ключевое слово
            addButton(x + 12, y, w - 12, "Ключевое слово: "
                    + (m.pingKeyword == null || m.pingKeyword.isBlank() ? "(нет)" : m.pingKeyword),
                () -> minecraft.gui.setScreen(new TextEditScreen(this, "Ключевое слово",
                    m.pingKeyword == null ? "" : m.pingKeyword, val -> {
                        m.pingKeyword = val; m.save();
                    })));
            y += ROW;

            // Звук
            addButton(x + 12, y, w - 12, "Звук: " + shortSound(m.pingSound),
                () -> minecraft.gui.setScreen(new TextEditScreen(this, "ID звука (minecraft:...)",
                    m.pingSound, val -> {
                        if (!val.isBlank()) { m.pingSound = val; m.save(); }
                    })));
            y += ROW;
        }

        // Плавное появление
        addToggle(x, y, w, "Плавное появление сообщений", m.smoothAppear, () -> {
            m.smoothAppear = !m.smoothAppear; m.save(); rebuild();
        });
        y += ROW;

        // Копирование (правой кнопкой мыши по сообщению)
        addToggle(x, y, w, "Копирование (ПКМ по сообщению)", m.copyEnabled, () -> {
            m.copyEnabled = !m.copyEnabled; m.save(); rebuild();
        });
        y += ROW;

        // Стакание одинаковых сообщений
        addToggle(x, y, w, "Стакать одинаковые сообщения (xN)", m.stackMessages, () -> {
            m.stackMessages = !m.stackMessages; m.save(); rebuild();
        });
        y += ROW;

        // Исключать отфильтрованное из "Все"
        addToggle(x, y, w, "Скрывать отфильтрованное из «Все»", m.excludeFilteredFromAll, () -> {
            m.excludeFilteredFromAll = !m.excludeFilteredFromAll; m.save(); rebuild();
        });
        y += ROW;

        // Footer — закрыть
        addButton(px() + W / 2 - 42, py() + H - FOOTER_H + 6, 84, 20, "Закрыть",
            () -> minecraft.gui.setScreen(parent));
    }

    /** Понятная подпись формата времени + пример. */
    private String timeFormatLabel(String fmt) {
        if (fmt == null) fmt = "HH:mm";
        return switch (fmt) {
            case "HH:mm"    -> "Часы:Минуты (14:03)";
            case "HH:mm:ss" -> "С секундами (14:03:27)";
            case "mm:ss"    -> "Минуты:Секунды (03:27)";
            case "h:mm a"   -> "12-часовой (2:03 PM)";
            default          -> fmt;
        };
    }

    /** Циклическое переключение форматов времени. */
    private String nextTimeFormat(String fmt) {
        if (fmt == null) fmt = "HH:mm";
        return switch (fmt) {
            case "HH:mm"    -> "HH:mm:ss";
            case "HH:mm:ss" -> "mm:ss";
            case "mm:ss"    -> "h:mm a";
            default          -> "HH:mm";
        };
    }

    private String shortSound(String id) {
        if (id == null) return "(нет)";
        int idx = id.lastIndexOf('.');
        return idx >= 0 ? id.substring(idx + 1) : id;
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
        RenderUtil.fillGradientV(ctx, x + 1, y + 3, x + W - 1, y + HEADER_H, C_ACC_DIM, 0);
        ctx.text(font,
            Component.literal("⚡ Фичи чата").withStyle(s -> s.withColor(C_ACCENT).withBold(true)),
            x + PAD, y + 12, C_TEXT);
        ctx.fill(x + 1, y + HEADER_H, x + W - 1, y + HEADER_H + 1, C_BORDER);
        ctx.fill(x + 1, y + H - FOOTER_H, x + W - 1, y + H - FOOTER_H + 1, C_BORDER);
        super.extractRenderState(ctx, mouseX, mouseY, delta);
    }

    @Override public boolean isPauseScreen() { return true; }
}
