package com.wairesd.batmine.batclient.client;

import org.lwjgl.glfw.GLFW;

/**
 * Единая схема кодирования биндов в один int, чтобы клавиши, кнопки мыши и
 * колёсико не конфликтовали по кодам.
 *
 * Диапазоны:
 *   -1            = не назначено
 *   0    .. 1999  = клавиатура (GLFW keycode как есть) — обратная совместимость
 *   2000 .. 2099  = кнопки мыши (2000 + GLFW mouse button)
 *   3001          = колёсико вверх
 *   3002          = колёсико вниз
 */
public final class BindCodec {

    public static final int UNSET       = -1;
    public static final int MOUSE_BASE  = 2000;
    public static final int SCROLL_UP   = 3001;
    public static final int SCROLL_DOWN = 3002;

    private BindCodec() {}

    public static boolean isUnset(int code)   { return code < 0; }
    public static boolean isKey(int code)     { return code >= 0 && code < MOUSE_BASE; }
    public static boolean isMouse(int code)   { return code >= MOUSE_BASE && code < 3000; }
    public static boolean isScroll(int code)  { return code == SCROLL_UP || code == SCROLL_DOWN; }

    public static int mouseButton(int code)   { return code - MOUSE_BASE; }
    public static int encodeMouse(int button) { return MOUSE_BASE + button; }

    /** Человекочитаемое имя бинда для отображения в UI. */
    public static String displayName(int code) {
        if (isUnset(code)) return "—";
        if (isScroll(code)) return code == SCROLL_UP ? "КОЛЕСО ↑" : "КОЛЕСО ↓";
        if (isMouse(code)) {
            int b = mouseButton(code);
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
