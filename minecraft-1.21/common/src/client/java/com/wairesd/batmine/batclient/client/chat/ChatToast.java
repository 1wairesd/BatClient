package com.wairesd.batmine.batclient.client.chat;

import com.wairesd.batmine.batclient.client.gui.RenderUtil;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

/**
 * Небольшой всплывающий тост в углу экрана (напр. "Скопировано").
 * Появляется снизу справа, держится и плавно уходит. Не трогает actionbar.
 */
public class ChatToast {

    private static final ChatToast INSTANCE = new ChatToast();
    public static ChatToast get() { return INSTANCE; }

    private static final long SHOW_MS  = 1500;  // сколько держится полностью
    private static final long FADE_MS  = 300;   // длительность fade in/out

    private static final int C_BG      = 0xE0141416;
    private static final int C_BORDER  = 0xFF2A2A2E;
    private static final int C_ACCENT  = 0xFF22C55E;
    private static final int C_TEXT    = 0xFFF2F2F2;

    private String text = null;
    private long   startMs = 0;

    /** Показать тост. */
    public void show(String message) {
        this.text = message;
        this.startMs = System.currentTimeMillis();
    }

    /** Рисуется каждый кадр из HUD (BatChatRenderer.renderAll в конце). */
    public void render(DrawContext ctx) {
        if (text == null) return;
        long elapsed = System.currentTimeMillis() - startMs;
        long total = FADE_MS + SHOW_MS + FADE_MS;
        if (elapsed > total) { text = null; return; }

        // alpha по фазам
        float alpha;
        if (elapsed < FADE_MS) {
            alpha = elapsed / (float) FADE_MS;
        } else if (elapsed < FADE_MS + SHOW_MS) {
            alpha = 1f;
        } else {
            alpha = 1f - (elapsed - FADE_MS - SHOW_MS) / (float) FADE_MS;
        }
        alpha = MathHelper.clamp(alpha, 0f, 1f);

        MinecraftClient mc = MinecraftClient.getInstance();
        TextRenderer tr = mc.textRenderer;
        int sw = mc.getWindow().getScaledWidth();

        int textW = tr.getWidth(text);
        int boxW = textW + 20;
        int boxH = 18;
        // Появление снизу-вверх на несколько пикселей
        int slide = (int)((1f - alpha) * 6);
        int x = sw / 2 - boxW / 2;
        int y = 12 + slide;

        int a = (int)(alpha * 255) << 24;

        // фон + рамка с учётом alpha
        RenderUtil.drawRoundRect(ctx, x, y, boxW, boxH,
            (C_BG & 0x00FFFFFF) | a, (C_BORDER & 0x00FFFFFF) | a);
        // акцентная точка слева
        ctx.fill(x + 6, y + boxH / 2 - 2, x + 10, y + boxH / 2 + 2,
            (C_ACCENT & 0x00FFFFFF) | a);

        int textColor = (C_TEXT & 0x00FFFFFF) | ((int)(alpha * 255) << 24);
        ctx.drawTextWithShadow(tr, Text.literal(text), x + 14, y + 5, textColor);
    }
}
