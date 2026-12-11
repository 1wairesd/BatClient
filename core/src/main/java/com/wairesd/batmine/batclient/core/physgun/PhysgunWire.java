package com.wairesd.batmine.batclient.core.physgun;

import java.nio.ByteBuffer;

/**
 * Формат сообщений плагина BatPhysgun — одна расшифровка на обе версии.
 *
 * <p>Сам сетевой слой (id пакета, {@code StreamCodec}/{@code PacketCodec},
 * регистрация) остался в версиях: он привязан к API Minecraft и менять его
 * нельзя. Здесь только решение «что означает этот набор байт», которое было
 * скопировано в обе версии дословно и потому могло разойтись молча.</p>
 *
 * <p>Числа читаются big-endian — там же, где и прежний {@code ByteBuffer.wrap(d, 1, 11)}.</p>
 */
public final class PhysgunWire {

    /** Сколько байт полезной нагрузки берём из пакета; остальное серверу не нужно. */
    public static final int MAX_PAYLOAD = 64;

    /**
     * Метка предмета физгана в custom_model_data — её ставит плагин BatPhysgun (config item.model).
     * Не пакет, но тот же внешний контракт: обе версии обязаны узнавать одно и то же значение.
     */
    public static final String ITEM_TAG = "batmine:physgun";

    // сервер → клиент
    public static final byte S2C_HOLDING = 1;
    public static final byte S2C_BEAM_ADD = 2;
    public static final byte S2C_BEAM_REMOVE = 3;
    public static final byte S2C_CAPS_PING = 4;

    // клиент → сервер
    public static final byte C2S_NOTCH_UP = 1;
    public static final byte C2S_NOTCH_DOWN = -1;
    /** Сообщаем серверу, рисуем ли луч, — чтобы он не сыпал частицы впустую. */
    public static final byte C2S_BEAM_ON = 10;
    public static final byte C2S_BEAM_OFF = 11;

    /** Что принёс пакет. {@link #IGNORE} — незнакомая длина или код: молча пропускаем. */
    public enum Kind { CAPS_PING, HOLDING_ON, HOLDING_OFF, BEAM_ADD, BEAM_REMOVE, IGNORE }

    private PhysgunWire() {
    }

    /**
     * Классифицирует пакет ровно в том же порядке проверок, что и прежний код:
     * сначала «один байт = 4», затем «один байт вообще», затем длинные формы.
     */
    public static Kind classify(byte[] d) {
        if (d == null) {
            return Kind.IGNORE;
        }
        if (d.length == 1 && d[0] == S2C_CAPS_PING) {
            return Kind.CAPS_PING;
        }
        if (d.length == 1) {
            return d[0] == S2C_HOLDING ? Kind.HOLDING_ON : Kind.HOLDING_OFF;
        }
        if (d.length == 12 && d[0] == S2C_BEAM_ADD) {
            return Kind.BEAM_ADD;
        }
        if (d.length == 5 && d[0] == S2C_BEAM_REMOVE) {
            return Kind.BEAM_REMOVE;
        }
        return Kind.IGNORE;
    }

    /** id держателя из пакета луча (байты 1..4). */
    public static int holderId(byte[] d) {
        return ByteBuffer.wrap(d, 1, 4).getInt();
    }

    /** id цели из пакета луча (байты 5..8). */
    public static int targetId(byte[] d) {
        return ByteBuffer.wrap(d, 5, 4).getInt();
    }

    /** Цвет из пакета луча: три байта RGB (9..11). */
    public static int rgb(byte[] d) {
        return ((d[9] & 255) << 16) | ((d[10] & 255) << 8) | (d[11] & 255);
    }

    /** Шаг колёсика на сервер: вверх или вниз. */
    public static byte notch(double vertical) {
        return (byte) (vertical > 0 ? C2S_NOTCH_UP : C2S_NOTCH_DOWN);
    }

    /** Наше умение: рисуем луч или нет. */
    public static byte capability(boolean beamEnabled) {
        return (byte) (beamEnabled ? C2S_BEAM_ON : C2S_BEAM_OFF);
    }
}
