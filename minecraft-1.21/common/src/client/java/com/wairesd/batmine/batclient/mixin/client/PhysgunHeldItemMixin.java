package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.BatClientConfig;
import com.wairesd.batmine.batclient.client.PhysgunViewModel;
import com.wairesd.batmine.batclient.core.config.ClientSettings;
import com.wairesd.batmine.batclient.core.physgun.ViewModelProfile;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import net.minecraft.util.Hand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Сдвиг рук от первого лица (/batview), как viewmodel_offset в CS: свой набор для физгана и свой для всего
 * остального, включая пустую руку. Матрица сдвигается в начале и возвращается в конце метода.
 */
@Mixin(HeldItemRenderer.class)
public abstract class PhysgunHeldItemMixin {
    @Unique
    private boolean batclient$pushed;

    @Inject(method = "renderFirstPersonItem", at = @At("HEAD"), require = 0)
    private void batclient$offsetStart(AbstractClientPlayerEntity player, float tickDelta, float pitch, Hand hand,
                                       float swingProgress, ItemStack item, float equipProgress,
                                       MatrixStack matrices, OrderedRenderCommandQueue queue, int light,
                                       CallbackInfo ci) {
        batclient$pushed = false;
        ViewModelProfile view = PhysgunViewModel.profileFor(item);
        ClientSettings cfg = BatClientConfig.get();
        if (!view.hasOffset(cfg)) {
            return;
        }
        Arm arm = hand == Hand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        float side = arm == Arm.RIGHT ? 1f : -1f;
        matrices.push();
        // view space: +x right, +y up, -z forward
        matrices.translate(view.x(cfg) * side, view.z(cfg), -view.y(cfg));
        batclient$pushed = true;
    }

    @Inject(method = "renderFirstPersonItem", at = @At("RETURN"), require = 0)
    private void batclient$offsetEnd(AbstractClientPlayerEntity player, float tickDelta, float pitch, Hand hand,
                                     float swingProgress, ItemStack item, float equipProgress,
                                     MatrixStack matrices, OrderedRenderCommandQueue queue, int light,
                                     CallbackInfo ci) {
        if (batclient$pushed) {
            matrices.pop();
            batclient$pushed = false;
        }
    }
}