package com.wairesd.batmine.batclient.mixin.mc12111;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.wairesd.batmine.batclient.client.chat.ChatManager;
import com.wairesd.batmine.batclient.mc12111.StyleClickInit;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.screen.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Версионный mixin под 1.21.11:
 * 1. Отменяет прямой вызов chatHud.render(...) в ChatScreen (дубль ванильного чата)
 * 2. Регистрирует обработчик клика по стилю (нативный handleClickEvent)
 */
@Mixin(ChatScreen.class)
public abstract class ChatScreenRenderMixin {

    @Inject(method = "init", at = @At("HEAD"))
    private void batclient$registerStyleHandler(CallbackInfo ci) {
        StyleClickInit.register();
    }

    @WrapOperation(
        method = "render",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/hud/ChatHud;render(Lnet/minecraft/client/gui/DrawContext;Lnet/minecraft/client/font/TextRenderer;IIIZZ)V")
    )
    private void batclient$skipVanillaChat(ChatHud instance, DrawContext ctx, TextRenderer tr,
                                            int a, int b, int c, boolean d, boolean e,
                                            Operation<Void> original) {
        if (ChatManager.get().enabled) {
            return;
        }
        original.call(instance, ctx, tr, a, b, c, d, e);
    }
}
