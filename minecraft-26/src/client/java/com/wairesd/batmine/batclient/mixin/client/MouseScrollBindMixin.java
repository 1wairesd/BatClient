package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.PhysgunScroll;
import com.wairesd.batmine.batclient.client.QuickChatHandler;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Ловит прокрутку колеса мыши в игре, чтобы бинды можно было вешать на колесо.
 * Передаёт вертикальное направление в QuickChatHandler.
 */
@Mixin(MouseHandler.class)
public abstract class MouseScrollBindMixin {

    // require = 0: если сигнатура onMouseScroll в этой версии отличается, миксин
    // просто не применится, а не крашнет игру. Клавиши/мышь-кнопки продолжат работать.
    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true, require = 0)
    private void batclient$onScroll(long window, double horizontal, double vertical, CallbackInfo ci) {
        QuickChatHandler.onScroll(vertical);
        // BatPhysgun: пока игрок держит объект, колесо двигает объект, а не слот хотбара
        if (PhysgunScroll.onScroll(vertical)) {
            ci.cancel();
        }
    }
}
