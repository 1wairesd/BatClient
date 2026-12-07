package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.BatClientConfig;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.entity.DisplayRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(DisplayRenderer.TextDisplayRenderer.class)
public abstract class TextDisplayRendererMixin {

    // 26.3: текст хологи отдаётся в SubmitNodeCollector.submitText(..., Font$DisplayMode, ...),
    // режим лежит 5-м аргументом. Метод-владелец — submitInner (мост к типизированной версии).
    @ModifyArg(
        method = "submitInner("
            + "Lnet/minecraft/client/renderer/entity/state/TextDisplayEntityRenderState;"
            + "Lcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/client/renderer/SubmitNodeCollector;IF)V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitText(Lcom/mojang/blaze3d/vertex/PoseStack;FFLnet/minecraft/util/FormattedCharSequence;ZLnet/minecraft/client/gui/Font$DisplayMode;IIII)V"
        ),
        index = 5
    )
    private Font.DisplayMode batclient$blockSeeThrough(Font.DisplayMode layerType) {
        if (!BatClientConfig.get().hologramOcclusion) return layerType;
        if (layerType == Font.DisplayMode.SEE_THROUGH) {
            return Font.DisplayMode.POLYGON_OFFSET;
        }
        return layerType;
    }
}
