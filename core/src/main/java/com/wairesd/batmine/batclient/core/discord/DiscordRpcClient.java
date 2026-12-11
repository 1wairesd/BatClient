package com.wairesd.batmine.batclient.core.discord;

import java.io.IOException;
import java.io.OutputStream;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Оркестрация Discord Rich Presence: подключение, переподключение, периодические
 * обновления, корректное освобождение ресурсов.
 *
 * <p>Всё общение с Discord идёт на <b>одном</b> потоке планировщика: отправка и чтение
 * фреймов не могут перемешаться (в прежней реализации пул был на два потока).
 * Состояние игры в этот класс попадает только через {@link #publish} из клиентского треда
 * в виде immutable-снимка — фоновый поток не обращается к Minecraft вообще.
 */
public final class DiscordRpcClient implements AutoCloseable {

    private static final Logger LOGGER = LoggerFactory.getLogger("BatClient/Discord");

    public static final long RECONNECT_DELAY_SECONDS = 15;
    public static final long UPDATE_PERIOD_SECONDS   = 15;
    /** Имя рабочего потока — по нему проверяют, что после {@code CLIENT_STOPPING} тред умер. */
    public static final String THREAD_NAME = "BatClient-Discord-RPC";
    /**
     * Сколько миллисекунд ждём рабочий поток при {@link #stop()}: фрейм CLOSE должен
     * успеть уйти, а к моменту выхода клиента не должно остаться фоновых задач (§13).
     * Больше не ждём — поток демонический, зависший пайп не имеет права вешать выключение.
     */
    public static final long STOP_TIMEOUT_MS = 1000;

    /** То, что ядро должно знать о настройках, не видя BatClientConfig. */
    public interface Settings {
        boolean enabled();

        /** Application ID; пустая строка или {@code null} означает {@link DiscordPresence#DEFAULT_APP_ID}. */
        String  appId();
    }

    private final Settings settings;
    private final DiscordTransport transport;

    private final AtomicBoolean connected = new AtomicBoolean(false);
    private final AtomicBoolean running   = new AtomicBoolean(false);
    private final AtomicReference<DiscordPresence.Snapshot> published =
            new AtomicReference<>(new DiscordPresence.Snapshot(false, null, null, null));

    private volatile long startTimestamp;

    /** Пересоздаётся при каждом {@link #start()}, потому что shutdown() необратим. */
    private ScheduledExecutorService scheduler;
    private volatile ScheduledFuture<?> reconnectFuture;
    private volatile ScheduledFuture<?> updateFuture;

    public DiscordRpcClient(Settings settings) {
        this(settings, new DiscordPipe());
    }

    public DiscordRpcClient(Settings settings, DiscordTransport transport) {
        this.settings = settings;
        this.transport = transport;
    }

    // ── Жизненный цикл ────────────────────────────────────────────────────────

    public void start() {
        if (running.getAndSet(true)) return;
        startTimestamp = System.currentTimeMillis() / 1000L;
        scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, THREAD_NAME);
            thread.setDaemon(true);
            return thread;
        });
        scheduleConnect(0);
    }

    /**
     * Публикует снимок состояния игры. Вызывать только из клиентского треда.
     *
     * <p>Одинаковые снимки не приводят к сетевой операции, поэтому метод можно звать
     * каждый тик. Отключение настройки корректно закрывает сессию.
     */
    public void publish(DiscordPresence.Snapshot snapshot) {
        ScheduledExecutorService executor = scheduler;
        if (!running.get() || executor == null || executor.isShutdown()) return;

        boolean changed = !snapshot.equals(published.getAndSet(snapshot));

        if (!settings.enabled()) {
            if (connected.get()) executor.execute(this::doDisconnect);
            return;
        }
        if (!connected.get()) {
            // Настройку могли включить после старта — соединяемся по первой публикации,
            // но не ставим дублирующую задачу, если подключение уже в графике.
            ScheduledFuture<?> pending = reconnectFuture;
            if (pending == null || pending.isDone()) scheduleConnect(0);
            return;
        }
        if (changed) executor.execute(this::sendActivity);
    }

    /** Принудительная отправка текущего снимка (например, на JOIN/DISCONNECT). */
    public void update() {
        ScheduledExecutorService executor = scheduler;
        if (!settings.enabled() || !connected.get()) return;
        if (executor == null || executor.isShutdown()) return;
        executor.execute(this::sendActivity);
    }

    public void stop() {
        if (!running.getAndSet(false)) return;
        ScheduledExecutorService executor = scheduler;
        cancelFuture(reconnectFuture);
        cancelFuture(updateFuture);
        if (executor != null && !executor.isShutdown()) {
            executor.execute(this::doDisconnect);
            executor.shutdown();
            awaitWorker(executor);
        }
        scheduler = null;
    }

    /**
     * Ждёт завершения потока планировщика, чтобы после {@code CLIENT_STOPPING} не осталось
     * ни живой задачи, ни открытого канала. Ограничение по времени принципиально:
     * зависший транспорт Discord не должен тормозить выключение клиента.
     */
    private static void awaitWorker(ScheduledExecutorService executor) {
        try {
            if (!executor.awaitTermination(STOP_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    public boolean isConnected() { return connected.get(); }

    @Override
    public void close() { stop(); }

    // ── Подключение ───────────────────────────────────────────────────────────

    private void scheduleConnect(long delaySeconds) {
        ScheduledExecutorService executor = scheduler;
        if (!running.get() || executor == null || executor.isShutdown()) return;
        reconnectFuture = executor.schedule(this::doConnect, delaySeconds, TimeUnit.SECONDS);
    }

    private void doConnect() {
        if (!running.get()) return;
        if (!settings.enabled()) {
            // Настройку ещё не включили: дешёвый опрос, чтобы включить можно было без рестарта.
            scheduleConnect(RECONNECT_DELAY_SECONDS);
            return;
        }
        try {
            transport.open();
            handshake();
            connected.set(true);
            LOGGER.info("[BatClient] Discord RPC подключён");
            sendActivity();
            startPeriodicUpdates();
        } catch (Exception e) {
            LOGGER.warn("[BatClient] Discord RPC: не удалось подключиться — {}", e.getMessage());
            connected.set(false);
            transport.close();
            scheduleConnect(RECONNECT_DELAY_SECONDS);
        }
    }

    private void doDisconnect() {
        cancelFuture(updateFuture);
        if (connected.getAndSet(false)) {
            try {
                sendFrame(DiscordFrame.OP_CLOSE, DiscordJson.close(appId()));
            } catch (Exception ignored) {
                // Канал уже мог быть закрыт вместе с клиентом Discord.
            }
        }
        transport.close();
        LOGGER.info("[BatClient] Discord RPC отключён");
    }

    private void startPeriodicUpdates() {
        ScheduledExecutorService executor = scheduler;
        if (executor == null || executor.isShutdown()) return;
        cancelFuture(updateFuture);
        updateFuture = executor.scheduleAtFixedRate(
                this::onPeriodicTick, UPDATE_PERIOD_SECONDS, UPDATE_PERIOD_SECONDS, TimeUnit.SECONDS);
    }

    /**
     * Очередной период обновления. В работе вызывается только потоком планировщика;
     * пакетно-приватно — чтобы его можно было проверить без ожидания 15 секунд.
     *
     * <p>Настройку могли выключить и без переподключения: продолжать слать SET_ACTIVITY
     * после этого нельзя, поэтому тик же и закрывает сессию.</p>
     */
    void onPeriodicTick() {
        if (!running.get() || !connected.get()) return;
        if (!settings.enabled()) {
            doDisconnect();
            return;
        }
        sendActivity();
    }

    // ── Протокол ──────────────────────────────────────────────────────────────

    private void handshake() throws IOException {
        sendFrame(DiscordFrame.OP_HANDSHAKE, DiscordJson.handshake(appId()));
        // Discord отвечает READY; ответ читаем, чтобы не оставлять недочитанные байты в канале.
        DiscordFrame.Frame response = DiscordFrame.read(transport.input());
        LOGGER.debug("[BatClient] Discord handshake response: {}", response.json());
    }

    private void sendActivity() {
        if (!connected.get()) return;
        try {
            DiscordPresence.Text text = DiscordPresence.resolve(published.get());
            String payload = DiscordPresence.setActivityCommand(
                    text, startTimestamp, ProcessHandle.current().pid(), UUID.randomUUID().toString());
            LOGGER.debug("[BatClient] Sending activity: {}", payload);
            sendFrame(DiscordFrame.OP_FRAME, payload);
            DiscordFrame.Frame response = DiscordFrame.read(transport.input());
            LOGGER.debug("[BatClient] Activity response: {}", response.json());
        } catch (IOException e) {
            LOGGER.warn("[BatClient] Discord RPC отправка failed: {}", e.getMessage());
            connected.set(false);
            transport.close();
            scheduleConnect(RECONNECT_DELAY_SECONDS);
        }
    }

    private void sendFrame(int opcode, String json) throws IOException {
        OutputStream output = transport.output();
        output.write(DiscordFrame.encode(opcode, json));
        output.flush();
    }

    private String appId() {
        String id = settings.appId();
        return (id == null || id.isBlank()) ? DiscordPresence.DEFAULT_APP_ID : id;
    }

    private static void cancelFuture(ScheduledFuture<?> future) {
        if (future != null) future.cancel(false);
    }
}
