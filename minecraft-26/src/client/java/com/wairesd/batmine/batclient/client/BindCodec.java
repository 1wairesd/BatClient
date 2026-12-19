package com.wairesd.batmine.batclient.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.wairesd.batmine.batclient.core.quickchat.BindCode;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/**
 * Имена биндов и перенос старых конфигов для 26.x.
 *
 * <p>Диапазоны кодов, предикаты и кодирование кнопки мыши — в ядре
 * ({@link BindCode}), они одинаковы в обеих версиях. Здесь только то, что
 * действительно зависит от платформы: SDL-нумерация {@code InputConstants}
 * (GLFW в 26.x снят с classpath) и таблица имён клавиш.</p>
 */
public final class BindCodec {

    private BindCodec() {}

    /** Перевод старого GLFW-кода в новый InputConstants (SDL). Возвращает UNSET, если не маппится. */
    public static int fromLegacy(int legacy) {
        if (legacy < 0) return BindCode.UNSET;
        if (BindCode.isScroll(legacy)) return legacy;
        if (BindCode.isMouse(legacy)) {
            int b = BindCode.mouseButton(legacy);
            // GLFW: 0=ЛКМ,1=ПКМ,2=СКМ,3..7 боковые -> InputConstants: 1,3,2,4..8
            return switch (b) {
                case 0 -> BindCode.encodeMouse(InputConstants.MOUSE_BUTTON_LEFT);
                case 1 -> BindCode.encodeMouse(InputConstants.MOUSE_BUTTON_RIGHT);
                case 2 -> BindCode.encodeMouse(InputConstants.MOUSE_BUTTON_MIDDLE);
                default -> BindCode.encodeMouse(b + 1);
            };
        }
        // Клавиатура: таблица GLFW -> InputConstants (SDL HID).
        return switch (legacy) {
            // буквы 65..90 -> 4..29
            case 65 -> InputConstants.KEY_A;   case 66 -> InputConstants.KEY_B;
            case 67 -> InputConstants.KEY_C;   case 68 -> InputConstants.KEY_D;
            case 69 -> InputConstants.KEY_E;   case 70 -> InputConstants.KEY_F;
            case 71 -> InputConstants.KEY_G;   case 72 -> InputConstants.KEY_H;
            case 73 -> InputConstants.KEY_I;   case 74 -> InputConstants.KEY_J;
            case 75 -> InputConstants.KEY_K;   case 76 -> InputConstants.KEY_L;
            case 77 -> InputConstants.KEY_M;   case 78 -> InputConstants.KEY_N;
            case 79 -> InputConstants.KEY_O;   case 80 -> InputConstants.KEY_P;
            case 81 -> InputConstants.KEY_Q;   case 82 -> InputConstants.KEY_R;
            case 83 -> InputConstants.KEY_S;   case 84 -> InputConstants.KEY_T;
            case 85 -> InputConstants.KEY_U;   case 86 -> InputConstants.KEY_V;
            case 87 -> InputConstants.KEY_W;   case 88 -> InputConstants.KEY_X;
            case 89 -> InputConstants.KEY_Y;   case 90 -> InputConstants.KEY_Z;
            // цифры 48..57 -> 39,30..38
            case 48 -> InputConstants.KEY_0;   case 49 -> InputConstants.KEY_1;
            case 50 -> InputConstants.KEY_2;   case 51 -> InputConstants.KEY_3;
            case 52 -> InputConstants.KEY_4;   case 53 -> InputConstants.KEY_5;
            case 54 -> InputConstants.KEY_6;   case 55 -> InputConstants.KEY_7;
            case 56 -> InputConstants.KEY_8;   case 57 -> InputConstants.KEY_9;
            // F1..F12 290..301 -> 58..69
            case 290 -> InputConstants.KEY_F1;  case 291 -> InputConstants.KEY_F2;
            case 292 -> InputConstants.KEY_F3;  case 293 -> InputConstants.KEY_F4;
            case 294 -> InputConstants.KEY_F5;  case 295 -> InputConstants.KEY_F6;
            case 296 -> InputConstants.KEY_F7;  case 297 -> InputConstants.KEY_F8;
            case 298 -> InputConstants.KEY_F9;  case 299 -> InputConstants.KEY_F10;
            case 300 -> InputConstants.KEY_F11; case 301 -> InputConstants.KEY_F12;
            // прочее
            case 32  -> InputConstants.KEY_SPACE;
            case 256 -> InputConstants.KEY_ESCAPE;
            case 257 -> InputConstants.KEY_RETURN;
            case 258 -> InputConstants.KEY_TAB;
            case 259 -> InputConstants.KEY_BACKSPACE;
            case 260 -> InputConstants.KEY_INSERT;
            case 261 -> InputConstants.KEY_DELETE;
            case 262 -> InputConstants.KEY_RIGHT;
            case 263 -> InputConstants.KEY_LEFT;
            case 264 -> InputConstants.KEY_DOWN;
            case 265 -> InputConstants.KEY_UP;
            case 304 -> InputConstants.KEY_LSHIFT;
            case 305 -> InputConstants.KEY_LCONTROL;
            case 306 -> InputConstants.KEY_LALT;
            case 308 -> InputConstants.KEY_RSHIFT;
            case 309 -> InputConstants.KEY_RCONTROL;
            case 310 -> InputConstants.KEY_RALT;
            case 344 -> InputConstants.KEY_LGUI;
            case 348 -> InputConstants.KEY_RGUI;
            case 321 -> InputConstants.KEY_NUMPAD0; case 322 -> InputConstants.KEY_NUMPAD1;
            case 323 -> InputConstants.KEY_NUMPAD2; case 324 -> InputConstants.KEY_NUMPAD3;
            case 325 -> InputConstants.KEY_NUMPAD4; case 326 -> InputConstants.KEY_NUMPAD5;
            case 327 -> InputConstants.KEY_NUMPAD6; case 328 -> InputConstants.KEY_NUMPAD7;
            case 329 -> InputConstants.KEY_NUMPAD8; case 330 -> InputConstants.KEY_NUMPAD9;
            case 331 -> InputConstants.KEY_NUMPADCOMMA;
            case 332 -> InputConstants.KEY_ADD;
            case 334 -> InputConstants.KEY_MULTIPLY;
            case 267 -> InputConstants.KEY_NUMPADENTER;
            case 280 -> InputConstants.KEY_PAGEUP;
            case 281 -> InputConstants.KEY_PAGEDOWN;
            case 289 -> InputConstants.KEY_END;
            case 282 -> InputConstants.KEY_HOME;
            case 59  -> InputConstants.KEY_SEMICOLON;
            case 61  -> InputConstants.KEY_EQUALS;
            case 44  -> InputConstants.KEY_COMMA;
            case 45  -> InputConstants.KEY_MINUS;
            case 46  -> InputConstants.KEY_PERIOD;
            case 47  -> InputConstants.KEY_SLASH;
            case 96  -> InputConstants.KEY_GRAVE;
            case 91  -> InputConstants.KEY_LBRACKET;
            case 92  -> InputConstants.KEY_BACKSLASH;
            case 93  -> InputConstants.KEY_RBRACKET;
            case 39  -> InputConstants.KEY_APOSTROPHE;
            case 283 -> InputConstants.KEY_PRINTSCREEN;
            case 284 -> InputConstants.KEY_SCROLLLOCK;
            case 285 -> InputConstants.KEY_PAUSE;
            case 303 -> InputConstants.KEY_CAPSLOCK;
            case 307 -> InputConstants.KEY_NUMLOCK;
            // Нумерации пересекаются (44..57 — это и GLFW F10..F23, и новые KEY_COMMA..KEY_9).
            // Считаем такие старые коды уже новыми (конфиги 1.21.x биндили в основном буквы/цифры/F1-F12).
            default -> legacy;
        };
    }

    /**
     * Занят ли код управлением игры: клавиша или кнопка мыши уже назначена
     * в настройках управления (включая бинды других модов и открытие меню
     * BatClient). Колесо мыши в управлении игры не участвует и свободно всегда.
     */
    public static boolean usedByGame(int code) {
        Minecraft client = Minecraft.getInstance();
        if (client == null) return false;
        InputConstants.Key key = toInputKey(code);
        if (key == null) return false;
        for (KeyMapping mapping : client.options.keyMappings) {
            if (mapping.matches(key)) return true;
        }
        return false;
    }

    /** Код бинда в ключ ввода платформы; {@code null} для колеса и «не назначено». */
    private static InputConstants.Key toInputKey(int code) {
        if (BindCode.isKey(code)) return InputConstants.Type.KEYBOARD.getOrCreate(code);
        if (BindCode.isMouse(code)) return InputConstants.Type.MOUSE.getOrCreate(BindCode.mouseButton(code));
        return null;
    }

    /** Человекочитаемое имя бинда для отображения в UI. */
    public static String displayName(int code) {
        // «не назначено» и колесо одинаковы в обеих версиях
        String shared = BindCode.platformIndependentName(code);
        if (shared != null) return shared;
        if (BindCode.isMouse(code)) {
            int b = BindCode.mouseButton(code);
            return switch (b) {
                case 1 -> "ЛКМ";
                case 2 -> "СКМ";
                case 3 -> "ПКМ";
                default -> "МЫШЬ" + b;
            };
        }
        // Клавиатура: имена из таблицы ниже (glfwGetKeyName в 26.x недоступен).
        String name = keyName(code);
        return name != null ? name : "#" + code;
    }

    /** Минимальная таблица имён основных клавиш (SDL-нумерация 26.x). */
    private static String keyName(int code) {
        if (code >= InputConstants.KEY_A && code <= InputConstants.KEY_Z) {
            return String.valueOf((char) ('A' + (code - InputConstants.KEY_A)));
        }
        if (code >= InputConstants.KEY_F1 && code <= InputConstants.KEY_F12) {
            return "F" + (code - InputConstants.KEY_F1 + 1);
        }
        // Цифры: KEY_1..KEY_9 = 30..38, KEY_0 = 39
        if (code >= InputConstants.KEY_1 && code <= InputConstants.KEY_9) {
            return String.valueOf((char) ('1' + (code - InputConstants.KEY_1)));
        }
        if (code == InputConstants.KEY_0) return "0";
        return switch (code) {
            case InputConstants.KEY_SPACE      -> "SPACE";
            case InputConstants.KEY_RETURN     -> "ENTER";
            case InputConstants.KEY_ESCAPE     -> "ESC";
            case InputConstants.KEY_TAB        -> "TAB";
            case InputConstants.KEY_BACKSPACE  -> "BKSP";
            case InputConstants.KEY_LSHIFT     -> "LSHIFT";
            case InputConstants.KEY_RSHIFT     -> "RSHIFT";
            case InputConstants.KEY_LCONTROL   -> "LCTRL";
            case InputConstants.KEY_RCONTROL   -> "RCTRL";
            case InputConstants.KEY_LALT       -> "LALT";
            case InputConstants.KEY_RALT       -> "RALT";
            case InputConstants.KEY_LGUI       -> "WIN";
            case InputConstants.KEY_RGUI       -> "RWIN";
            case InputConstants.KEY_UP         -> "↑";
            case InputConstants.KEY_DOWN       -> "↓";
            case InputConstants.KEY_LEFT       -> "←";
            case InputConstants.KEY_RIGHT      -> "→";
            case InputConstants.KEY_DELETE     -> "DEL";
            case InputConstants.KEY_INSERT     -> "INS";
            case InputConstants.KEY_HOME       -> "HOME";
            case InputConstants.KEY_END        -> "END";
            case InputConstants.KEY_PAGEUP     -> "PGUP";
            case InputConstants.KEY_PAGEDOWN   -> "PGDN";
            case InputConstants.KEY_COMMA      -> ",";
            case InputConstants.KEY_PERIOD     -> ".";
            case InputConstants.KEY_MINUS      -> "-";
            case InputConstants.KEY_EQUALS     -> "=";
            case InputConstants.KEY_SLASH      -> "/";
            case InputConstants.KEY_BACKSLASH  -> "\\";
            case InputConstants.KEY_SEMICOLON  -> ";";
            case InputConstants.KEY_APOSTROPHE -> "'";
            case InputConstants.KEY_LBRACKET   -> "[";
            case InputConstants.KEY_RBRACKET   -> "]";
            case InputConstants.KEY_GRAVE      -> "`";
            default -> null;
        };
    }
}
