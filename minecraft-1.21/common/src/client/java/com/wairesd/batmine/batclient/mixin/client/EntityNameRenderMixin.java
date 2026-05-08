package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.BatClientConfig;
import com.wairesd.batmine.batclient.client.optimization.TextRenderCache;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.state.EntityRenderState;
import net.minecraft.entity.Entity;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
public abstract class EntityNameRenderMixin {

    @Inject(method = "updateRenderState(Lnet/minecraft/entity/Entity;Lnet/minecraft/client/render/entity/state/EntityRenderState;F)V",
            at = @At("TAIL"))
    private void batclient$cacheDisplayName(Entity entity, EntityRenderState state, float tickDelta, CallbackInfo ci) {
        if (!BatClientConfig.get().textRenderCache) return;
        if (state.displayName == null) return;

        int entityId  = entity.getId();
        int textHash  = state.displayName.getString().hashCode();
        Text cached   = TextRenderCache.get().getCached(entityId, textHash);

        if (cached == null) {
            TextRenderCache.get().put(entityId, textHash, state.displayName);
        } else {
            state.displayName = cached;
        }
    }
}
