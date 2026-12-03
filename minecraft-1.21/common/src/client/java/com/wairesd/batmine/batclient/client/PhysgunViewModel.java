package com.wairesd.batmine.batclient.client;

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
 */
public final class PhysgunViewModel {
    /** custom_model_data string the BatPhysgun plugin puts on the physgun (config item.model). */
    private static final String TAG = "batmine:physgun";

    /** One set of viewmodel values. Offsets in blocks: x right, y forward, z up. Fov 0 = the game's. */
    public enum Profile {
        PHYSGUN("physgun", "Физган"),
        HAND("hand", "Остальное и пустая рука");

        public final String key;
        public final String title;

        Profile(String key, String title) {
            this.key = key;
            this.title = title;
        }

        public double x() {
            BatClientConfig c = BatClientConfig.get();
            return this == PHYSGUN ? c.physgunViewX : c.handViewX;
        }

        public double y() {
            BatClientConfig c = BatClientConfig.get();
            return this == PHYSGUN ? c.physgunViewY : c.handViewY;
        }

        public double z() {
            BatClientConfig c = BatClientConfig.get();
            return this == PHYSGUN ? c.physgunViewZ : c.handViewZ;
        }

        public double fov() {
            BatClientConfig c = BatClientConfig.get();
            return this == PHYSGUN ? c.physgunViewFov : c.handViewFov;
        }

        public void set(char axis, double v) {
            BatClientConfig c = BatClientConfig.get();
            boolean gun = this == PHYSGUN;
            switch (axis) {
                case 'x' -> { if (gun) c.physgunViewX = v; else c.handViewX = v; }
                case 'y' -> { if (gun) c.physgunViewY = v; else c.handViewY = v; }
                case 'z' -> { if (gun) c.physgunViewZ = v; else c.handViewZ = v; }
                default -> { if (gun) c.physgunViewFov = v; else c.handViewFov = v; }
            }
        }

        public void reset() {
            BatClientConfig c = BatClientConfig.get();
            if (this == PHYSGUN) {
                c.resetPhysgunView();
            } else {
                c.resetHandView();
            }
        }

        public boolean hasOffset() {
            return x() != 0 || y() != 0 || z() != 0;
        }
    }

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

    public static Profile profileFor(ItemStack stack) {
        return isPhysgun(stack) ? Profile.PHYSGUN : Profile.HAND;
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
        double fov = (holdsPhysgun(viewed) ? Profile.PHYSGUN : Profile.HAND).fov();
        return fov >= 30 ? fov : 0;
    }
}