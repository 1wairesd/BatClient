package com.wairesd.batmine.batclient.client.gui;

import com.wairesd.batmine.batclient.client.gui.RenderUtil;
import com.wairesd.batmine.batclient.core.ui.UiTheme;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Минимальный экран редактирования одного текстового поля.
 * Используется для изменения Discord RPC State / Details.
 */
public class TextEditScreen extends Screen {

    /** Значения живут в {@link UiTheme}; здесь только короткие имена (compile-time константы). */
    private static final int C_PANEL  = UiTheme.PANEL;
    private static final int C_BORDER = UiTheme.BORDER;
    private static final int C_ACCENT = UiTheme.ACCENT;
    private static final int C_LABEL  = UiTheme.LABEL_MUTED;

    private final Screen          parent;
    private final String          fieldLabel;
    private final String          initialValue;
    private final Consumer<String> onSave;

    private EditBox field;

    public TextEditScreen(Screen parent, String fieldLabel, String initialValue,
                          Consumer<String> onSave) {
        super(Component.literal("Редактировать: " + fieldLabel));
        this.parent       = parent;
        this.fieldLabel   = fieldLabel;
        this.initialValue = initialValue;
        this.onSave       = onSave;
    }

    @Override
    protected void init() {
        int fw = 220;
        int fh = 20;
        int fx = width / 2 - fw / 2;
        int fy = height / 2 - 20;

        field = new EditBox(font, fx, fy, fw, fh, Component.literal(fieldLabel));
        field.setMaxLength(128);
        field.setValue(initialValue.equals("(авто)") ? "" : initialValue);
        field.setFocused(true);
        this.addRenderableWidget(field);

        // Кнопка Сохранить
        this.addRenderableWidget(
            net.minecraft.client.gui.components.Button
                .builder(Component.literal("Сохранить"), btn -> save())
                .bounds(width / 2 - 54, fy + fh + 8, 50, 20)
                .build()
        );

        // Кнопка Отмена
        this.addRenderableWidget(
            net.minecraft.client.gui.components.Button
                .builder(Component.literal("Отмена"), btn -> minecraft.gui.setScreen(parent))
                .bounds(width / 2 + 4, fy + fh + 8, 50, 20)
                .build()
        );
    }

    private void save() {
        String val = field.getValue().trim();
        onSave.accept(val.isBlank() ? "" : val);
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent key) {
        if (key.key() == InputConstants.KEY_RETURN ||
            key.key() == InputConstants.KEY_NUMPADENTER) {
            save();
            return true;
        }
        if (key.key() == InputConstants.KEY_ESCAPE) {
            minecraft.gui.setScreen(parent);
            return true;
        }
        return super.keyPressed(key);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        extractMenuBackground(ctx);

        int panelW = 260, panelH = 80;
        int px = width / 2 - panelW / 2;
        int py = height / 2 - panelH / 2 - 10;

        RenderUtil.drawRoundRect(ctx, px, py, panelW, panelH, C_PANEL, C_BORDER);

        // Accent top stripe
        ctx.fill(px + 1, py + 1, px + panelW - 1, py + 3, C_ACCENT);

        // Label
        ctx.centeredText(font,
            Component.literal(fieldLabel).withStyle(s -> s.withColor(C_LABEL)),
            width / 2, py + 8, C_LABEL);

        super.extractRenderState(ctx, mouseX, mouseY, delta);
    }

    @Override public boolean isPauseScreen() { return true; }
}
