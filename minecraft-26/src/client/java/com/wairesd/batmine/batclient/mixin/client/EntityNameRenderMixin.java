package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.BatClientConfig;
import com.wairesd.batmine.batclient.client.optimization.TextRenderCache;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
public abstract class EntityNameRenderMixin {

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;F)V",
            at = @At("TAIL"))
    private void batclient$cacheDisplayName(Entity entity, EntityRenderState state, float tickDelta, CallbackInfo ci) {
        if (!BatClientConfig.get().textRenderCache) return;
        if (state.nameTag == null) return;

        int entityId  = entity.getId();
        int textHash  = state.nameTag.getString().hashCode();
        Component cached   = TextRenderCache.get().getCached(entityId, textHash);

        if (cached == null) {
            TextRenderCache.get().put(entityId, textHash, state.nameTag);
        } else {
            state.nameTag = cached;
        }
    }
}
