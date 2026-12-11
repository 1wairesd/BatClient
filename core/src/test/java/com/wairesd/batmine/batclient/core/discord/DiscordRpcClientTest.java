package com.wairesd.batmine.batclient.core.discord;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Оркестрация сессии на подставном транспорте: без клиента Discord и без Minecraft.
 */
class DiscordRpcClientTest {

    private DiscordRpcClient client;

    @AfterEach
    void tearDown() {
        if (client != null) client.stop();
    }

    @Test
    void startHandshakesThenSendsActivity() throws Exception {
        FakeTransport transport = new FakeTransport();
        client = new DiscordRpcClient(alwaysEnabled(), transport);

        client.start();

        assertTrue(await(transport::hasHandshake), "HANDSHAKE не отправлен");
        assertTrue(await(() -> transport.count(DiscordFrame.OP_FRAME, "SET_ACTIVITY") >= 1),
                "SET_ACTIVITY не отправлен после рукопожатия");
        assertTrue(await(client::isConnected));
        assertTrue(transport.opened.get());
    }

    @Test
    void defaultAppIdIsUsedWhenSettingIsBlank() throws Exception {
        FakeTransport transport = new FakeTransport();
        client = new DiscordRpcClient(new DiscordRpcClient.Settings() {
            @Override public boolean enabled() { return true; }
            @Override public String appId() { return "  "; }
        }, transport);

        client.start();

        assertTrue(await(transport::hasHandshake));
        assertTrue(transport.frames.get(0)[1].contains(DiscordPresence.DEFAULT_APP_ID),
                transport.frames.get(0)[1]);
    }

    @Test
    void publishSendsOnlyOnActualChange() throws Exception {
        FakeTransport transport = new FakeTransport();
        client = new DiscordRpcClient(alwaysEnabled(), transport);
        client.start();
        assertTrue(awaitSession(transport, client));

        DiscordPresence.Snapshot snapshot =
                new DiscordPresence.Snapshot(true, "mc.batmine.org", "", "");
        client.publish(snapshot);
        assertTrue(await(() -> transport.count(DiscordFrame.OP_FRAME, "SET_ACTIVITY") >= 2),
                "первая публикация не отправлена");

        int afterFirst = transport.count(DiscordFrame.OP_FRAME, "SET_ACTIVITY");
        client.publish(snapshot);
        client.publish(snapshot);
        Thread.sleep(200);

        assertEquals(afterFirst, transport.count(DiscordFrame.OP_FRAME, "SET_ACTIVITY"),
                "неизменившийся снимок не должен порождать сетевую операцию");

        client.publish(new DiscordPresence.Snapshot(true, "other.example", "", ""));
        assertTrue(await(() -> transport.count(DiscordFrame.OP_FRAME, "SET_ACTIVITY") > afterFirst));
    }

    @Test
    void disabledSettingNeverConnects() throws Exception {
        FakeTransport transport = new FakeTransport();
        client = new DiscordRpcClient(new DiscordRpcClient.Settings() {
            @Override public boolean enabled() { return false; }
            @Override public String appId() { return "1"; }
        }, transport);

        client.start();
        Thread.sleep(300);

        assertFalse(client.isConnected());
        assertFalse(transport.opened.get(), "транспорт открыт при выключенной настройке");
        assertTrue(transport.frames.isEmpty());
    }

    @Test
    void disablingAfterConnectClosesSessionGracefully() throws Exception {
        FakeTransport transport = new FakeTransport();
        AtomicBoolean enabled = new AtomicBoolean(true);
        client = new DiscordRpcClient(new DiscordRpcClient.Settings() {
            @Override public boolean enabled() { return enabled.get(); }
            @Override public String appId() { return "1544"; }
        }, transport);
        client.start();
        assertTrue(awaitSession(transport, client), "сессия не установлена");

        enabled.set(false);
        client.publish(new DiscordPresence.Snapshot(false, null, "", ""));

        assertTrue(await(() -> transport.count(DiscordFrame.OP_CLOSE, null) >= 1),
                "CLOSE не отправлен при выключении");
        assertTrue(await(() -> !client.isConnected()));
    }

    @Test
    void openFailureLeavesClientDisconnectedAndSchedulesRetry() throws Exception {
        FakeTransport transport = new FakeTransport();
        transport.failOpen = true;
        client = new DiscordRpcClient(alwaysEnabled(), transport);

        client.start();
        Thread.sleep(300);

        assertFalse(client.isConnected());
        // Повторная попытка поставлена в график и не падает повторно на пустом месте.
        assertTrue(transport.openAttempts.get() >= 1);
    }

    @Test
    void stopClosesTransportAndSendsCloseFrame() throws Exception {
        FakeTransport transport = new FakeTransport();
        client = new DiscordRpcClient(alwaysEnabled(), transport);
        client.start();
        assertTrue(awaitSession(transport, client));

        client.stop();

        assertTrue(await(() -> transport.count(DiscordFrame.OP_CLOSE, null) >= 1));
        assertTrue(await(() -> !transport.isOpen()));
        assertFalse(client.isConnected());
    }

    @Test
    void stopDoesNotReturnBeforeCloseFrameIsWritten() throws Exception {
        FakeTransport transport = new FakeTransport();
        client = new DiscordRpcClient(alwaysEnabled(), transport);
        client.start();
        assertTrue(awaitSession(transport, client));

        client.stop();

        // Без ожидания рабочего потока stop() возвращался бы с незакрытым каналом,
        // а CLIENT_STOPPING мог бы оборвать запись фрейма CLOSE (§13).
        assertTrue(transport.closed.get(), "стоп завершился раньше, чем канал закрыт");
        assertTrue(transport.count(DiscordFrame.OP_CLOSE, null) >= 1, "CLOSE не дописан до возврата");
    }

    @Test
    void stopLeavesNoBackgroundThread() throws Exception {
        FakeTransport transport = new FakeTransport();
        client = new DiscordRpcClient(alwaysEnabled(), transport);
        client.start();
        assertTrue(await(transport::hasHandshake));
        assertTrue(await(() -> workerThread() != null), "поток планировщика не создан");

        client.stop();

        assertTrue(await(() -> workerThread() == null),
                "поток планировщика пережил stop()");
    }

    @Test
    void periodicTickClosesSessionWhenSettingTurnedOff() throws Exception {
        FakeTransport transport = new FakeTransport();
        AtomicBoolean enabled = new AtomicBoolean(true);
        client = new DiscordRpcClient(switchable(enabled), transport);
        client.start();
        assertTrue(await(transport::hasHandshake), "HANDSHAKE не отправлен");
        assertTrue(await(() -> transport.count(DiscordFrame.OP_FRAME, "SET_ACTIVITY") >= 1),
                "активность не отправлена сразу после рукопожатия");
        int activities = transport.count(DiscordFrame.OP_FRAME, "SET_ACTIVITY");

        enabled.set(false);
        client.onPeriodicTick();

        assertTrue(await(() -> transport.count(DiscordFrame.OP_CLOSE, null) >= 1),
                "тик не закрыл сессию после выключения настройки");
        assertFalse(client.isConnected());
        assertEquals(activities, transport.count(DiscordFrame.OP_FRAME, "SET_ACTIVITY"),
                "после выключения периодический тик не должен слать активность");
    }

    @Test
    void periodicTickAfterStopSendsNothing() throws Exception {
        FakeTransport transport = new FakeTransport();
        client = new DiscordRpcClient(alwaysEnabled(), transport);
        client.start();
        assertTrue(await(transport::hasHandshake));

        client.stop();
        int frames = transport.frames.size();
        client.onPeriodicTick();

        assertEquals(frames, transport.frames.size(), "после остановки фоновых отправок не было");
    }

    @Test
    void startIsIdempotent() throws Exception {
        FakeTransport transport = new FakeTransport();
        client = new DiscordRpcClient(alwaysEnabled(), transport);

        client.start();
        client.start();

        assertTrue(await(transport::hasHandshake));
        Thread.sleep(150);
        assertEquals(1, transport.count(DiscordFrame.OP_HANDSHAKE, null),
                "второй start() не должен переподключаться");
    }

    // ── Инфраструктура теста ──────────────────────────────────────────────────

    private static DiscordRpcClient.Settings alwaysEnabled() {
        return new DiscordRpcClient.Settings() {
            @Override public boolean enabled() { return true; }
            @Override public String appId() { return "1544358686124806187"; }
        };
    }

    private static DiscordRpcClient.Settings switchable(AtomicBoolean enabled) {
        return new DiscordRpcClient.Settings() {
            @Override public boolean enabled() { return enabled.get(); }
            @Override public String appId() { return "1544"; }
        };
    }

    private static Thread workerThread() {
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            if (DiscordRpcClient.THREAD_NAME.equals(thread.getName())) return thread;
        }
        return null;
    }

    private static boolean await(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 3000L;
        while (System.currentTimeMillis() < deadline) {
            if (condition.getAsBoolean()) return true;
            Thread.sleep(20L);
        }
        return condition.getAsBoolean();
    }

    /**
     * Ждёт не только видимого HANDSHAKE, но и установленного соединения. Рамка рукопожатия
     * уходит в транспорт внутри {@code handshake()}, то есть до {@code connected.set(true)}:
     * тест, который переключает настройку сразу после HANDSHAKE, иначе может застать
     * {@code publish()} в ветке «ещё не подключены» — CLOSE не ставится в очередь, и
     * проверка флапает только на холодной сборке.
     */
    private static boolean awaitSession(FakeTransport transport, DiscordRpcClient client)
            throws InterruptedException {
        return await(transport::hasHandshake) && await(client::isConnected);
    }

    /** Записанный фрейм: [opcode, json]. */
    private static final class FakeTransport implements DiscordTransport {

        // Пишется из потока клиента, читается из тестового — поэтому copy-on-write.
        final List<String[]> frames = new CopyOnWriteArrayList<>();
        final AtomicBoolean opened = new AtomicBoolean(false);
        final AtomicBoolean closed = new AtomicBoolean(true);
        final AtomicInteger openAttempts = new AtomicInteger();
        volatile boolean failOpen;

        private final ByteArrayOutputStream sink = new ByteArrayOutputStream();

        @Override
        public void open() throws IOException {
            openAttempts.incrementAndGet();
            if (failOpen) throw new IOException("нет слота");
            sink.reset();
            frames.clear();
            opened.set(true);
            closed.set(false);
        }

        @Override
        public OutputStream output() {
            return new OutputStream() {
                @Override public void write(int b) { sink.write(b); }
                @Override public void write(byte[] b, int off, int len) { sink.write(b, off, len); }
                @Override public void flush() { drain(); }
            };
        }

        @Override
        public InputStream input() {
            return new EndlessFrameStream(DiscordFrame.OP_FRAME, "{\"evt\":\"READY\"}");
        }

        @Override
        public boolean isOpen() { return !closed.get(); }

        @Override
        public void close() {
            drain();
            closed.set(true);
            opened.set(false);
        }

        private void drain() {
            byte[] bytes = sink.toByteArray();
            int offset = 0;
            while (offset + 8 <= bytes.length) {
                int opcode = littleEndianInt(bytes, offset);
                int length = littleEndianInt(bytes, offset + 4);
                if (length < 0 || offset + 8 + length > bytes.length) break;
                frames.add(new String[] {
                        String.valueOf(opcode),
                        new String(bytes, offset + 8, length, StandardCharsets.UTF_8) });
                offset += 8 + length;
            }
            sink.reset();
        }

        boolean hasHandshake() { return count(DiscordFrame.OP_HANDSHAKE, null) >= 1; }

        int count(int opcode, String contains) {
            int total = 0;
            for (String[] frame : frames) {
                if (!frame[0].equals(String.valueOf(opcode))) continue;
                if (contains == null || frame[1].contains(contains)) total++;
            }
            return total;
        }
    }

    private static int littleEndianInt(byte[] bytes, int offset) {
        return (bytes[offset] & 0xff)
                | ((bytes[offset + 1] & 0xff) << 8)
                | ((bytes[offset + 2] & 0xff) << 16)
                | ((bytes[offset + 3] & 0xff) << 24);
    }

    /** Поток, который никогда не заканчивается: каждый read возвращает тот же фрейм. */
    private static final class EndlessFrameStream extends InputStream {

        private final byte[] frame;
        private int position;

        EndlessFrameStream(int opcode, String json) {
            this.frame = DiscordFrame.encode(opcode, json);
        }

        @Override
        public int read() {
            if (position >= frame.length) position = 0;
            return frame[position++] & 0xff;
        }

        @Override
        public int read(byte[] target, int offset, int length) {
            if (length <= 0) return 0;
            if (position >= frame.length) position = 0;
            int available = Math.min(length, frame.length - position);
            System.arraycopy(frame, position, target, offset, available);
            position += available;
            return available;
        }
    }
}
