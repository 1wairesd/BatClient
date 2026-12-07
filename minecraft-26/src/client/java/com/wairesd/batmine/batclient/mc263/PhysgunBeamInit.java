package com.wairesd.batmine.batclient.mc263;

import com.wairesd.batmine.batclient.client.PhysgunBeam;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/** Версионная (26.3) подмена слоя луча физгана: слои переехали в net.minecraft.client.renderer.rendertype. */
public final class PhysgunBeamInit implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        PhysgunBeam.layers = id -> RenderTypes.entityTranslucent(id);
        PhysgunBeam.glowLayers = id -> RenderTypes.beaconBeam(id, true);
    }
}