package com.wairesd.batmine.batclient.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wairesd.batmine.batclient.client.BatClientConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

@Mixin(EntityRenderer.class)
public abstract class EntityLabelRendererMixin {

    // 26.3: submitNameTag переименован в submitNameDisplay; четырёхаргументная версия
    // только делегирует пятиаргументной, поэтому целимся в неё (иначе cancel бессилен).
    @Inject(method = "submitNameDisplay("
            + "Lnet/minecraft/client/renderer/entity/state/EntityRenderState;"
            + "Lcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/client/renderer/SubmitNodeCollector;"
            + "Lnet/minecraft/client/renderer/state/level/CameraRenderState;I)V",
            at = @At("HEAD"), cancellable = true)
    private void batclient$occludeHologramLabel(
        EntityRenderState state,
        PoseStack matrices,
        SubmitNodeCollector renderQueue,
        CameraRenderState cameraState,
        int extra,
        CallbackInfo ci
    ) {
        if (!BatClientConfig.get().hologramOcclusion) return;
        if (!state.isInvisible) return;
        if (state.nameTagAttachment == null) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;

        String mode = BatClientConfig.get().hologramOcclusionMode;
        if ("PIXEL".equals(mode)) return;

        Vec3 eyes  = mc.player.getEyePosition();
        Vec3 label = new Vec3(state.x, state.y, state.z).add(state.nameTagAttachment);
        boolean thisOccluded = isOccluded(mc, eyes, label);

        if ("LINE".equals(mode)) {
            if (thisOccluded) ci.cancel();
        } else {
            if (isAnyNearbyLineOccluded(mc, eyes, state)) ci.cancel();
        }
    }

    private static final it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap lineCache = new it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap();
    private static int lineCacheFrame = -1;

    private boolean isOccluded(Minecraft mc, Vec3 eyes, Vec3 target) {
        int frame = (int)(mc.level.getGameTime() % 2);
        if (frame != lineCacheFrame) { lineCache.clear(); lineCacheFrame = frame; }

        long key = Double.doubleToRawLongBits(target.x) ^ (Double.doubleToRawLongBits(target.y) * 31) ^ (Double.doubleToRawLongBits(target.z) * 961);
        if (lineCache.containsKey(key)) return lineCache.get(key);

        BlockHitResult hit = mc.level.clip(new ClipContext(
            eyes, target,
            ClipContext.Block.VISUAL,
            ClipContext.Fluid.NONE,
            mc.player
        ));
        boolean result = hit.getType() == HitResult.Type.BLOCK;
        lineCache.put(key, result);
        return result;
    }

    private static final it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap wholeCache = new it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap();
    private static int wholeCacheFrame = 0;

    private boolean isAnyNearbyLineOccluded(Minecraft mc, Vec3 eyes, EntityRenderState state) {
        int currentFrame = mc.level.getGameTime() > 0 ? (int)(mc.level.getGameTime() % 3) : 0;
        if (currentFrame != wholeCacheFrame) { wholeCache.clear(); wholeCacheFrame = currentFrame; }

        long key = ((long)(int)state.x) | ((long)(int)state.y << 20) | ((long)(int)state.z << 40);
        if (wholeCache.containsKey(key)) return wholeCache.get(key);

        AABB searchBox = new AABB(
            state.x - 0.5, state.y - 4, state.z - 0.5,
            state.x + 0.5, state.y + 4, state.z + 0.5
        );
        List<ArmorStand> nearby = mc.level.getEntitiesOfClass(
            ArmorStand.class, searchBox,
            e -> e.isInvisible() && e.hasCustomName()
        );
        boolean result = false;
        for (ArmorStand stand : nearby) {
            Vec3 linePos = new Vec3(stand.getX(), stand.getY() + stand.getBbHeight() + 0.1, stand.getZ());
            if (isOccluded(mc, eyes, linePos)) { result = true; break; }
        }
        wholeCache.put(key, result);
        return result;
    }
}
