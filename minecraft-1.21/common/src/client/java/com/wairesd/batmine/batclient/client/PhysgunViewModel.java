package com.wairesd.batmine.batclient.client;

import com.wairesd.batmine.batclient.core.physgun.BeamMath;
import com.wairesd.batmine.batclient.core.physgun.PhysgunWire;
import com.wairesd.batmine.batclient.core.physgun.ViewModelProfile;
import net.minecraft.client.MinecraftClient;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.CustomModelDataComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

/**
 * Положение рук от первого лица (как viewmodel в CS), два набора: физган и всё остальное (другие предметы и
 * пустая рука). Настройки хранятся только у этого игрока (batclient.json). При наблюдении за другим игроком
 * (gamemode 3) всегда действуют свои настройки, а не его.
 *
 * <p>Сам набор осей — {@link ViewModelProfile} в ядре: он одинаковый в обеих версиях. Здесь остаётся то,
 * что требует API Minecraft: распознать физган по предмету и узнать состояние камеры.</p>
 */
public final class PhysgunViewModel {
    /** custom_model_data string the BatPhysgun plugin puts on the physgun (config item.model). */
    private static final String TAG = PhysgunWire.ITEM_TAG;

    private PhysgunViewModel() {
    }

    public static boolean isPhysgun(ItemStack stack) {
        if (stack == null || !stack.isOf(Items.BLAZE_ROD)) {
            return false;
        }
        CustomModelDataComponent cmd = stack.get(DataComponentTypes.CUSTOM_MODEL_DATA);
        return cmd != null && cmd.strings().contains(TAG);
    }

    public static boolean holdsPhysgun(PlayerEntity p) {
        return p != null && (isPhysgun(p.getMainHandStack()) || isPhysgun(p.getOffHandStack()));
    }

    public static ViewModelProfile profileFor(ItemStack stack) {
        return isPhysgun(stack) ? ViewModelProfile.PHYSGUN : ViewModelProfile.HAND;
    }

    /**
     * Hand field of view to use instead of the game's, or 0 to keep the game's. Both hands share one projection,
     * so a physgun in either hand picks the physgun set.
     */
    public static double handFov() {
        MinecraftClient mc = MinecraftClient.getInstance();
        // the camera entity: when spectating another player (gamemode 3), his items count, with OUR settings
        if (!mc.options.getPerspective().isFirstPerson() || !(mc.getCameraEntity() instanceof PlayerEntity viewed)) {
            return 0;
        }
        ViewModelProfile view = holdsPhysgun(viewed) ? ViewModelProfile.PHYSGUN : ViewModelProfile.HAND;
        double fov = view.fov(BatClientConfig.get());
        return fov >= BeamMath.FOV_MIN ? fov : 0;
    }
}
