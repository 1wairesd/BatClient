package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.MouseButtonTracker;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Копит состояния кнопок мыши (в 26.x нет glfw-поллинга) — нужно для
 * режима "зажать и спамить" на кнопки мыши в QuickChatHandler.
 */
@Mixin(MouseHandler.class)
public abstract class MouseButtonTrackerMixin {

    @Inject(method = "onButton", at = @At("HEAD"), require = 0)
    private void batclient$trackButton(long window, net.minecraft.client.input.MouseButtonInfo info, int action, CallbackInfo ci) {
        MouseButtonTracker.onButton(info.button(), action);
    }
}
