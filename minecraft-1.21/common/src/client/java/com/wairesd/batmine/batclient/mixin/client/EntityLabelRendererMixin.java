package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.BatClientConfig;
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

    private static final it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap lineCache = new it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap();
    private static int lineCacheFrame = -1;

    private boolean isOccluded(MinecraftClient mc, Vec3d eyes, Vec3d target) {
        int frame = (int)(mc.world.getTime() % 2);
        if (frame != lineCacheFrame) { lineCache.clear(); lineCacheFrame = frame; }

        long key = Double.doubleToRawLongBits(target.x) ^ (Double.doubleToRawLongBits(target.y) * 31) ^ (Double.doubleToRawLongBits(target.z) * 961);
        if (lineCache.containsKey(key)) return lineCache.get(key);

        BlockHitResult hit = mc.world.raycast(new RaycastContext(
            eyes, target,
            RaycastContext.ShapeType.VISUAL,
            RaycastContext.FluidHandling.NONE,
            mc.player
        ));
        boolean result = hit.getType() == HitResult.Type.BLOCK;
        lineCache.put(key, result);
        return result;
    }

    private static final it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap wholeCache = new it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap();
    private static int wholeCacheFrame = 0;

    private boolean isAnyNearbyLineOccluded(MinecraftClient mc, Vec3d eyes, EntityRenderState state) {
        int currentFrame = mc.world.getTime() > 0 ? (int)(mc.world.getTime() % 3) : 0;
        if (currentFrame != wholeCacheFrame) { wholeCache.clear(); wholeCacheFrame = currentFrame; }

        long key = ((long)(int)state.x) | ((long)(int)state.y << 20) | ((long)(int)state.z << 40);
        if (wholeCache.containsKey(key)) return wholeCache.get(key);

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
        wholeCache.put(key, result);
        return result;
    }
}
