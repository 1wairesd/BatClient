package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.BatClientConfig;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleManager;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ParticleManager.class)
public abstract class ParticleCullingMixin {

    /**
     * Отменяем добавление уже созданной частицы, если она за блоком.
     *
     * ВАЖНО: перехватываем именно addParticle(Particle), а НЕ фабричный
     * addParticle(ParticleEffect, ...). Возврат null из фабричного метода
     * оставлял частицы в полу-инициализированном состоянии (spriteProvider == null)
     * и приводил к NPE в SpriteBillboardParticle.tick(). Здесь частица либо
     * целиком добавляется, либо целиком не добавляется — без битого состояния.
     */
    @Inject(
        method = "addParticle(Lnet/minecraft/client/particle/Particle;)V",
        at = @At("HEAD"),
        cancellable = true
    )
    private void batclient$cullParticle(Particle particle, CallbackInfo ci) {
        if (particle == null) return;
        if (!BatClientConfig.get().particleCulling) return;

        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null || mc.player == null) return;

        // Достаём позицию частицы из её bounding box (центр).
        Box box = particle.getBoundingBox();
        if (box == null) return;
        Vec3d target = box.getCenter();

        Vec3d eyes = mc.player.getEyePos();

        // Близкие частицы не трогаем, чтобы не тратить рейкасты и не мигать.
        if (eyes.squaredDistanceTo(target) < 9.0) return;

        BlockHitResult hit = mc.world.raycast(new RaycastContext(
            eyes, target,
            RaycastContext.ShapeType.VISUAL,
            RaycastContext.FluidHandling.NONE,
            mc.player
        ));

        // Есть блок между глазами и частицей — частица не видна, отменяем добавление.
        if (hit.getType() == HitResult.Type.BLOCK) {
            particle.markDead();
            ci.cancel();
        }
    }
}
