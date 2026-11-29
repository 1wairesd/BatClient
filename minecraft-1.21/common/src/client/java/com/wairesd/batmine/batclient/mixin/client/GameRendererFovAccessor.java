package com.wairesd.batmine.batclient.mixin.client;

import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Поле зрения мира (с ускорением/полётом) и руки (всегда без него): нужно, чтобы луч совпадал со стволом. */
@Mixin(GameRenderer.class)
public interface GameRendererFovAccessor {
    @Invoker("getFov")
    float batclient$getFov(Camera camera, float tickDelta, boolean changingFov);
}