package com.wairesd.batmine.batclient.client.gui;

import com.wairesd.batmine.batclient.client.gui.RenderUtil;
import com.wairesd.batmine.batclient.core.ui.UiTheme;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.function.Consumer;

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

    private TextFieldWidget field;

    public TextEditScreen(Screen parent, String fieldLabel, String initialValue,
                          Consumer<String> onSave) {
        super(Text.literal("Редактировать: " + fieldLabel));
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

        field = new TextFieldWidget(textRenderer, fx, fy, fw, fh, Text.literal(fieldLabel));
        field.setMaxLength(128);
        field.setText(initialValue.equals("(авто)") ? "" : initialValue);
        field.setFocused(true);
        this.addDrawableChild(field);

        // Кнопка Сохранить
        this.addDrawableChild(
            net.minecraft.client.gui.widget.ButtonWidget
                .builder(Text.literal("Сохранить"), btn -> save())
                .dimensions(width / 2 - 54, fy + fh + 8, 50, 20)
                .build()
        );

        // Кнопка Отмена
        this.addDrawableChild(
            net.minecraft.client.gui.widget.ButtonWidget
                .builder(Text.literal("Отмена"), btn -> client.setScreen(parent))
                .dimensions(width / 2 + 4, fy + fh + 8, 50, 20)
                .build()
        );
    }

    private void save() {
        String val = field.getText().trim();
        onSave.accept(val.isBlank() ? "" : val);
        client.setScreen(parent);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyInput key) {
        if (key.key() == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER ||
            key.key() == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) {
            save();
            return true;
        }
        if (key.key() == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {
            client.setScreen(parent);
            return true;
        }
        return super.keyPressed(key);
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        renderDarkening(ctx);

        int panelW = 260, panelH = 80;
        int px = width / 2 - panelW / 2;
        int py = height / 2 - panelH / 2 - 10;

        RenderUtil.drawRoundRect(ctx, px, py, panelW, panelH, C_PANEL, C_BORDER);

        // Accent top stripe
        ctx.fill(px + 1, py + 1, px + panelW - 1, py + 3, C_ACCENT);

        // Label
        ctx.drawCenteredTextWithShadow(textRenderer,
            Text.literal(fieldLabel).styled(s -> s.withColor(C_LABEL)),
            width / 2, py + 8, C_LABEL);

        super.render(ctx, mouseX, mouseY, delta);
    }

    @Override public boolean shouldPause() { return true; }
}
