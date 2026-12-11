package com.wairesd.batmine.batclient.mixin.client;

import com.wairesd.batmine.batclient.client.PhysgunBeam;
import com.wairesd.batmine.batclient.client.BatClientConfig;
import com.wairesd.batmine.batclient.core.physgun.MuzzleTransform;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.state.BipedEntityRenderState;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.util.Arm;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Пока игрок держит объект физганом (сервер прислал луч), рисуем его с поднятыми вперёд руками, как с арбалетом.
 * Меняется только поза в состоянии рендера, предметы и сам игрок не затрагиваются.
 */
@Mixin(BipedEntityModel.class)
public abstract class PhysgunArmPoseMixin {
    // require = 0: если сигнатура отличается в этой версии, миксин не применится, игра не упадёт
    // After the pose is applied: where the gun muzzle is, from the model's own arm (animations included).
    @Inject(method = "setAngles(Lnet/minecraft/client/render/entity/state/BipedEntityRenderState;)V",
            at = @At("TAIL"), require = 0)
    private void batclient$trackMuzzle(BipedEntityRenderState state, CallbackInfo ci) {
        if (!(state instanceof PlayerEntityRenderState player) || !PhysgunBeam.tracks(player.id)) {
            return;
        }
        BipedEntityModel<?> model = (BipedEntityModel<?>) (Object) this;
        boolean left = player.mainArm == Arm.LEFT;
        ModelPart arm = left ? model.leftArm : model.rightArm;
        BatClientConfig cfg = BatClientConfig.get();
        // muzzle in the arm's frame (pixels) -> model space: same rotation order as ModelPart.rotate
        Vector3f v = new Vector3f((float) (left ? -cfg.physgunHandX : cfg.physgunHandX) / MuzzleTransform.PIXELS_PER_BLOCK,
                (float) cfg.physgunHandY / MuzzleTransform.PIXELS_PER_BLOCK,
                (float) cfg.physgunHandZ / MuzzleTransform.PIXELS_PER_BLOCK);
        new Quaternionf().rotationZYX(arm.roll, arm.yaw, arm.pitch).transform(v);
        v.add(arm.originX / MuzzleTransform.PIXELS_PER_BLOCK, arm.originY / MuzzleTransform.PIXELS_PER_BLOCK,
                arm.originZ / MuzzleTransform.PIXELS_PER_BLOCK);
        // модель → мир (масштаб, опускание, разворот) считает ядро: числа обязаны совпадать в обеих версиях
        PhysgunBeam.trackMuzzle(player.id, v.x, v.y, v.z, player.baseScale, player.bodyYaw);
    }

    @Inject(method = "setAngles(Lnet/minecraft/client/render/entity/state/BipedEntityRenderState;)V",
            at = @At("HEAD"), require = 0)
    private void batclient$raiseArms(BipedEntityRenderState state, CallbackInfo ci) {
        if (state instanceof PlayerEntityRenderState player && PhysgunBeam.raisesArms(player.id)) {
            state.rightArmPose = BipedEntityModel.ArmPose.CROSSBOW_HOLD;
            state.leftArmPose = BipedEntityModel.ArmPose.CROSSBOW_HOLD;
        }
    }
}