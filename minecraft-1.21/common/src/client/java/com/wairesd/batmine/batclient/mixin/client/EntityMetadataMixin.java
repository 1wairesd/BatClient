package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.BatClientConfig;
import com.wairesd.batmine.batclient.client.optimization.EntityMetadataDeduplicator;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.network.packet.s2c.play.EntityTrackerUpdateS2CPacket;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.Optional;

@Mixin(ClientPlayNetworkHandler.class)
public abstract class EntityMetadataMixin {

    @Inject(method = "onEntityTrackerUpdate", at = @At("HEAD"), cancellable = true)
    private void batclient$deduplicateMetadata(EntityTrackerUpdateS2CPacket packet, CallbackInfo ci) {
        if (!BatClientConfig.get().packetDeduplication) return;

        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null) return;

        Entity entity = mc.world.getEntityById(packet.id());
        if (!(entity instanceof ArmorStandEntity stand)) return;
        if (!stand.isInvisible()) return;

        List<DataTracker.SerializedEntry<?>> entries = packet.trackedValues();
        if (entries == null || entries.isEmpty()) return;

        int hash = computeContentHash(entries);
        if (hash == 0) return;

        if (EntityMetadataDeduplicator.get().shouldSkip(packet.id(), hash)) {
            ci.cancel();
        }
    }

    @SuppressWarnings("unchecked")
    private int computeContentHash(List<DataTracker.SerializedEntry<?>> entries) {
        int hash = 0;
        for (DataTracker.SerializedEntry<?> entry : entries) {
            Object value = entry.value();
            if (value instanceof Optional<?> opt) {
                if (opt.isPresent() && opt.get() instanceof Text text) {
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
