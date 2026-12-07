package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.BatClientConfig;
import net.minecraft.client.renderer.entity.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(EntityRenderer.class)
public abstract class EntityLabelDepthMixin {

    // 26.3: имена реальные (обфускации нет).
    // В EntityRenderer есть ДВА метода submitNameDisplay (4-аргументный только делегирует),
    // поэтому целимся строго по дескрипту в пятиаргументный — иначе Mixin не найдёт
    // точку вставке в делегате и падает весь миксин.
    private static final String LABEL_METHOD = "submitNameDisplay("
        + "Lnet/minecraft/client/renderer/entity/state/EntityRenderState;"
        + "Lcom/mojang/blaze3d/vertex/PoseStack;"
        + "Lnet/minecraft/client/renderer/SubmitNodeCollector;"
        + "Lnet/minecraft/client/renderer/state/level/CameraRenderState;I)V";

    // Внутри пятьаргументного submitNameDisplay ровно два вызова submitNameTag:
    // 0 — score-табличка сбоку, 1 — сам нэймтег. Правим оба.
    private static final String LABEL_TARGET =
        "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitNameTag(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/phys/Vec3;ILnet/minecraft/network/chat/Component;ZILnet/minecraft/client/renderer/state/level/CameraRenderState;)V";

    @ModifyArg(
        method = LABEL_METHOD,
        at = @At(value = "INVOKE", target = LABEL_TARGET, ordinal = 0),
        index = 4
    )
    private boolean batclient$forceDepthTestScore(boolean seeThrough) {
        return batclient$seeThrough(seeThrough);
    }

    @ModifyArg(
        method = LABEL_METHOD,
        at = @At(value = "INVOKE", target = LABEL_TARGET, ordinal = 1),
        index = 4
    )
    private boolean batclient$forceDepthTestName(boolean seeThrough) {
        return batclient$seeThrough(seeThrough);
    }

    @ModifyArg(
        method = LABEL_METHOD,
        at = @At(value = "INVOKE", target = LABEL_TARGET, ordinal = 0),
        index = 5
    )
    private int batclient$forceFullbrightScore(int light) {
        return batclient$light(light);
    }

    @ModifyArg(
        method = LABEL_METHOD,
        at = @At(value = "INVOKE", target = LABEL_TARGET, ordinal = 1),
        index = 5
    )
    private int batclient$forceFullbrightName(int light) {
        return batclient$light(light);
    }

    /** PIXEL-режим: метка уходит под зацикливание глубины (не светится сквозь стены). */
    private static boolean batclient$seeThrough(boolean seeThrough) {
        if (!BatClientConfig.get().hologramOcclusion) return seeThrough;
        if (!"PIXEL".equals(BatClientConfig.get().hologramOcclusionMode)) return seeThrough;
        return false;
    }

    /** Тот же режим: fullbright, чтобы метка не разъезжалась по освещению. */
    private static int batclient$light(int light) {
        if (!BatClientConfig.get().hologramOcclusion) return light;
        if (!"PIXEL".equals(BatClientConfig.get().hologramOcclusionMode)) return light;
        return 0xF000F0;
    }
}
