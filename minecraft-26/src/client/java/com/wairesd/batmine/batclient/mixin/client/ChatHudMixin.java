package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.chat.ChatManager;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Перехват новых сообщений чата для раздачи по окнам/вкладкам. */
@Mixin(ChatComponent.class)
public abstract class ChatHudMixin {

    // 26.3: публичного addMessage(Component) больше нет — все пути сообщения
    // (игрок/система/клиент) идут через приватный addMessage(...).
    @Inject(method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/multiplayer/chat/GuiMessageSource;Lnet/minecraft/client/multiplayer/chat/GuiMessageTag;)V",
            at = @At("HEAD"))
    private void batclient$onAddMessage(Component message,
                                       net.minecraft.network.chat.MessageSignature signature,
                                       net.minecraft.client.multiplayer.chat.GuiMessageSource source,
                                       net.minecraft.client.multiplayer.chat.GuiMessageTag tag,
                                       CallbackInfo ci) {
        ChatManager mgr = ChatManager.get();
        if (mgr.enabled) {
            mgr.onMessage(message);
        }
    }
}
