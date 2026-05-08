package com.wairesd.batmine.batclient.client.gui;

import com.wairesd.batmine.batclient.client.BatClientConfig;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

public class QuickChatScreen extends Screen {

    private static final int W           = 440;
    private static final int PAD         = 12;
    private static final int HEADER_H    = 44;
    private static final int FOOTER_H    = 44;
    private static final int ROW_H       = 32;
    private static final int VISIBLE_ROWS = 6;


    private static final int C_PANEL  = 0xFF1A1A1A;
    private static final int C_BG     = 0xFF111111;
    private static final int C_BORDER = 0xFF333333;
    private static final int C_ACCENT = 0xFFEF4444;
    private static final int C_TEXT   = 0xFFF0F0F0;
    private static final int C_MUTED  = 0xFF888888;

    private final Screen parent;
    private final List<String>  commands = new ArrayList<>();
    private final List<Integer> keys     = new ArrayList<>();
    private final List<TextFieldWidget> fields  = new ArrayList<>();
    private final List<ButtonWidget>    keyBtns = new ArrayList<>();
    private final List<ButtonWidget>    delBtns = new ArrayList<>();

    private int listeningSlot = -1;
    private int scrollOffset  = 0;

    public QuickChatScreen(Screen parent) {
        super(Text.literal("Бинды"));
        this.parent = parent;
        BatClientConfig cfg = BatClientConfig.get();
        for (int i = 0; i < cfg.quickChatCommands.length; i++) {
            String cmd = cfg.quickChatCommands[i];
            if (cmd != null && !cmd.isBlank()) {
                commands.add(cmd);
                keys.add(cfg.quickChatKeys[i]);
            }
        }
    }

    private int px()        { return this.width  / 2 - W / 2; }
    private int py()        { return this.height / 2 - totalH() / 2; }
    private int listAreaH() { return VISIBLE_ROWS * ROW_H; }
    private int totalH()    { return HEADER_H + 1 + PAD + listAreaH() + PAD + FOOTER_H; }

    @Override
    protected void init() { rebuild(); }

    private void rebuild() {
        this.clearChildren();
        fields.clear(); keyBtns.clear(); delBtns.clear();

        int x = px(), y = py();
        int listY   = y + HEADER_H + 1 + PAD;
        int footerY = listY + listAreaH() + PAD;

        int start = scrollOffset;
        int end   = Math.min(start + VISIBLE_ROWS, commands.size());
        for (int i = start; i < end; i++) {
            addRowWidgets(i, x, listY + (i - start) * ROW_H);
        }

        this.addDrawableChild(ButtonWidget.builder(
                Text.literal("+ Добавить бинд").styled(s -> s.withColor(0x22C55E)),
                btn -> { commands.add(""); keys.add(-1); scrollToBottom(); rebuild(); }
            ).dimensions(x + PAD, footerY, 130, 20).build());

        if (commands.size() > VISIBLE_ROWS) {
            this.addDrawableChild(ButtonWidget.builder(Text.literal("▲"), btn -> {
                if (scrollOffset > 0) { scrollOffset--; rebuild(); }
            }).dimensions(x + W - PAD - 44, footerY, 20, 20).build());
            this.addDrawableChild(ButtonWidget.builder(Text.literal("▼"), btn -> {
                if (scrollOffset + VISIBLE_ROWS < commands.size()) { scrollOffset++; rebuild(); }
            }).dimensions(x + W - PAD - 22, footerY, 20, 20).build());
        }

        this.addDrawableChild(ButtonWidget.builder(Text.literal("✓  Сохранить"), btn -> save())
            .dimensions(x + W / 2 - 54, footerY + 22, 108, 20).build());
    }

    private void addRowWidgets(int idx, int panelX, int ry) {
        int keyW   = 64, delW = 22, gap = 4;
        int fieldX = panelX + PAD + keyW + gap;
        int fieldW = W - PAD * 2 - keyW - gap - delW - gap;

        ButtonWidget keyBtn = ButtonWidget.builder(keyText(idx), btn -> {
            listeningSlot = idx;
            btn.setMessage(Text.literal("[ ... ]").styled(s -> s.withColor(0xFFFF55).withBold(true)));
        }).dimensions(panelX + PAD, ry + 6, keyW, 20).build();
        keyBtns.add(keyBtn);
        this.addDrawableChild(keyBtn);

        TextFieldWidget field = new TextFieldWidget(
            this.textRenderer, fieldX, ry + 6, fieldW, 20, Text.literal("Команда")
        );
        field.setMaxLength(128);
        field.setText(commands.get(idx));
        field.setPlaceholder(Text.literal("/команда или текст").styled(s -> s.withColor(0x444444)));
        final int i = idx;
        field.setChangedListener(t -> { if (i < commands.size()) commands.set(i, t); });
        fields.add(field);
        this.addDrawableChild(field);

        ButtonWidget delBtn = ButtonWidget.builder(
            Text.literal("✕").styled(s -> s.withColor(0xEF4444)),
            btn -> {
                commands.remove(i);
                keys.remove(i);
                if (scrollOffset > 0 && scrollOffset >= commands.size()) scrollOffset--;
                listeningSlot = -1;
                rebuild();
            }
        ).dimensions(panelX + PAD + keyW + gap + fieldW + gap, ry + 6, delW, 20).build();
        delBtns.add(delBtn);
        this.addDrawableChild(delBtn);
    }

    private void scrollToBottom() {
        scrollOffset = Math.max(0, commands.size() - VISIBLE_ROWS);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyInput input) {
        if (listeningSlot >= 0) {
            int keyCode = input.key();
            keys.set(listeningSlot, keyCode == GLFW.GLFW_KEY_ESCAPE ? -1 : keyCode);
            int slot = listeningSlot;
            listeningSlot = -1;
            int visRow = slot - scrollOffset;
            if (visRow >= 0 && visRow < keyBtns.size())
                keyBtns.get(visRow).setMessage(keyText(slot));
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (verticalAmount > 0 && scrollOffset > 0) { scrollOffset--; rebuild(); return true; }
        if (verticalAmount < 0 && scrollOffset + VISIBLE_ROWS < commands.size()) { scrollOffset++; rebuild(); return true; }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    private void save() {
        int size = commands.size();
        String[] cmds = new String[size];
        int[]    ks   = new int[size];
        for (int i = 0; i < size; i++) { cmds[i] = commands.get(i); ks[i] = keys.get(i); }
        BatClientConfig cfg = BatClientConfig.get();
        cfg.quickChatCommands = cmds;
        cfg.quickChatKeys     = ks;
        cfg.save();
        this.close();
    }

    private Text keyText(int slot) {
        if (slot >= keys.size()) return Text.literal("[ — ]").styled(s -> s.withColor(0x555555));
        int key = keys.get(slot);
        if (key < 0) return Text.literal("[ — ]").styled(s -> s.withColor(0x555555));
        return Text.literal("[" + getKeyName(key) + "]").styled(s -> s.withColor(0xEF4444));
    }

    private String getKeyName(int key) {
        String name = GLFW.glfwGetKeyName(key, 0);
        if (name != null && !name.isBlank()) return name.toUpperCase();
        return switch (key) {
            case GLFW.GLFW_KEY_SPACE         -> "SPACE";
            case GLFW.GLFW_KEY_ENTER         -> "ENTER";
            case GLFW.GLFW_KEY_TAB           -> "TAB";
            case GLFW.GLFW_KEY_BACKSPACE     -> "BKSP";
            case GLFW.GLFW_KEY_LEFT_SHIFT    -> "LSHIFT";
            case GLFW.GLFW_KEY_RIGHT_SHIFT   -> "RSHIFT";
            case GLFW.GLFW_KEY_LEFT_CONTROL  -> "LCTRL";
            case GLFW.GLFW_KEY_LEFT_ALT      -> "LALT";
            case GLFW.GLFW_KEY_F1  -> "F1";  case GLFW.GLFW_KEY_F2  -> "F2";
            case GLFW.GLFW_KEY_F3  -> "F3";  case GLFW.GLFW_KEY_F4  -> "F4";
            case GLFW.GLFW_KEY_F5  -> "F5";  case GLFW.GLFW_KEY_F6  -> "F6";
            case GLFW.GLFW_KEY_F7  -> "F7";  case GLFW.GLFW_KEY_F8  -> "F8";
            case GLFW.GLFW_KEY_F9  -> "F9";  case GLFW.GLFW_KEY_F10 -> "F10";
            case GLFW.GLFW_KEY_F11 -> "F11"; case GLFW.GLFW_KEY_F12 -> "F12";
            default -> "#" + key;
        };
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
            Text.literal("⌨  Бинды").styled(s -> s.withColor(0xEF4444).withBold(true)),
            x + 16, y + 12, C_TEXT);
        ctx.drawTextWithShadow(this.textRenderer,
            Text.literal("Нажмите [Клавиша] → нажмите нужную клавишу  •  ESC = сбросить"),
            x + 16, y + 26, C_MUTED);

        int listY = y + HEADER_H + 1 + PAD;
        int start = scrollOffset;
        int end   = Math.min(start + VISIBLE_ROWS, commands.size());
        for (int i = start; i < end; i++) {
            int row = i - start;
            int ry  = listY + row * ROW_H;
            ctx.fill(x + PAD, ry, x + W - PAD, ry + ROW_H - 2, i % 2 == 0 ? 0xFF1E1E1E : 0xFF222222);
            if (listeningSlot == i) ctx.fill(x + PAD, ry, x + W - PAD, ry + ROW_H - 2, 0x33EF4444);
        }

        if (commands.isEmpty()) {
            ctx.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("Нет биндов. Нажмите «+ Добавить бинд»").styled(s -> s.withColor(0x555555).withItalic(true)),
                x + W / 2, listY + listAreaH() / 2 - 4, C_MUTED);
        }

        ctx.fill(x + 1, y + h - FOOTER_H, x + W - 1, y + h - FOOTER_H + 1, C_BORDER);
        super.render(ctx, mouseX, mouseY, delta);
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
