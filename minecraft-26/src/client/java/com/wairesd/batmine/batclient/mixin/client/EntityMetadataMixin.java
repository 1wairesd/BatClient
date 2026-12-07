package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.BatClientConfig;
import com.wairesd.batmine.batclient.client.optimization.EntityMetadataDeduplicator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;

@Mixin(ClientPacketListener.class)
public abstract class EntityMetadataMixin {

    @Inject(method = "handleSetEntityData", at = @At("HEAD"), cancellable = true)
    private void batclient$deduplicateMetadata(ClientboundSetEntityDataPacket packet, CallbackInfo ci) {
        if (!BatClientConfig.get().packetDeduplication) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        Entity entity = mc.level.getEntity(packet.id());
        if (!(entity instanceof ArmorStand stand)) return;
        if (!stand.isInvisible()) return;

        List<SynchedEntityData.DataValue<?>> entries = packet.packedItems();
        if (entries == null || entries.isEmpty()) return;

        int hash = computeContentHash(entries);
        if (hash == 0) return;

        if (EntityMetadataDeduplicator.get().shouldSkip(packet.id(), hash)) {
            ci.cancel();
        }
    }

    @SuppressWarnings("unchecked")
    private int computeContentHash(List<SynchedEntityData.DataValue<?>> entries) {
        int hash = 0;
        for (SynchedEntityData.DataValue<?> entry : entries) {
            Object value = entry.value();
            if (value instanceof Optional<?> opt) {
                if (opt.isPresent() && opt.get() instanceof Component text) {
                    hash = hash * 31 + text.getString().hashCode();
                }
            } else if (value instanceof Boolean b) {
                hash = hash * 31 + b.hashCode();
            } else if (value instanceof Byte b) {
                hash = hash * 31 + b.hashCode();
            }
        }
        return hash;
    }
}
