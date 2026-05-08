package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.BatClientConfig;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.entity.DisplayEntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(value = DisplayEntityRenderer.TextDisplayEntityRenderer.class, remap = false)
public abstract class TextDisplayRendererMixin {

    @ModifyArg(
        method = "method_49056",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/class_11785;method_73478(Lnet/minecraft/class_4587;FFLnet/minecraft/class_5481;ZLnet/minecraft/class_327$class_6415;IIII)V"
        ),
        index = 5,
        remap = false
    )
    private TextRenderer.TextLayerType batclient$blockSeeThrough(TextRenderer.TextLayerType layerType) {
        if (!BatClientConfig.get().hologramOcclusion) return layerType;
        if (layerType == TextRenderer.TextLayerType.SEE_THROUGH) {
            return TextRenderer.TextLayerType.POLYGON_OFFSET;
        }
        return layerType;
    }
}
