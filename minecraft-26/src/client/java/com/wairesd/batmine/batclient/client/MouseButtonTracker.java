package com.wairesd.batmine.batclient.client;

import com.wairesd.batmine.batclient.core.quickchat.BindCode;

/**
 * Состояния кнопок мыши (поллинг вместо glfwGetMouseButton, которого в 26.x нет).
 * Обновляется миксином MouseHandler.onButton при каждом нажатии/отпускании.
 * Индексы — коды InputConstants: 1=ЛКМ, 2=СКМ, 3=ПКМ, 4..8=боковые.
 */
public final class MouseButtonTracker {

    private static final boolean[] PRESSED = new boolean[BindCode.MOUSE_SLOTS];

    private MouseButtonTracker() {}

    /** Вызывается из миксина MouseHandler.onButton. */
    public static void onButton(int button, int action) {
        if (button < 0 || button >= PRESSED.length) return;
        // PRESS=1, RELEASE=0, REPEAT=-1
        PRESSED[button] = action != com.mojang.blaze3d.platform.InputConstants.RELEASE;
    }

    public static boolean isPressed(int button) {
        if (button < 0 || button >= PRESSED.length) return false;
        return PRESSED[button];
    }

    public static void reset() {
        java.util.Arrays.fill(PRESSED, false);
    }
}
