package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.PhysgunViewModel;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Поле зрения руки с физганом (/batview fov), как viewmodel_fov в CS. Меняется только проекция руки
 * (getFov с changingFov = false); мир рисуется с обычным полем зрения.
 */
@Mixin(GameRenderer.class)
public abstract class PhysgunHandFovMixin {
    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true, require = 0)
    private void batclient$handFov(Camera camera, float tickDelta, boolean changingFov,
                                   CallbackInfoReturnable<Float> cir) {
        if (changingFov) {
            return;
        }
        double fov = PhysgunViewModel.handFov();
        if (fov > 0) {
            cir.setReturnValue((float) fov);
        }
    }
}