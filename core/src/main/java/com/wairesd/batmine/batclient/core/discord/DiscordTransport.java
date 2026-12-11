package com.wairesd.batmine.batclient.core.discord;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Канал Discord IPC.
 *
 * <p>Выделен как интерфейс, чтобы оркестрацию ({@link DiscordRpcClient}: рукопожатие,
 * отправка presence, переподключение, корректное закрытие) можно было тестировать без
 * запущенного клиента Discord. Реальных реализаций две — именованный канал и unix-сокет,
 * обе внутри {@link DiscordPipe}.
 */
public interface DiscordTransport extends Closeable {

    /** Открывает первый доступный слот; предыдущее соединение закрывается. */
    void open() throws IOException;

    OutputStream output() throws IOException;

    InputStream input() throws IOException;

    boolean isOpen();

    @Override
    void close();
}
