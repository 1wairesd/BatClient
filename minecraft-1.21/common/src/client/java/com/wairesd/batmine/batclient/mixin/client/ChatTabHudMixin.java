package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.chat.ChatPosition;
import com.wairesd.batmine.batclient.client.chat.ChatTabHud;
import com.wairesd.batmine.batclient.client.chat.ChatTabManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InGameHud.class)
public abstract class ChatTabHudMixin {

    @Shadow @Final private MinecraftClient client;

    /** Перед рендером чата — применяем матричный сдвиг. */
    @Inject(method = "renderChat", at = @At("HEAD"))
    private void batclient$preChatRender(DrawContext ctx,
                                          RenderTickCounter tickCounter,
                                          CallbackInfo ci) {
        ChatPosition pos = ChatPosition.get();
        if (!pos.enabled || (pos.offsetX == 0 && pos.offsetY == 0)) return;
        ctx.getMatrices().pushMatrix();
        ctx.getMatrices().translate(pos.offsetX, pos.offsetY);
    }

    /** После рендера чата — убираем матрицу и рисуем вкладки. */
    @Inject(method = "renderChat", at = @At("TAIL"))
    private void batclient$postChatRender(DrawContext ctx,
                                           RenderTickCounter tickCounter,
                                           CallbackInfo ci) {
        ChatPosition pos = ChatPosition.get();

        // Убираем матрицу если применяли
        if (pos.enabled && (pos.offsetX != 0 || pos.offsetY != 0)) {
            ctx.getMatrices().popMatrix();
        }

        // Вкладки над чатом
        ChatTabManager mgr = ChatTabManager.get();
        if (!mgr.enabled || mgr.floatingMode) return;

        int screenH = client.getWindow().getScaledHeight();
        int screenW = client.getWindow().getScaledWidth();
        int chatX   = 2 + (pos.enabled ? pos.offsetX : 0);
        int chatY   = screenH - 40 + (pos.enabled ? pos.offsetY : 0);
        int chatW   = pos.getWidthPx();

        double mx = client.mouse.getX() * screenW / client.getWindow().getWidth();
        double my = client.mouse.getY() * screenH / client.getWindow().getHeight();

        ChatTabHud.get().render(ctx, (int) mx, (int) my, chatX, chatY, chatW);
    }
}
