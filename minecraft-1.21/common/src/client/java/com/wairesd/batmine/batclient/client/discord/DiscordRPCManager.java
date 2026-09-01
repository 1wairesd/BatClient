package com.wairesd.batmine.batclient.client.discord;

import com.google.gson.JsonObject;
import com.wairesd.batmine.batclient.client.BatClientConfig;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ServerInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Discord Rich Presence через IPC (без нативных библиотек).
 * Протокол: little-endian [opcode:4][length:4][json:N] фреймы.
 *
 * Opcode 0 = HANDSHAKE
 * Opcode 1 = FRAME (команды / события)
 * Opcode 2 = CLOSE
 */
public class DiscordRPCManager {

    private static final Logger LOGGER = LoggerFactory.getLogger("BatClient/Discord");

    // ── Singleton ─────────────────────────────────────────────────────────────
    private static DiscordRPCManager INSTANCE;
    public  static DiscordRPCManager get() {
        if (INSTANCE == null) INSTANCE = new DiscordRPCManager();
        return INSTANCE;
    }

    // ── App ID ────────────────────────────────────────────────────────────────
    /**
     * Application ID из Discord Developer Portal.
     * Разработчик вставляет один раз — игроки ничего не трогают.
     * Иконки загружаются на той же странице: Rich Presence → Art Assets.
     */
    private static final String DEFAULT_APP_ID = "1544358686124806187";

    // ── State ─────────────────────────────────────────────────────────────────
    private RandomAccessFile pipe;
    private Object           unixCh;
    private OutputStream     out;
    private InputStream      in;

    private final AtomicBoolean connected = new AtomicBoolean(false);
    private final AtomicBoolean running   = new AtomicBoolean(false);
    private long startTimestamp;

    // Пересоздаётся при каждом start() — т.к. shutdown() необратим
    private ScheduledExecutorService scheduler;

    private ScheduledFuture<?> reconnectFuture;
    private ScheduledFuture<?> updateFuture;

    private DiscordRPCManager() {}

    // ── Public API ────────────────────────────────────────────────────────────

    public void start() {
        if (running.getAndSet(true)) return;
        startTimestamp = System.currentTimeMillis() / 1000L;
        // Пересоздаём планировщик — старый мог быть shutdown()'ом
        scheduler = Executors.newScheduledThreadPool(2, r -> {
            Thread t = new Thread(r, "BatClient-Discord-RPC");
            t.setDaemon(true);
            return t;
        });
        scheduleConnect(0);
    }

    public void update() {
        if (!isEnabled() || !connected.get()) return;
        if (scheduler == null || scheduler.isShutdown()) return;
        scheduler.execute(this::sendActivity);
    }

    public void stop() {
        running.set(false);
        cancelFuture(reconnectFuture);
        cancelFuture(updateFuture);
        if (scheduler != null && !scheduler.isShutdown()) {
            scheduler.execute(this::doDisconnect);
            scheduler.shutdown();
        }
    }

    public boolean isConnected() { return connected.get(); }

    // ── Connect ───────────────────────────────────────────────────────────────

    private void scheduleConnect(long delaySeconds) {
        if (!running.get()) return;
        reconnectFuture = scheduler.schedule(this::doConnect, delaySeconds, TimeUnit.SECONDS);
    }

    private void doConnect() {
        if (!isEnabled() || !running.get()) return;
        try {
            openPipe();
            handshake();
            connected.set(true);
            LOGGER.info("[BatClient] Discord RPC подключён");
            sendActivity();
            startPeriodicUpdates();
        } catch (Exception e) {
            LOGGER.warn("[BatClient] Discord RPC: не удалось подключиться — {}", e.getMessage());
            connected.set(false);
            closePipe();
            scheduleConnect(15);
        }
    }

    private void doDisconnect() {
        if (connected.getAndSet(false)) {
            try {
                // Opcode 2 = graceful close
                sendFrame(2, "{\"v\":1,\"client_id\":\"" + getAppId() + "\"}");
            } catch (Exception ignored) {}
        }
        closePipe();
        LOGGER.info("[BatClient] Discord RPC отключён");
    }

    private void startPeriodicUpdates() {
        cancelFuture(updateFuture);
        updateFuture = scheduler.scheduleAtFixedRate(() -> {
            if (!running.get() || !connected.get()) return;
            sendActivity();
        }, 15, 15, TimeUnit.SECONDS);
    }

    // ── Pipe I/O ──────────────────────────────────────────────────────────────

    private void openPipe() throws IOException {
        closePipe();
        String os = System.getProperty("os.name", "").toLowerCase();
        if (os.contains("win")) {
            openWindowsPipe();
        } else {
            openUnixSocket();
        }
    }

    private void openWindowsPipe() throws IOException {
        for (int i = 0; i <= 9; i++) {
            try {
                pipe = new RandomAccessFile("\\\\.\\pipe\\discord-ipc-" + i, "rw");
                out  = new FileOutputStream(pipe.getFD());
                in   = new FileInputStream(pipe.getFD());
                LOGGER.debug("[BatClient] Discord pipe: discord-ipc-{}", i);
                return;
            } catch (IOException ignored) {}
        }
        throw new IOException("Discord pipe не найден (Discord запущен?)");
    }

    private void openUnixSocket() throws IOException {
        String[] bases = {
            System.getenv("XDG_RUNTIME_DIR"),
            System.getenv("TMPDIR"),
            System.getenv("TMP"),
            System.getenv("TEMP"),
            "/tmp"
        };
        for (String base : bases) {
            if (base == null || base.isBlank()) continue;
            for (int i = 0; i <= 9; i++) {
                java.nio.file.Path p = java.nio.file.Paths.get(base, "discord-ipc-" + i);
                if (java.nio.file.Files.exists(p)) {
                    java.nio.channels.SocketChannel ch = java.nio.channels.SocketChannel.open(
                        java.net.UnixDomainSocketAddress.of(p));
                    unixCh = ch;
                    out = java.nio.channels.Channels.newOutputStream(ch);
                    in  = java.nio.channels.Channels.newInputStream(ch);
                    return;
                }
            }
        }
        throw new IOException("Discord socket не найден");
    }

    private void closePipe() {
        try { if (pipe   != null) pipe.close();   } catch (IOException ignored) {}
        try { if (unixCh != null) ((java.io.Closeable) unixCh).close(); } catch (IOException ignored) {}
        pipe = null; unixCh = null; out = null; in = null;
    }

    // ── Protocol ──────────────────────────────────────────────────────────────

    private void handshake() throws IOException {
        // Отправляем HANDSHAKE
        JsonObject hs = new JsonObject();
        hs.addProperty("v",         1);
        hs.addProperty("client_id", getAppId());
        sendFrame(0, hs.toString());

        // Читаем ответ (Discord пришлёт READY событие, opcode 1)
        String response = readFrame();
        LOGGER.debug("[BatClient] Discord handshake response: {}", response);
        // Не бросаем исключение — если ответ пришёл, считаем соединение установленным
    }

    private void sendActivity() {
        if (!connected.get()) return;
        try {
            String payload = buildActivityPayload();
            LOGGER.debug("[BatClient] Sending activity: {}", payload);
            sendFrame(1, payload);
            // Читаем ответ асинхронно чтобы не блокировать
            String resp = readFrame();
            LOGGER.debug("[BatClient] Activity response: {}", resp);
        } catch (IOException e) {
            LOGGER.warn("[BatClient] Discord RPC отправка failed: {}", e.getMessage());
            connected.set(false);
            closePipe();
            scheduleConnect(15);
        }
    }

    private void sendFrame(int opcode, String json) throws IOException {
        if (out == null) throw new IOException("pipe закрыт");
        byte[] body = json.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        ByteBuffer buf = ByteBuffer.allocate(8 + body.length).order(ByteOrder.LITTLE_ENDIAN);
        buf.putInt(opcode);
        buf.putInt(body.length);
        buf.put(body);
        synchronized (this) {
            out.write(buf.array());
            out.flush();
        }
    }

    private String readFrame() throws IOException {
        if (in == null) throw new IOException("pipe закрыт");
        byte[] header = in.readNBytes(8);
        if (header.length < 8) throw new IOException("short read (header)");
        ByteBuffer hbuf = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
        int opcode = hbuf.getInt();
        int length = hbuf.getInt();
        if (length < 0 || length > 65536) throw new IOException("неверная длина фрейма: " + length);
        byte[] body = in.readNBytes(length);
        return new String(body, java.nio.charset.StandardCharsets.UTF_8);
    }

    // ── Payload ───────────────────────────────────────────────────────────────

    private String buildActivityPayload() {
        MinecraftClient mc  = MinecraftClient.getInstance();
        BatClientConfig cfg = BatClientConfig.get();

        String details;
        String state;

        if (mc != null && mc.world != null) {
            ServerInfo server = mc.getCurrentServerEntry();
            if (server != null) {
                details = "Играет на сервере";
                state   = server.address;
            } else {
                details = "Одиночная игра";
                state   = cfg.discordRpcState.isBlank() ? "BatMine" : cfg.discordRpcState;
            }
        } else {
            details = "В главном меню";
            state   = cfg.discordRpcState.isBlank() ? "BatMine" : cfg.discordRpcState;
        }

        if (!cfg.discordRpcDetails.isBlank()) details = cfg.discordRpcDetails;

        return "{"
            + "\"cmd\":\"SET_ACTIVITY\","
            + "\"args\":{"
            +   "\"pid\":" + ProcessHandle.current().pid() + ","
            +   "\"activity\":{"
            +     "\"details\":\"" + esc(details) + "\","
            +     "\"state\":\"" + esc(state) + "\","
            +     "\"timestamps\":{\"start\":" + startTimestamp + "},"
            +     "\"instance\":false"
            +   "}"
            + "},"
            + "\"nonce\":\"" + UUID.randomUUID() + "\""
            + "}";
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private static String esc(String s) {
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r");
    }

    private static String getAppId() {
        String id = BatClientConfig.get().discordAppId;
        return (id == null || id.isBlank()) ? DEFAULT_APP_ID : id;
    }

    private static boolean isEnabled() {
        return BatClientConfig.get().discordRpcEnabled;
    }

    private static void cancelFuture(ScheduledFuture<?> f) {
        if (f != null) f.cancel(false);
    }
}
