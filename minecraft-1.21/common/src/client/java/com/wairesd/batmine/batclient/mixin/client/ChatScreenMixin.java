package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.chat.ChatPosition;
import com.wairesd.batmine.batclient.client.chat.ChatTabHud;
import com.wairesd.batmine.batclient.client.chat.ChatTabManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChatScreen.class)
public abstract class ChatScreenMixin {

    // Зона захвата края — насколько пикселей от края считается resize-зоной
    private static final int EDGE_HIT   = 6;
    // Цвет индикатора края — тонкая красная линия 1px, почти прозрачная
    private static final int C_EDGE     = 0x88EF4444;
    // Цвет индикатора при активном resize
    private static final int C_EDGE_ACT = 0xCCEF4444;

    // ── mouseClicked ──────────────────────────────────────────────────────────
    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void batclient$mouseClicked(Click click, boolean bl,
                                        CallbackInfoReturnable<Boolean> cir) {
        double mx = click.x(), my = click.y();

        // Клик по вкладкам чата
        ChatTabManager mgr = ChatTabManager.get();
        if (mgr.enabled && !mgr.floatingMode) {
            if (ChatTabHud.get().onClick(mx, my)) {
                cir.setReturnValue(true);
                return;
            }
        }

        ChatPosition pos = ChatPosition.get();
        if (!pos.enabled || click.button() != 0) return;

        ChatBounds b = getBounds();
        boolean onRight  = mx >= b.x2 - EDGE_HIT && mx <= b.x2 + EDGE_HIT
                        && my >= b.y1 && my <= b.y2;
        boolean onBottom = my >= b.y2 - EDGE_HIT && my <= b.y2 + EDGE_HIT
                        && mx >= b.x1 && mx <= b.x2 + EDGE_HIT;

        if (onRight || onBottom) {
            // Начало resize
            pos.resizing      = true;
            pos.resizeRight   = onRight;
            pos.resizeBottom  = onBottom;
            pos.resizeStartMX = (int) mx;
            pos.resizeStartMY = (int) my;
            pos.resizeStartW  = pos.customWidth  > 0 ? pos.customWidth  : b.w;
            pos.resizeStartH  = pos.customHeight > 0 ? pos.customHeight : b.h;
            cir.setReturnValue(true);
            return;
        }

        // Начало drag — клик внутри области чата
        if (mx >= b.x1 && mx <= b.x2 && my >= b.y1 && my <= b.y2) {
            pos.dragging = true;
            pos.dragOffX = (int) mx - pos.offsetX;
            pos.dragOffY = (int) my - pos.offsetY;
            cir.setReturnValue(true);
        }
    }

    // ── render ────────────────────────────────────────────────────────────────
    @Inject(method = "render", at = @At("TAIL"))
    private void batclient$render(DrawContext ctx, int mouseX, int mouseY,
                                   float delta, CallbackInfo ci) {
        ChatPosition pos = ChatPosition.get();
        if (!pos.enabled) return;

        ChatBounds b = getBounds();

        boolean onRight  = mouseX >= b.x2 - EDGE_HIT && mouseX <= b.x2 + EDGE_HIT
                        && mouseY >= b.y1 && mouseY <= b.y2;
        boolean onBottom = mouseY >= b.y2 - EDGE_HIT && mouseY <= b.y2 + EDGE_HIT
                        && mouseX >= b.x1 && mouseX <= b.x2 + EDGE_HIT;

        // Правый край — 1px линия строго снаружи чата (не поверх текста)
        if (onRight || (pos.resizing && pos.resizeRight)) {
            int c = (pos.resizing && pos.resizeRight) ? C_EDGE_ACT : C_EDGE;
            ctx.fill(b.x2, b.y1, b.x2 + 1, b.y2, c);
        }

        // Нижний край — 1px линия строго под чатом
        if (onBottom || (pos.resizing && pos.resizeBottom)) {
            int c = (pos.resizing && pos.resizeBottom) ? C_EDGE_ACT : C_EDGE;
            ctx.fill(b.x1, b.y2, b.x2 + 1, b.y2 + 1, c);
        }

        // Угловой маркер ↘ — только при наведении на угол (не всегда)
        boolean nearCorner = mouseX >= b.x2 - EDGE_HIT && mouseY >= b.y2 - EDGE_HIT
                          && mouseX <= b.x2 + EDGE_HIT && mouseY <= b.y2 + EDGE_HIT;
        if (nearCorner || pos.resizing) {
            // Маленький уголок 4×4px снаружи правого нижнего угла
            ctx.fill(b.x2 - 3, b.y2,     b.x2 + 1, b.y2 + 1, C_EDGE_ACT);
            ctx.fill(b.x2,     b.y2 - 3, b.x2 + 1, b.y2 + 1, C_EDGE_ACT);
        }

        // Размер при активном resize — текст над чатом
        if (pos.resizing) {
            String info = pos.getWidthPx() + " × " + pos.getHeightPx();
            ctx.drawTextWithShadow(MinecraftClient.getInstance().textRenderer,
                Text.literal(info).styled(s -> s.withColor(0xFFEF4444)),
                b.x2 - MinecraftClient.getInstance().textRenderer.getWidth(info),
                b.y1 - 10, 0xFFFFFFFF);
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private ChatBounds getBounds() {
        MinecraftClient mc  = MinecraftClient.getInstance();
        ChatPosition    pos = ChatPosition.get();
        int screenH = mc.getWindow().getScaledHeight();
        int w = pos.getWidthPx();
        int h = pos.getHeightPx();
        int x1 = 2  + pos.offsetX;
        int y2 = screenH - 40 + pos.offsetY;
        int y1 = y2 - h;
        int x2 = x1 + w;
        return new ChatBounds(x1, y1, x2, y2, w, h);
    }

    private record ChatBounds(int x1, int y1, int x2, int y2, int w, int h) {}
}
