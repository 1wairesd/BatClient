package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.PhysgunViewModel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.OptionsRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Поле зрения руки с физганом (/batview fov), как viewmodel_fov в CS. Меняется только проекция руки;
 * мир рисуется с обычным полем зрения.
 *
 * 26.3: отдельного GameRenderer.getFov(camera, delta, changingFov) больше нет. Руки (и весь 3d-худ)
 * проектируются матрицей, собранной из CameraRenderState.hudFov в самом начале render3dHud, поэтому
 * подменяем именно это поле прямо перед сборкой проекции.
 */
@Mixin(GameRenderer.class)
public abstract class PhysgunHandFovMixin {
    @Inject(method = "render3dHud("
            + "Lnet/minecraft/client/renderer/state/level/CameraRenderState;"
            + "Lnet/minecraft/client/renderer/state/level/PlayerRenderState;"
            + "Lnet/minecraft/client/renderer/state/OptionsRenderState;Z)V",
            at = @At("HEAD"), require = 0)
    private void batclient$handFov(CameraRenderState camera, PlayerRenderState player,
                                   OptionsRenderState options, boolean hudEnabled, CallbackInfo ci) {
        double fov = PhysgunViewModel.handFov();
        if (fov > 0 && camera != null) {
            camera.hudFov = (float) fov;
        }
    }
}
