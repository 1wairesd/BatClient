package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.optimization.EntityMetadataDeduplicator;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.EntityPositionS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayNetworkHandler.class)
public abstract class EntityMoveMixin {

    @Inject(method = "onEntityPosition", at = @At("HEAD"))
    private void batclient$onEntityPosition(EntityPositionS2CPacket packet, CallbackInfo ci) {
        EntityMetadataDeduplicator.get().onEntityMoved(packet.entityId());
    }

    @Inject(method = "onEntity", at = @At("HEAD"))
    private void batclient$onEntityMove(EntityS2CPacket packet, CallbackInfo ci) {
        if (!packet.isPositionChanged()) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null) return;
        net.minecraft.entity.Entity entity = packet.getEntity(mc.world);
        if (entity != null) EntityMetadataDeduplicator.get().onEntityMoved(entity.getId());
    }
}
