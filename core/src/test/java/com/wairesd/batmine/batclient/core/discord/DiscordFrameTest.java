package com.wairesd.batmine.batclient.core.discord;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/**
 * Характеризация побайтового формата Discord IPC:little-endian
 * {@code [opcode:4][length:4][json]}. Формат был зафиксирован до рефакторинга и
 * меняется только вместе с протоколом Discord.
 */
class DiscordFrameTest {

    @Test
    void encodesLittleEndianHeader() {
        byte[] encoded = DiscordFrame.encode(DiscordFrame.OP_FRAME, "{\"v\":1}");

        assertEquals(8 + 7, encoded.length);
        // opcode 1 -> 01 00 00 00
        assertArrayEquals(new byte[] { 1, 0, 0, 0 }, new byte[] { encoded[0], encoded[1], encoded[2], encoded[3] });
        // length 7 -> 07 00 00 00
        assertArrayEquals(new byte[] { 7, 0, 0, 0 }, new byte[] { encoded[4], encoded[5], encoded[6], encoded[7] });
    }

    @Test
    void encodesHandshakeAndCloseOpcodes() {
        assertEquals(0, DiscordFrame.encode(DiscordFrame.OP_HANDSHAKE, "{}")[0]);
        assertEquals(2, DiscordFrame.encode(DiscordFrame.OP_CLOSE, "{}")[0]);
    }

    @Test
    void roundTripsBodyIncludingMultibyteUtf8() throws IOException {
        String body = "{\"details\":\"Играет на сервере\"}";
        byte[] encoded = DiscordFrame.encode(DiscordFrame.OP_FRAME, body);

        DiscordFrame.Frame frame = DiscordFrame.read(new ByteArrayInputStream(encoded));

        assertEquals(DiscordFrame.OP_FRAME, frame.opcode());
        assertEquals(body, frame.json());
        assertTrue(frame.isEvent());
    }

    @Test
    void bodyLengthIsMeasuredInBytesNotChars() throws IOException {
        String body = "саб";  // 3 символа -> 6 байт в UTF-8
        byte[] encoded = DiscordFrame.encode(DiscordFrame.OP_HANDSHAKE, body);

        assertEquals(8 + 6, encoded.length);
        assertEquals(body, DiscordFrame.read(new ByteArrayInputStream(encoded)).json());
    }

    @Test
    void shortHeaderIsRejected() {
        ByteArrayInputStream input = new ByteArrayInputStream(new byte[] { 1, 0, 0 });

        IOException error = assertThrows(IOException.class, () -> DiscordFrame.read(input));
        assertTrue(error.getMessage().contains("short read"));
    }

    @Test
    void oversizedDeclaredLengthIsRejectedBeforeAllocation() {
        ByteArrayOutputStream stream = new ByteArrayOutputStream();
        // opcode 1, length = 0x7fffffff
        byte[] header = { 1, 0, 0, 0, (byte) 0xff, (byte) 0xff, (byte) 0xff, 0x7f };
        stream.writeBytes(header);

        IOException error = assertThrows(IOException.class,
                () -> DiscordFrame.read(new ByteArrayInputStream(stream.toByteArray())));
        assertTrue(error.getMessage().contains("дли"));
    }

    @Test
    void negativeDeclaredLengthIsRejected() {
        byte[] header = { 1, 0, 0, 0, (byte) 0xff, (byte) 0xff, (byte) 0xff, (byte) 0xff };

        assertThrows(IOException.class, () -> DiscordFrame.read(new ByteArrayInputStream(header)));
    }

    @Test
    void truncatedBodyYieldsPartialStringWithoutBlocking() throws IOException {
        // length заявлено 100, а в канале только 5 байт: readNBytes на EOF возвращает меньше.
        byte[] header = { 1, 0, 0, 0, 100, 0, 0, 0 };
        byte[] body = "hello".getBytes(StandardCharsets.UTF_8);
        byte[] all = new byte[header.length + body.length];
        System.arraycopy(header, 0, all, 0, header.length);
        System.arraycopy(body, 0, all, header.length, body.length);

        assertEquals("hello", DiscordFrame.read(new ByteArrayInputStream(all)).json());
    }
}
