package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.BatClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ParticleEngine.class)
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
        method = "add(Lnet/minecraft/client/particle/Particle;)V",
        at = @At("HEAD"),
        cancellable = true
    )
    private void batclient$cullParticle(Particle particle, CallbackInfo ci) {
        if (particle == null) return;
        if (!BatClientConfig.get().particleCulling) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;

        // Достаём позицию частицы из её bounding box (центр).
        AABB box = particle.getBoundingBox();
        if (box == null) return;
        Vec3 target = box.getCenter();

        Vec3 eyes = mc.player.getEyePosition();

        // Близкие частицы не трогаем, чтобы не тратить рейкасты и не мигать.
        if (eyes.distanceToSqr(target) < 9.0) return;

        BlockHitResult hit = mc.level.clip(new ClipContext(
            eyes, target,
            ClipContext.Block.VISUAL,
            ClipContext.Fluid.NONE,
            mc.player
        ));

        // Есть блок между глазами и частицей — частица не видна, отменяем добавление.
        if (hit.getType() == HitResult.Type.BLOCK) {
            particle.remove();
            ci.cancel();
        }
    }
}
