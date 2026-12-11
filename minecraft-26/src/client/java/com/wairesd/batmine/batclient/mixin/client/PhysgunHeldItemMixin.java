package com.wairesd.batmine.batclient.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wairesd.batmine.batclient.client.BatClientConfig;
import com.wairesd.batmine.batclient.client.PhysgunViewModel;
import com.wairesd.batmine.batclient.core.config.ClientSettings;
import com.wairesd.batmine.batclient.core.physgun.ViewModelProfile;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Сдвиг рук от первого лица (/batview), как viewmodel_offset в CS: свой набор для физгана и свой для всего
 * остального, включая пустую руку. Матрица сдвигается в начале и возвращается в конце метода.
 *
 * 26.3: ItemInHandRenderer заменён на FirstPersonHandsAndItemsRenderer, рука с предметом отдаётся
 * в private submitArmWithItem — целимся в неё по полному дескриптору.
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class PhysgunHeldItemMixin {
    @Unique
    private boolean batclient$pushed;

    @Inject(method = "submitArmWithItem("
            + "Lnet/minecraft/client/renderer/state/level/PlayerRenderState;"
            + "Lnet/minecraft/client/renderer/state/level/FirstPersonHandsAndItemsRenderState;"
            + "FFLnet/minecraft/world/InteractionHand;"
            + "FLnet/minecraft/world/item/ItemStack;"
            + "FLcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V",
            at = @At("HEAD"), require = 0)
    private void batclient$offsetStart(PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState hands,
                                       float tickDelta, float pitch, InteractionHand hand,
                                       float swingProgress, ItemStack item, float equipProgress,
                                       PoseStack matrices, SubmitNodeCollector queue, int light,
                                       CallbackInfo ci) {
        batclient$pushed = false;
        ViewModelProfile view = PhysgunViewModel.profileFor(item);
        ClientSettings cfg = BatClientConfig.get();
        if (!view.hasOffset(cfg)) {
            return;
        }
        HumanoidArm main = playerState != null && playerState.avatarRenderState != null
                ? playerState.avatarRenderState.mainArm
                : HumanoidArm.RIGHT;
        HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? main : main.getOpposite();
        float side = arm == HumanoidArm.RIGHT ? 1f : -1f;
        matrices.pushPose();
        // view space: +x right, +y up, -z forward
        matrices.translate(view.x(cfg) * side, view.z(cfg), -view.y(cfg));
        batclient$pushed = true;
    }

    @Inject(method = "submitArmWithItem("
            + "Lnet/minecraft/client/renderer/state/level/PlayerRenderState;"
            + "Lnet/minecraft/client/renderer/state/level/FirstPersonHandsAndItemsRenderState;"
            + "FFLnet/minecraft/world/InteractionHand;"
            + "FLnet/minecraft/world/item/ItemStack;"
            + "FLcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V",
            at = @At("RETURN"), require = 0)
    private void batclient$offsetEnd(PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState hands,
                                     float tickDelta, float pitch, InteractionHand hand,
                                     float swingProgress, ItemStack item, float equipProgress,
                                     PoseStack matrices, SubmitNodeCollector queue, int light,
                                     CallbackInfo ci) {
        if (batclient$pushed) {
            matrices.popPose();
            batclient$pushed = false;
        }
    }
}
