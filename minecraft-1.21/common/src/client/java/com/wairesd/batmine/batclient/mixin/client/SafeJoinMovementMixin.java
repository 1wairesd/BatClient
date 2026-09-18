package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.SafeJoinManager;
import net.minecraft.client.network.ClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Пока SafeJoin активен — не отправляем серверу пакеты движения игрока.
 * Это ровно то же поведение, что при открытом меню ESC: сервер не получает
 * обновлений позиции и не срабатывает проверка "moved too quickly".
 */
@Mixin(ClientPlayerEntity.class)
public abstract class SafeJoinMovementMixin {

    @Inject(method = "sendMovementPackets", at = @At("HEAD"), cancellable = true)
    private void batclient$blockMovementPackets(CallbackInfo ci) {
        if (SafeJoinManager.get().shouldBlockMovement()) {
            ci.cancel();
        }
    }
}
