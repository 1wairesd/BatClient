package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.optimization.EntityMetadataDeduplicator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class EntityMoveMixin {

    @Inject(method = "handleTeleportEntity", at = @At("HEAD"))
    private void batclient$onEntityPosition(ClientboundTeleportEntityPacket packet, CallbackInfo ci) {
        EntityMetadataDeduplicator.get().onEntityMoved(packet.id());
    }

    @Inject(method = "handleMoveEntity", at = @At("HEAD"))
    private void batclient$onEntityMove(ClientboundMoveEntityPacket packet, CallbackInfo ci) {
        if (!packet.hasPosition()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        net.minecraft.world.entity.Entity entity = packet.getEntity(mc.level);
        if (entity != null) EntityMetadataDeduplicator.get().onEntityMoved(entity.getId());
    }
}
