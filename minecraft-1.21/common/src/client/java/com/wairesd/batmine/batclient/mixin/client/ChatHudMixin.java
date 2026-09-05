package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.chat.ChatTabManager;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChatHud.class)
public abstract class ChatHudMixin {

    /**
     * Перехватываем публичный addMessage(Text) — он вызывается для каждого
     * нового сообщения в чате. Передаём в ChatTabManager для фильтрации.
     */
    @Inject(
        method = "addMessage(Lnet/minecraft/text/Text;)V",
        at = @At("HEAD")
    )
    private void batclient$onAddMessage(Text message, CallbackInfo ci) {
        ChatTabManager mgr = ChatTabManager.get();
        if (mgr.enabled) {
            mgr.onMessage(message);
        }
    }
}
