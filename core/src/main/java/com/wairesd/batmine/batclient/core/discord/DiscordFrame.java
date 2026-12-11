package com.wairesd.batmine.batclient.core.discord;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Побайтовый кодек Discord IPC: little-endian {@code [opcode:4][length:4][json:N]}.
 *
 * <p>Отделён от транспорта и от сборки JSON, чтобы протокол можно было тестировать
 * без клиента Discord.
 */
public final class DiscordFrame {

    /** HANDSHAKE: клиент представляет client_id. */
    public static final int OP_HANDSHAKE = 0;
    /** FRAME: команда или событие. */
    public static final int OP_FRAME     = 1;
    /** CLOSE: корректное завершение сессии. */
    public static final int OP_CLOSE     = 2;

    /** Защита от повреждённого заголовка: не аллокировать по нему массив. */
    public static final int MAX_BODY_BYTES = 65536;

    private DiscordFrame() {}

    /** Заголовки и тело в один байтовый массив, готовый к записи в поток. */
    public static byte[] encode(int opcode, String json) {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        ByteBuffer buffer = ByteBuffer.allocate(8 + body.length).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putInt(opcode);
        buffer.putInt(body.length);
        buffer.put(body);
        return buffer.array();
    }

    /** Прочитать один фрейм из потока. */
    public static Frame read(InputStream input) throws IOException {
        byte[] header = input.readNBytes(8);
        if (header.length < 8) throw new IOException("short read (header)");
        ByteBuffer buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
        int opcode = buffer.getInt();
        int length = buffer.getInt();
        if (length < 0 || length > MAX_BODY_BYTES) {
            throw new IOException("неверная длина фрейма: " + length);
        }
        byte[] body = input.readNBytes(length);
        return new Frame(opcode, new String(body, StandardCharsets.UTF_8));
    }

    /**
     * Один прочитанный фрейм.
     *
     * @param opcode один из {@link #OP_HANDSHAKE}, {@link #OP_FRAME}, {@link #OP_CLOSE}
     * @param json   тело фрейма
     */
    public record Frame(int opcode, String json) {

        public boolean isEvent() { return opcode == OP_FRAME; }
    }
}
