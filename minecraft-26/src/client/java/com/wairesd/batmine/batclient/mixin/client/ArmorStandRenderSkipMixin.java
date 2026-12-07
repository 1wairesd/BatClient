package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.BatClientConfig;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.ArmorStandRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntityRenderer.class)
public abstract class ArmorStandRenderSkipMixin {

    @Inject(method = "isBodyVisible", at = @At("HEAD"), cancellable = true)
    private void batclient$skipInvisibleArmorStand(
        LivingEntityRenderState state,
        CallbackInfoReturnable<Boolean> cir
    ) {
        if (!BatClientConfig.get().invisibleArmorStandSkip) return;
        if (!(state instanceof ArmorStandRenderState armorState)) return;
        if (!armorState.isInvisible) return;

        if (armorState.headEquipment  != null && !armorState.headEquipment.isEmpty())  return;
        if (armorState.chestEquipment != null && !armorState.chestEquipment.isEmpty()) return;
        if (armorState.legsEquipment  != null && !armorState.legsEquipment.isEmpty())  return;
        if (armorState.feetEquipment  != null && !armorState.feetEquipment.isEmpty())  return;

        cir.setReturnValue(false);
    }
}
