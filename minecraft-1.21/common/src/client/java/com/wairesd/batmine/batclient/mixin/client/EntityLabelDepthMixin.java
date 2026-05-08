package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.BatClientConfig;
import net.minecraft.client.render.entity.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(EntityRenderer.class)
public abstract class EntityLabelDepthMixin {

    private static final String LABEL_TARGET =
        "Lnet/minecraft/class_11659;method_73482(Lnet/minecraft/class_4587;Lnet/minecraft/class_243;ILnet/minecraft/class_2561;ZIDLnet/minecraft/class_12075;)V";

    @ModifyArg(
        method = "renderLabelIfPresent",
        at = @At(value = "INVOKE", target = LABEL_TARGET),
        index = 4
    )
    private boolean batclient$forceDepthTest(boolean seeThrough) {
        if (!BatClientConfig.get().hologramOcclusion) return seeThrough;
        if (!"PIXEL".equals(BatClientConfig.get().hologramOcclusionMode)) return seeThrough;
        return false;
    }

    @ModifyArg(
        method = "renderLabelIfPresent",
        at = @At(value = "INVOKE", target = LABEL_TARGET),
        index = 5
    )
    private int batclient$forceFullbright(int light) {
        if (!BatClientConfig.get().hologramOcclusion) return light;
        if (!"PIXEL".equals(BatClientConfig.get().hologramOcclusionMode)) return light;
        return 0xF000F0;
    }
}
