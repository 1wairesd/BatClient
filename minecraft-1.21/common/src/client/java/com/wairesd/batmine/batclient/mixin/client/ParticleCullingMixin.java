package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.BatClientConfig;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleManager;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ParticleManager.class)
public abstract class ParticleCullingMixin {

    @Inject(
        method = "addParticle(Lnet/minecraft/particle/ParticleEffect;DDDDDD)Lnet/minecraft/client/particle/Particle;",
        at = @At("HEAD"),
        cancellable = true
    )
    private void batclient$cullParticle(
        ParticleEffect parameters,
        double x, double y, double z,
        double vx, double vy, double vz,
        CallbackInfoReturnable<Particle> cir
    ) {
        if (!BatClientConfig.get().particleCulling) return;

        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null || mc.player == null) return;

        Vec3d eyes   = mc.player.getEyePos();
        Vec3d target = new Vec3d(x, y, z);

        if (eyes.squaredDistanceTo(target) < 9.0) return;

        BlockHitResult hit = mc.world.raycast(new RaycastContext(
            eyes, target,
            RaycastContext.ShapeType.VISUAL,
            RaycastContext.FluidHandling.NONE,
            mc.player
        ));

        if (hit.getType() == HitResult.Type.BLOCK) {
            cir.setReturnValue(null);
        }
    }
}
