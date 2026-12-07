package com.wairesd.batmine.batclient.mixin.mc263;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.wairesd.batmine.batclient.client.chat.ChatManager;
import com.wairesd.batmine.batclient.mc263.StyleClickInit;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Версионный mixin под 26.3:
 * 1. Отменяет прямой вызов chat.extractRenderState(...) в ChatScreen (дубль ванильного чата)
 * 2. Регистрирует обработчик клика по стилю (нативный handleClickEvent)
 */
@Mixin(ChatScreen.class)
public abstract class ChatScreenRenderMixin {

    @Inject(method = "init", at = @At("HEAD"))
    private void batclient$registerStyleHandler(CallbackInfo ci) {
        StyleClickInit.register();
    }

    @WrapOperation(
        method = "extractRenderState",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/ChatComponent;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;IIILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;Z)V")
    )
    private void batclient$skipVanillaChat(ChatComponent instance, GuiGraphicsExtractor ctx, Font tr,
                                            int a, int b, int c, ChatComponent.DisplayMode mode, boolean d,
                                            Operation<Void> original) {
        if (ChatManager.get().enabled) {
            return;
        }
        original.call(instance, ctx, tr, a, b, c, mode, d);
    }
}
