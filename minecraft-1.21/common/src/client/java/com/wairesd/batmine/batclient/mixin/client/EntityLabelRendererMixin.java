package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.BatClientConfig;
import com.wairesd.batmine.batclient.client.optimization.HologramOcclusionCaches;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.state.EntityRenderState;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Перекрытие меток невидимых стоек (1.21.11). Сам миксин состояния не хранит: кеши лучей
 * живут в {@link HologramOcclusionCaches}, у которого одна точка сброса (§10, §13).
 */
@Mixin(EntityRenderer.class)
public abstract class EntityLabelRendererMixin {

    @Inject(method = "renderLabelIfPresent", at = @At("HEAD"), cancellable = true)
    private void batclient$occludeHologramLabel(
        EntityRenderState state,
        MatrixStack matrices,
        OrderedRenderCommandQueue renderQueue,
        CameraRenderState cameraState,
        CallbackInfo ci
    ) {
        if (!BatClientConfig.get().hologramOcclusion) return;
        if (!state.invisible) return;
        if (state.nameLabelPos == null) return;

        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null || mc.player == null) return;

        String mode = BatClientConfig.get().hologramOcclusionMode;
        if ("PIXEL".equals(mode)) return;

        Vec3d eyes  = mc.player.getEyePos();
        Vec3d label = new Vec3d(state.x, state.y, state.z).add(state.nameLabelPos);
        boolean thisOccluded = isOccluded(mc, eyes, label);

        if ("LINE".equals(mode)) {
            if (thisOccluded) ci.cancel();
        } else {
            if (isAnyNearbyLineOccluded(mc, eyes, state)) ci.cancel();
        }
    }

    private boolean isOccluded(MinecraftClient mc, Vec3d eyes, Vec3d target) {
        HologramOcclusionCaches.Slot cache = HologramOcclusionCaches.LABEL;
        cache.beginFrame((int)(mc.world.getTime() % 2));

        long key = Double.doubleToRawLongBits(target.x) ^ (Double.doubleToRawLongBits(target.y) * 31) ^ (Double.doubleToRawLongBits(target.z) * 961);
        Boolean cached = cache.get(key);
        if (cached != null) return cached;

        BlockHitResult hit = mc.world.raycast(new RaycastContext(
            eyes, target,
            RaycastContext.ShapeType.VISUAL,
            RaycastContext.FluidHandling.NONE,
            mc.player
        ));
        boolean result = hit.getType() == HitResult.Type.BLOCK;
        cache.put(key, result);
        return result;
    }

    private boolean isAnyNearbyLineOccluded(MinecraftClient mc, Vec3d eyes, EntityRenderState state) {
        HologramOcclusionCaches.Slot cache = HologramOcclusionCaches.NEARBY;
        cache.beginFrame(mc.world.getTime() > 0 ? (int)(mc.world.getTime() % 3) : 0);

        long key = ((long)(int)state.x) | ((long)(int)state.y << 20) | ((long)(int)state.z << 40);
        Boolean cached = cache.get(key);
        if (cached != null) return cached;

        Box searchBox = new Box(
            state.x - 0.5, state.y - 4, state.z - 0.5,
            state.x + 0.5, state.y + 4, state.z + 0.5
        );
        List<ArmorStandEntity> nearby = mc.world.getEntitiesByClass(
            ArmorStandEntity.class, searchBox,
            e -> e.isInvisible() && e.hasCustomName()
        );
        boolean result = false;
        for (ArmorStandEntity stand : nearby) {
            Vec3d linePos = new Vec3d(stand.getX(), stand.getY() + stand.getHeight() + 0.1, stand.getZ());
            if (isOccluded(mc, eyes, linePos)) { result = true; break; }
        }
        cache.put(key, result);
        return result;
    }
}
