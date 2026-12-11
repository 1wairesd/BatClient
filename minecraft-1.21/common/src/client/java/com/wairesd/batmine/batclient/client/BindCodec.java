package com.wairesd.batmine.batclient.client;

import com.wairesd.batmine.batclient.core.quickchat.BindCode;
import org.lwjgl.glfw.GLFW;

/**
 * Имена биндов для 1.21.x.
 *
 * <p>Диапазоны кодов, предикаты и кодирование кнопки мыши — в ядре
 * ({@link BindCode}); здесь только нумерация платформы: GLFW-коды клавиш и
 * порядок кнопок мыши (0=ЛКМ, 1=ПКМ, 2=СКМ).</p>
 */
public final class BindCodec {

    private BindCodec() {}

    /** Человекочитаемое имя бинда для отображения в UI. */
    public static String displayName(int code) {
        // «не назначено» и колесо одинаковы в обеих версиях
        String shared = BindCode.platformIndependentName(code);
        if (shared != null) return shared;
        if (BindCode.isMouse(code)) {
            int b = BindCode.mouseButton(code);
            return switch (b) {
                case 0 -> "ЛКМ";
                case 1 -> "ПКМ";
                case 2 -> "СКМ";
                default -> "МЫШЬ" + (b + 1);
            };
        }
        // Клавиатура
        String name = GLFW.glfwGetKeyName(code, 0);
        if (name != null && !name.isBlank()) return name.toUpperCase();
        return switch (code) {
            case GLFW.GLFW_KEY_SPACE         -> "SPACE";
            case GLFW.GLFW_KEY_ENTER         -> "ENTER";
            case GLFW.GLFW_KEY_TAB           -> "TAB";
            case GLFW.GLFW_KEY_BACKSPACE     -> "BKSP";
            case GLFW.GLFW_KEY_LEFT_SHIFT    -> "LSHIFT";
            case GLFW.GLFW_KEY_RIGHT_SHIFT   -> "RSHIFT";
            case GLFW.GLFW_KEY_LEFT_CONTROL  -> "LCTRL";
            case GLFW.GLFW_KEY_LEFT_ALT      -> "LALT";
            case GLFW.GLFW_KEY_F1  -> "F1";  case GLFW.GLFW_KEY_F2  -> "F2";
            case GLFW.GLFW_KEY_F3  -> "F3";  case GLFW.GLFW_KEY_F4  -> "F4";
            case GLFW.GLFW_KEY_F5  -> "F5";  case GLFW.GLFW_KEY_F6  -> "F6";
            case GLFW.GLFW_KEY_F7  -> "F7";  case GLFW.GLFW_KEY_F8  -> "F8";
            case GLFW.GLFW_KEY_F9  -> "F9";  case GLFW.GLFW_KEY_F10 -> "F10";
            case GLFW.GLFW_KEY_F11 -> "F11"; case GLFW.GLFW_KEY_F12 -> "F12";
            default -> "#" + code;
        };
    }
}
