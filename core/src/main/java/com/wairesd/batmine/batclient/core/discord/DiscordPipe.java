package com.wairesd.batmine.batclient.core.discord;

import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.SocketChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Транспорт Discord IPC: именованный канал в Windows, unix-сокет в остальном.
 *
 * <p>Не зависит от Minecraft, поэтому живёт в ядре и переиспользуется обеими версиями
 * без копирования. Слоты {@code discord-ipc-0..9} перебираются, как это делает сам клиент Discord.
 */
public final class DiscordPipe implements DiscordTransport {

    private static final Logger LOGGER = LoggerFactory.getLogger("BatClient/Discord");

    /** Клиент Discord создаёт сокеты в диапазонах 0..9. */
    public static final int MAX_SLOT = 9;

    /** Каталоги, в которых Discord обычно размещает unix-сокет, в порядке приоритета. */
    private static final String[] UNIX_ENV_BASES = { "XDG_RUNTIME_DIR", "TMPDIR", "TMP", "TEMP" };

    private RandomAccessFile windowsPipe;
    private SocketChannel    unixChannel;
    private OutputStream     out;
    private InputStream      in;

    @Override
    public void open() throws IOException {
        close();
        if (isWindows()) {
            openWindows();
        } else {
            openUnix();
        }
    }

    @Override
    public OutputStream output() throws IOException {
        OutputStream stream = out;
        if (stream == null) throw new IOException("pipe закрыт");
        return stream;
    }

    @Override
    public InputStream input() throws IOException {
        InputStream stream = in;
        if (stream == null) throw new IOException("pipe закрыт");
        return stream;
    }

    @Override
    public void close() {
        RandomAccessFile pipe = windowsPipe;
        SocketChannel    ch   = unixChannel;
        windowsPipe = null;
        unixChannel = null;
        out = null;
        in  = null;
        if (ch != null) {
            try { ch.close(); } catch (IOException ignored) {}
        }
        if (pipe != null) {
            try { pipe.close(); } catch (IOException ignored) {}
        }
    }

    public boolean isOpen() { return out != null && in != null; }

    private void openWindows() throws IOException {
        for (int slot = 0; slot <= MAX_SLOT; slot++) {
            try {
                RandomAccessFile pipe = new RandomAccessFile(
                        "\\\\.\\pipe\\discord-ipc-" + slot, "rw");
                FileDescriptor fd = pipe.getFD();
                out = new FileOutputStream(fd);
                in  = new FileInputStream(fd);
                windowsPipe = pipe;
                LOGGER.debug("[BatClient] Discord pipe: discord-ipc-{}", slot);
                return;
            } catch (IOException ignored) {
                // Слот занят другим клиентом Discord либо не существует.
            }
        }
        throw new IOException("Discord pipe не найден (Discord запущен?)");
    }

    private void openUnix() throws IOException {
        for (Path candidate : unixSocketCandidates()) {
            if (!Files.exists(candidate)) continue;
            try {
                SocketChannel channel = SocketChannel.open(UnixDomainSocketAddress.of(candidate));
                unixChannel = channel;
                out = java.nio.channels.Channels.newOutputStream(channel);
                in  = java.nio.channels.Channels.newInputStream(channel);
                LOGGER.debug("[BatClient] Discord socket: {}", candidate);
                return;
            } catch (IOException ignored) {
                // Файл сокета мог остаться от завершённого клиента Discord.
            }
        }
        throw new IOException("Discord socket не найден");
    }

    private static Iterable<Path> unixSocketCandidates() {
        java.util.List<Path> result = new java.util.ArrayList<>();
        for (String variable : UNIX_ENV_BASES) {
            String base = System.getenv(variable);
            if (base == null || base.isBlank()) continue;
            for (int slot = 0; slot <= MAX_SLOT; slot++) {
                result.add(Path.of(base, "discord-ipc-" + slot));
            }
        }
        for (int slot = 0; slot <= MAX_SLOT; slot++) {
            result.add(Path.of("/tmp", "discord-ipc-" + slot));
        }
        return result;
    }

    static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }
}
