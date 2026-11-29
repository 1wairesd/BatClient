package com.wairesd.batmine.batclient.mc12111;

import com.wairesd.batmine.batclient.client.PhysgunBeam;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.render.RenderLayers;

/** Версионная (1.21.11) подмена слоя луча физгана: RenderLayer.getEntityTranslucent стал RenderLayers.entityTranslucent. */
public final class PhysgunBeamInit implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        PhysgunBeam.layers = id -> RenderLayers.entityTranslucent(id);
        PhysgunBeam.glowLayers = id -> RenderLayers.beaconBeam(id, true);
    }
}