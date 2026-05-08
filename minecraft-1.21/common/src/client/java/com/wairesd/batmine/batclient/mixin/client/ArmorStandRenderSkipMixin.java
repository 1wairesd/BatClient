package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.BatClientConfig;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.state.ArmorStandEntityRenderState;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntityRenderer.class)
public abstract class ArmorStandRenderSkipMixin {

    @Inject(method = "isVisible", at = @At("HEAD"), cancellable = true)
    private void batclient$skipInvisibleArmorStand(
        LivingEntityRenderState state,
        CallbackInfoReturnable<Boolean> cir
    ) {
        if (!BatClientConfig.get().invisibleArmorStandSkip) return;
        if (!(state instanceof ArmorStandEntityRenderState armorState)) return;
        if (!armorState.invisible) return;

        if (armorState.equippedHeadStack  != null && !armorState.equippedHeadStack.isEmpty())  return;
        if (armorState.equippedChestStack != null && !armorState.equippedChestStack.isEmpty()) return;
        if (armorState.equippedLegsStack  != null && !armorState.equippedLegsStack.isEmpty())  return;
        if (armorState.equippedFeetStack  != null && !armorState.equippedFeetStack.isEmpty())  return;

        cir.setReturnValue(false);
    }
}
