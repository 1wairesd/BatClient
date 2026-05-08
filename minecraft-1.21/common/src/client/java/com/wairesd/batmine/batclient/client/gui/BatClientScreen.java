package com.wairesd.batmine.batclient.client.gui;

import com.wairesd.batmine.batclient.client.BatClientConfig;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

public class BatClientScreen extends Screen {

    private static final int W        = 380;
    private static final int TAB_H    = 28;
    private static final int HEADER_H = 44;
    private static final int FOOTER_H = 36;
    private static final int PAD      = 10;
    private static final int BTN_H    = 20;
    private static final int GAP      = 4;
    private static final int CONTENT_H = 280;
    private static final int H = HEADER_H + TAB_H + CONTENT_H + FOOTER_H;
    private static final int ROW_H    = 16;

    private static final int C_BG      = 0xFF111111;
    private static final int C_PANEL   = 0xFF1A1A1A;
    private static final int C_BORDER  = 0xFF333333;
    private static final int C_ACCENT  = 0xFFEF4444;
    private static final int C_ACCENT_D= 0x22EF4444;
    private static final int C_TEXT    = 0xFFF0F0F0;
    private static final int C_MUTED   = 0xFF888888;

    private enum Tab { OPTIMIZATION, QUICK_CHAT }
    private Tab activeTab = Tab.OPTIMIZATION;

    private final Screen parent;
    private ButtonWidget occlusionBtn;
    private ButtonWidget occlusionModeBtn;

    // Scroll state for the binds preview
    private int previewScroll = 0;

    public BatClientScreen(Screen parent) {
        super(Text.literal("BatClient"));
        this.parent = parent;
    }

    private int px() { return this.width  / 2 - W / 2; }
    private int py() { return this.height / 2 - H / 2; }

    // How many rows fit in the preview area
    private int maxPreviewRows() {
        return (CONTENT_H - BTN_H - GAP * 3 - 14 - PAD) / ROW_H;
    }

    // Count non-blank binds
    private int totalBinds() {
        BatClientConfig cfg = BatClientConfig.get();
        int len = Math.min(cfg.quickChatCommands.length, cfg.quickChatKeys.length);
        int total = 0;
        for (int i = 0; i < len; i++) {
            String cmd = cfg.quickChatCommands[i];
            if (cmd != null && !cmd.isBlank()) total++;
        }
        return total;
    }

    @Override
    protected void init() {
        previewScroll = 0;
        rebuildWidgets();
    }

    private void rebuildWidgets() {
        this.clearChildren();
        int x  = px(), y = py();
        int contentY = y + HEADER_H + TAB_H;
        int bw = W - PAD * 2;
        int bx = x + PAD;

        int tabW = W / 2;
        addTabButton(x,        y + HEADER_H, tabW, Tab.OPTIMIZATION, "⚙  Оптимизации");
        addTabButton(x + tabW, y + HEADER_H, tabW, Tab.QUICK_CHAT, "⌨  Бинды");

        if (activeTab == Tab.OPTIMIZATION) {
            buildOptimizationTab(bx, contentY, bw);
        } else {
            buildQuickChatTab(bx, contentY, bw);
        }

        this.addDrawableChild(ButtonWidget.builder(Text.literal("✕  Закрыть"), btn -> this.close())
            .dimensions(x + W / 2 - 50, y + H - FOOTER_H + (FOOTER_H - BTN_H) / 2, 100, BTN_H)
            .build());
    }

    private void addTabButton(int x, int y, int w, Tab tab, String label) {
        boolean active = activeTab == tab;
        this.addDrawableChild(ButtonWidget.builder(
            Text.literal(label).styled(s -> s.withColor(active ? 0xEF4444 : 0xAAAAAA).withBold(active)),
            b -> { activeTab = tab; previewScroll = 0; rebuildWidgets(); }
        ).dimensions(x, y, w, TAB_H).build());
    }

    private void buildOptimizationTab(int bx, int contentY, int bw) {
        int y = contentY + PAD;

        occlusionBtn = ButtonWidget.builder(occlusionText(), btn -> {
            BatClientConfig cfg = BatClientConfig.get();
            cfg.hologramOcclusion = !cfg.hologramOcclusion;
            cfg.save();
            btn.setMessage(occlusionText());
            occlusionModeBtn.visible = cfg.hologramOcclusion;
        })
        .dimensions(bx, y, bw, BTN_H)
        .tooltip(Tooltip.of(Text.literal("Скрывает голограммы за блоками")))
        .build();
        this.addDrawableChild(occlusionBtn);

        occlusionModeBtn = ButtonWidget.builder(occlusionModeText(), btn -> {
            BatClientConfig cfg = BatClientConfig.get();
            cfg.hologramOcclusionMode = switch (cfg.hologramOcclusionMode) {
                case "LINE"  -> "WHOLE";
                case "WHOLE" -> "PIXEL";
                default      -> "LINE";
            };
            cfg.save();
            btn.setMessage(occlusionModeText());
        })
        .dimensions(bx, y + BTN_H + GAP, bw, BTN_H)
        .tooltip(Tooltip.of(Text.literal("Построчно / Целиком / Попиксельно")))
        .build();
        occlusionModeBtn.visible = BatClientConfig.get().hologramOcclusion;
        this.addDrawableChild(occlusionModeBtn);

        int partY = y + BTN_H + GAP + BTN_H + GAP * 3 + 14;
        this.addDrawableChild(ButtonWidget.builder(particleText(), btn -> {
            BatClientConfig cfg = BatClientConfig.get();
            cfg.particleCulling = !cfg.particleCulling;
            cfg.save();
            btn.setMessage(particleText());
        }).dimensions(bx, partY, bw, BTN_H)
          .tooltip(Tooltip.of(Text.literal("Не создаёт частицы за блоками"))).build());

        int netY = partY + BTN_H + GAP * 3 + 14;
        this.addDrawableChild(ButtonWidget.builder(packetDedupText(), btn -> {
            BatClientConfig cfg = BatClientConfig.get();
            cfg.packetDeduplication = !cfg.packetDeduplication;
            cfg.save();
            btn.setMessage(packetDedupText());
        }).dimensions(bx, netY, bw, BTN_H).build());

        this.addDrawableChild(ButtonWidget.builder(textCacheText(), btn -> {
            BatClientConfig cfg = BatClientConfig.get();
            cfg.textRenderCache = !cfg.textRenderCache;
            cfg.save();
            btn.setMessage(textCacheText());
        }).dimensions(bx, netY + BTN_H + GAP, bw, BTN_H).build());

        this.addDrawableChild(ButtonWidget.builder(armorStandSkipText(), btn -> {
            BatClientConfig cfg = BatClientConfig.get();
            cfg.invisibleArmorStandSkip = !cfg.invisibleArmorStandSkip;
            cfg.save();
            btn.setMessage(armorStandSkipText());
        }).dimensions(bx, netY + BTN_H * 2 + GAP * 2, bw, BTN_H).build());
    }

    private void buildQuickChatTab(int bx, int contentY, int bw) {
        int y = contentY + PAD;
        this.addDrawableChild(ButtonWidget.builder(
            Text.literal("✎  Настроить бинды"),
            btn -> this.client.setScreen(new QuickChatScreen(this))
        ).dimensions(bx, y, bw, BTN_H).build());
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (activeTab == Tab.QUICK_CHAT) {
            int total = totalBinds();
            int maxRows = maxPreviewRows();
            if (verticalAmount > 0 && previewScroll > 0) {
                previewScroll--;
                return true;
            }
            if (verticalAmount < 0 && previewScroll + maxRows < total) {
                previewScroll++;
                return true;
            }
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    private Text occlusionText() {
        boolean on = BatClientConfig.get().hologramOcclusion;
        return Text.literal("Скрытие голограмм  ")
            .append(Text.literal(on ? "ВКЛ" : "ВЫКЛ").styled(s -> s.withColor(on ? 0x22C55E : 0x555555).withBold(true)));
    }
    private Text occlusionModeText() {
        return switch (BatClientConfig.get().hologramOcclusionMode) {
            case "LINE"  -> Text.literal("Режим: ").append(Text.literal("Построчно").styled(s -> s.withColor(0xEF4444).withBold(true)));
            case "WHOLE" -> Text.literal("Режим: ").append(Text.literal("Целиком").styled(s -> s.withColor(0xEF4444).withBold(true)));
            default      -> Text.literal("Режим: ").append(Text.literal("Попиксельно").styled(s -> s.withColor(0xEF4444).withBold(true)));
        };
    }
    private Text particleText() {
        boolean on = BatClientConfig.get().particleCulling;
        return Text.literal("Скрытие частиц  ").append(Text.literal(on ? "ВКЛ" : "ВЫКЛ").styled(s -> s.withColor(on ? 0x22C55E : 0x555555).withBold(true)));
    }
    private Text packetDedupText() {
        boolean on = BatClientConfig.get().packetDeduplication;
        return Text.literal("Дедупликация пакетов  ").append(Text.literal(on ? "ВКЛ" : "ВЫКЛ").styled(s -> s.withColor(on ? 0x22C55E : 0x555555).withBold(true)));
    }
    private Text armorStandSkipText() {
        boolean on = BatClientConfig.get().invisibleArmorStandSkip;
        return Text.literal("Пропуск тела ArmorStand  ").append(Text.literal(on ? "ВКЛ" : "ВЫКЛ").styled(s -> s.withColor(on ? 0x22C55E : 0x555555).withBold(true)));
    }
    private Text textCacheText() {
        boolean on = BatClientConfig.get().textRenderCache;
        return Text.literal("Кэш рендера текста  ").append(Text.literal(on ? "ВКЛ" : "ВЫКЛ").styled(s -> s.withColor(on ? 0x22C55E : 0x555555).withBold(true)));
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        this.renderDarkening(ctx);
        int x = px(), y = py();

        ctx.fill(x, y, x + W, y + H, C_PANEL);
        drawBorder(ctx, x, y, W, H, C_BORDER);
        ctx.fill(x + 1, y + 1, x + W - 1, y + 4, C_ACCENT);
        ctx.fill(x + 1, y + 4, x + W - 1, y + HEADER_H, C_BG);
        ctx.drawTextWithShadow(this.textRenderer,
            Text.literal("⚡ BatClient").styled(s -> s.withColor(0xEF4444).withBold(true)),
            x + 16, y + 12, C_TEXT);
        ctx.drawTextWithShadow(this.textRenderer,
            Text.literal("Клиентские оптимизации").styled(s -> s.withColor(0x666666)),
            x + 16, y + 26, C_MUTED);
        drawBadge(ctx, x + W - 68, y + 14, "v1.0");

        int tabBottom = y + HEADER_H + TAB_H;
        ctx.fill(x + 1, tabBottom, x + W - 1, tabBottom + 1, C_BORDER);

        int tabW = W / 2;
        int activeX = (activeTab == Tab.OPTIMIZATION) ? x : x + tabW;
        ctx.fill(activeX + 1, y + HEADER_H + TAB_H - 2, activeX + tabW - 1, y + HEADER_H + TAB_H, C_ACCENT);

        int contentY = tabBottom + 1;
        if (activeTab == Tab.QUICK_CHAT) {
            renderQuickChatPreview(ctx, x, contentY);
        } else {
            renderOptimizationDescriptions(ctx, x, contentY);
        }

        ctx.fill(x + 1, y + H - FOOTER_H, x + W - 1, y + H - FOOTER_H + 1, C_BORDER);
        super.render(ctx, mouseX, mouseY, delta);
    }

    private void renderOptimizationDescriptions(DrawContext ctx, int x, int contentY) {
        int descY1 = contentY + PAD + BTN_H + GAP + BTN_H + GAP;
        if (BatClientConfig.get().hologramOcclusion) {
            String desc = switch (BatClientConfig.get().hologramOcclusionMode) {
                case "LINE"  -> "Скрывает только строки за стеной";
                case "WHOLE" -> "Скрывает всю голограмму если часть за стеной";
                default      -> "GPU обрезает пиксели за блоками";
            };
            ctx.drawTextWithShadow(this.textRenderer,
                Text.literal(desc).styled(s -> s.withColor(0x555555).withItalic(true)),
                x + PAD, descY1, 0xFF888888);
        }
    }

    private void renderQuickChatPreview(DrawContext ctx, int x, int contentY) {
        BatClientConfig cfg = BatClientConfig.get();
        int startY = contentY + PAD + BTN_H + GAP * 3;
        int maxRows = maxPreviewRows();
        int total = totalBinds();

        ctx.drawTextWithShadow(this.textRenderer,
            Text.literal("Назначенные бинды:").styled(s -> s.withColor(0x888888)),
            x + PAD, startY, 0xFF888888);
        int listY = startY + 14;

        // Clamp scroll
        previewScroll = Math.max(0, Math.min(previewScroll, Math.max(0, total - maxRows)));

        int len = Math.min(cfg.quickChatCommands.length, cfg.quickChatKeys.length);
        int shown = 0;
        int skipped = 0;
        for (int i = 0; i < len && shown < maxRows; i++) {
            String cmd = cfg.quickChatCommands[i];
            int key    = cfg.quickChatKeys[i];
            if (cmd == null || cmd.isBlank()) continue;
            if (skipped < previewScroll) { skipped++; continue; }

            String keyName = key >= 0 ? getKeyName(key) : "—";
            ctx.drawTextWithShadow(this.textRenderer,
                Text.literal("[" + keyName + "] " + cmd).styled(s -> s.withColor(0xAAAAAA)),
                x + PAD, listY + shown * ROW_H, 0xFFAAAAAA);
            shown++;
        }

        if (total == 0) {
            ctx.drawTextWithShadow(this.textRenderer,
                Text.literal("Нет назначенных слотов").styled(s -> s.withColor(0x555555).withItalic(true)),
                x + PAD, listY, 0xFF888888);
        }

        // Scrollbar
        if (total > maxRows) {
            int barX = x + W - PAD - 3;
            int barAreaH = maxRows * ROW_H;
            int barH = Math.max(16, barAreaH * maxRows / total);
            int barY = listY + (barAreaH - barH) * previewScroll / Math.max(1, total - maxRows);
            ctx.fill(barX, listY, barX + 3, listY + barAreaH, 0xFF333333);
            ctx.fill(barX, barY, barX + 3, barY + barH, 0xFF666666);

            // Scroll hint
            ctx.drawTextWithShadow(this.textRenderer,
                Text.literal(previewScroll + 1 + "-" + Math.min(previewScroll + maxRows, total) + " / " + total)
                    .styled(s -> s.withColor(0x444444)),
                x + W - PAD - 40, startY, 0xFF444444);
        }
    }

    private String getKeyName(int keycode) {
        String name = org.lwjgl.glfw.GLFW.glfwGetKeyName(keycode, 0);
        if (name != null && !name.isBlank()) return name.toUpperCase();
        return switch (keycode) {
            case org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE         -> "SPACE";
            case org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER         -> "ENTER";
            case org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_SHIFT    -> "LSHIFT";
            case org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_SHIFT   -> "RSHIFT";
            case org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_CONTROL  -> "LCTRL";
            case org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_ALT      -> "LALT";
            case org.lwjgl.glfw.GLFW.GLFW_KEY_F1  -> "F1";  case org.lwjgl.glfw.GLFW.GLFW_KEY_F2  -> "F2";
            case org.lwjgl.glfw.GLFW.GLFW_KEY_F3  -> "F3";  case org.lwjgl.glfw.GLFW.GLFW_KEY_F4  -> "F4";
            case org.lwjgl.glfw.GLFW.GLFW_KEY_F5  -> "F5";  case org.lwjgl.glfw.GLFW.GLFW_KEY_F6  -> "F6";
            case org.lwjgl.glfw.GLFW.GLFW_KEY_F7  -> "F7";  case org.lwjgl.glfw.GLFW.GLFW_KEY_F8  -> "F8";
            case org.lwjgl.glfw.GLFW.GLFW_KEY_F9  -> "F9";  case org.lwjgl.glfw.GLFW.GLFW_KEY_F10 -> "F10";
            case org.lwjgl.glfw.GLFW.GLFW_KEY_F11 -> "F11"; case org.lwjgl.glfw.GLFW.GLFW_KEY_F12 -> "F12";
            default -> "#" + keycode;
        };
    }

    private void drawBorder(DrawContext ctx, int x, int y, int w, int h, int c) {
        ctx.fill(x,         y,         x + w,     y + 1,     c);
        ctx.fill(x,         y + h - 1, x + w,     y + h,     c);
        ctx.fill(x,         y,         x + 1,     y + h,     c);
        ctx.fill(x + w - 1, y,         x + w,     y + h,     c);
    }

    private void drawBadge(DrawContext ctx, int x, int y, String text) {
        int tw = this.textRenderer.getWidth(text) + 12;
        ctx.fill(x, y, x + tw, y + 14, C_ACCENT_D);
        drawBorder(ctx, x, y, tw, 14, C_ACCENT);
        ctx.drawCenteredTextWithShadow(this.textRenderer,
            Text.literal(text).styled(s -> s.withColor(0xEF4444)), x + tw / 2, y + 3, C_TEXT);
    }

    @Override public void close() { this.client.setScreen(parent); }
    @Override public boolean shouldPause() { return true; }
}
