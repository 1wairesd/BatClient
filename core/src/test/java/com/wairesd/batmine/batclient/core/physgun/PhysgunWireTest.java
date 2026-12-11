package com.wairesd.batmine.batclient.core.physgun;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Формат сообщений BatPhysgun против прежней цепочки if/else-if.
 *
 * <p>Сетевой слой не менялся (id пакета, codec, регистрация остались в версиях) —
 * значит ядро обязано расшифровывать те же байты ровно так же. Проверяем перебором
 * длин и кодов, а не тремя «удобными» случаями: непонятный пакет сервер может
 * прислать после обновления, и он должен молча игнорироваться, как раньше.</p>
 */
class PhysgunWireTest {

    /** Собирает пакет «держит/отпустил». */
    private static byte[] holding(boolean held) {
        return new byte[]{(byte) (held ? 1 : 0)};
    }

    /** Собирает пакет добавления луча байтами ровно так, как это делал плагин. */
    private static byte[] add(int holder, int target, int rgb) {
        byte[] d = new byte[12];
        d[0] = 2;
        ByteBuffer b = ByteBuffer.wrap(d, 1, 11);
        b.putInt(holder);
        b.putInt(target);
        b.put((byte) (rgb >> 16));
        b.put((byte) (rgb >> 8));
        b.put((byte) rgb);
        return d;
    }

    private static byte[] remove(int holder) {
        byte[] d = new byte[5];
        d[0] = 3;
        ByteBuffer.wrap(d, 1, 4).putInt(holder);
        return d;
    }

    private static String kindOf(LegacyBeamBaseline.LegacyMessage m) {
        switch (m.kind()) {
            case LegacyBeamBaseline.LegacyMessage.PING: return "CAPS_PING";
            case LegacyBeamBaseline.LegacyMessage.HOLD_ON: return "HOLDING_ON";
            case LegacyBeamBaseline.LegacyMessage.HOLD_OFF: return "HOLDING_OFF";
            case LegacyBeamBaseline.LegacyMessage.ADD: return "BEAM_ADD";
            case LegacyBeamBaseline.LegacyMessage.REMOVE: return "BEAM_REMOVE";
            default: return "IGNORE";
        }
    }

    @Test
    @DisplayName("Перебор длин и кодов: классификация совпадает с прежним decode")
    void exhaustiveLengthSweep() {
        for (int len = 1; len <= 40; len++) {
            for (int code = -2; code <= 8; code++) {
                byte[] d = new byte[len];
                d[0] = (byte) code;
                for (int i = 1; i < len; i++) {
                    d[i] = (byte) (i * 31 + code);
                }
                LegacyBeamBaseline.LegacyMessage old = LegacyBeamBaseline.decode(d);
                PhysgunWire.Kind now = PhysgunWire.classify(d);
                assertEquals(kindOf(old), now.name(), "длина " + len + " код " + code);
            }
        }
        // пустой пакет: кода нет вовсе — обе реализации молча пропускают
        assertEquals(PhysgunWire.Kind.IGNORE, PhysgunWire.classify(new byte[0]));
        assertEquals(LegacyBeamBaseline.LegacyMessage.NONE, LegacyBeamBaseline.decode(new byte[0]).kind());
    }

    @Test
    @DisplayName("Пять настоящих форм пакета распознаются и разбираются как прежде")
    void realPacketsMatchLegacy() {
        // 1 байт: ping и holding
        assertEquals(PhysgunWire.Kind.CAPS_PING, PhysgunWire.classify(new byte[]{4}));
        assertEquals(PhysgunWire.Kind.HOLDING_ON, PhysgunWire.classify(holding(true)));
        assertEquals(PhysgunWire.Kind.HOLDING_OFF, PhysgunWire.classify(holding(false)));
        assertEquals(LegacyBeamBaseline.LegacyMessage.PING, LegacyBeamBaseline.decode(new byte[]{4}).kind());
        // одинокий код 2 длиной в байт — прежний код считал его «отпустил», не ошибку
        assertEquals(PhysgunWire.Kind.HOLDING_OFF, PhysgunWire.classify(new byte[]{2}));
        assertEquals(LegacyBeamBaseline.LegacyMessage.HOLD_OFF, LegacyBeamBaseline.decode(new byte[]{2}).kind());

        int[][] ids = {{1, 2}, {-1, Integer.MIN_VALUE}, {Integer.MAX_VALUE, 0}, {12345, -67890}};
        int[] colors = {0x000000, 0xFFFFFF, 0xFF8800, 0x00FF00, 0x123456, 0xABCDEF};
        for (int[] pair : ids) {
            for (int rgb : colors) {
                byte[] d = add(pair[0], pair[1], rgb);
                LegacyBeamBaseline.LegacyMessage old = LegacyBeamBaseline.decode(d);
                assertEquals(PhysgunWire.Kind.BEAM_ADD, PhysgunWire.classify(d));
                assertEquals(old.holder(), PhysgunWire.holderId(d), "держатель");
                assertEquals(old.target(), PhysgunWire.targetId(d), "цель");
                assertEquals(old.rgb(), PhysgunWire.rgb(d), "цвет при rgb=" + Integer.toHexString(rgb));
            }
        }
        byte[] off = remove(-4242);
        assertEquals(PhysgunWire.Kind.BEAM_REMOVE, PhysgunWire.classify(off));
        assertEquals(LegacyBeamBaseline.decode(off).holder(), PhysgunWire.holderId(off));
    }

    @Test
    @DisplayName("Чужие длины и чужие коды игнорируются молча")
    void malformedPacketsIgnored() {
        // та же нагрузка, но с неверным кодом или на байт длиннее/короче
        byte[] almostAdd = add(1, 2, 0xFF0000);
        byte[] longer = new byte[13];
        System.arraycopy(almostAdd, 0, longer, 0, 12);
        longer[12] = 7;
        assertEquals(PhysgunWire.Kind.IGNORE, PhysgunWire.classify(longer));
        almostAdd[0] = 3;
        assertEquals(PhysgunWire.Kind.IGNORE, PhysgunWire.classify(almostAdd));
        byte[] shortRemove = new byte[]{3, 0, 0, 0};
        assertEquals(PhysgunWire.Kind.IGNORE, PhysgunWire.classify(shortRemove));
        assertEquals(PhysgunWire.Kind.IGNORE, PhysgunWire.classify(new byte[0]));
        assertEquals(LegacyBeamBaseline.LegacyMessage.NONE, LegacyBeamBaseline.decode(new byte[0]).kind());
        assertEquals(PhysgunWire.Kind.IGNORE, PhysgunWire.classify(new byte[]{5, 1, 2, 3, 4}));
    }

    @Test
    @DisplayName("Коды пакетов не изменились — серверный плагин обновлять не нужно")
    void wireConstantsUnchanged() {
        assertEquals(1, PhysgunWire.S2C_HOLDING);
        assertEquals(2, PhysgunWire.S2C_BEAM_ADD);
        assertEquals(3, PhysgunWire.S2C_BEAM_REMOVE);
        assertEquals(4, PhysgunWire.S2C_CAPS_PING);
        assertEquals(1, PhysgunWire.C2S_NOTCH_UP);
        assertEquals(-1, PhysgunWire.C2S_NOTCH_DOWN);
        assertEquals(10, PhysgunWire.C2S_BEAM_ON);
        assertEquals(11, PhysgunWire.C2S_BEAM_OFF);
        assertEquals(64, PhysgunWire.MAX_PAYLOAD);
        // метка предмета ставит серверный плагин (config item.model): свое значение — и физган
        // перестал бы узнаваться в одной из версий, молча и без ошибок
        assertEquals("batmine:physgun", PhysgunWire.ITEM_TAG);
    }

    @Test
    @DisplayName("Шаг колёсика и умение: те же знаки, что посылала прежняя отправка")
    void notchAndCapability() {
        assertEquals(PhysgunWire.C2S_NOTCH_UP, PhysgunWire.notch(1));
        assertEquals(PhysgunWire.C2S_NOTCH_UP, PhysgunWire.notch(0.0001));
        assertEquals(PhysgunWire.C2S_NOTCH_DOWN, PhysgunWire.notch(-1));
        assertEquals(PhysgunWire.C2S_NOTCH_DOWN, PhysgunWire.notch(-0.0001));
        // нулевой шаг прежний код не отправлял: проверка vertical == 0 стояла до отправки;
        // если ноль всё же придёт, helper даёт вниз — ровно как прежний тернарный оператор
        assertEquals(PhysgunWire.C2S_NOTCH_DOWN, PhysgunWire.notch(0));
        assertEquals(PhysgunWire.C2S_BEAM_ON, PhysgunWire.capability(true));
        assertEquals(PhysgunWire.C2S_BEAM_OFF, PhysgunWire.capability(false));
    }

    @Test
    @DisplayName("Полезная нагрузка берётся тем же ограничением, что и прежний codec")
    void payloadLimitUnchanged() {
        for (int readable : new int[]{0, 1, 11, 12, 63, 64, 65, 1024}) {
            assertEquals(LegacyBeamBaseline.payloadLimit(readable), Math.min(readable, PhysgunWire.MAX_PAYLOAD),
                    "readable=" + readable);
        }
        assertTrue(PhysgunWire.MAX_PAYLOAD >= 12, "запаса на самый длинный пакет хватает");
    }

    @Test
    @DisplayName("null вместо пакета не роняет расшифровку (прежний код падал с NPE)")
    void nullIsIgnored() {
        assertEquals(PhysgunWire.Kind.IGNORE, PhysgunWire.classify(null));
    }
}
