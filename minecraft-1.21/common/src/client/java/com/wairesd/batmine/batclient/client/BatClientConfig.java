package com.wairesd.batmine.batclient.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public class BatClientConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = FabricLoader.getInstance()
            .getConfigDir().resolve("batclient.json");

    private static BatClientConfig INSTANCE;

    public boolean hologramOcclusion     = true;
    public String  hologramOcclusionMode = "LINE";
    public boolean particleCulling       = true;
    public boolean packetDeduplication   = true;
    public boolean textRenderCache       = true;
    public boolean invisibleArmorStandSkip = true;

    public String[]  quickChatCommands = new String[0];
    public int[]     quickChatKeys     = new int[0];
    // Режим "зажать и спамить": пока клавиша слота зажата, команда повторяется.
    // Параллельный массив к quickChatCommands/quickChatKeys (по слотам).
    public boolean[] quickChatRepeat   = new boolean[0];
    // Как часто повторять команду при зажатии (в игровых тиках, 20 тиков = 1 сек).
    // Минимум зажимается в load(), чтобы не спамить каждый тик и не ловить антифлуд.
    public int       quickChatRepeatIntervalTicks = 4;

    // Safe Join / Anti-Kick: временно не отправлять пакеты движения после захода,
    // чтобы не словить "moved too quickly" и успеть телепортнуться командой.
    public boolean safeJoinEnabled       = false;
    public boolean safeJoinAutoOnJoin    = true;   // включать заморозку автоматически при заходе
    public int     safeJoinFreezeSeconds = 5;      // сколько секунд держать заморозку
    public String  safeJoinRescueCommand = "/spawn"; // команда телепорта (пусто = только заморозка)
    public int     safeJoinToggleKey     = -1;     // GLFW-код хоткея ручного тумблера (-1 = выкл)
    // Спам командой: слать команду телепорта несколько тиков подряд, чтобы успеть
    // до смерти в void. attempts = сколько раз, interval = раз в N тиков.
    public int     safeJoinCommandAttempts = 10;   // сколько раз отправить команду (1 = один раз)
    public int     safeJoinCommandInterval = 2;    // интервал между отправками в тиках
    public boolean safeJoinAutoRespawn      = true; // авто-респавн если всё же умер

    // Discord RPC
    public boolean discordRpcEnabled = true;
    public String  discordAppId      = "";   // Discord Application ID (оставить пустым = дефолт)
    public String  discordRpcDetails = "";   // Переопределить строку Details (пустое = авто)
    public String  discordRpcState   = "BatMine"; // Строка State

    /**
     * Выравнивает длины параллельных массивов биндов (commands/keys/repeat).
     * За общую длину берётся минимум commands/keys; repeat дополняется false
     * (старые конфиги без этого поля), а лишние элементы обрезаются.
     */
    void normalizeQuickChat() {
        if (quickChatCommands == null) quickChatCommands = new String[0];
        if (quickChatKeys == null)     quickChatKeys = new int[0];
        if (quickChatRepeat == null)   quickChatRepeat = new boolean[0];

        int len = Math.min(quickChatCommands.length, quickChatKeys.length);

        String[]  cmds = new String[len];
        int[]     keys = new int[len];
        boolean[] rep  = new boolean[len];
        System.arraycopy(quickChatCommands, 0, cmds, 0, len);
        System.arraycopy(quickChatKeys,     0, keys, 0, len);
        System.arraycopy(quickChatRepeat, 0, rep, 0, Math.min(len, quickChatRepeat.length));

        quickChatCommands = cmds;
        quickChatKeys     = keys;
        quickChatRepeat   = rep;
    }

    public static BatClientConfig get() {
        if (INSTANCE == null) INSTANCE = load();
        return INSTANCE;
    }

    public void save() {
        try { Files.writeString(CONFIG_PATH, GSON.toJson(this)); }
        catch (IOException e) { e.printStackTrace(); }
    }

    private static BatClientConfig load() {
        if (Files.exists(CONFIG_PATH)) {
            try {
                BatClientConfig cfg = GSON.fromJson(Files.readString(CONFIG_PATH), BatClientConfig.class);
                if (cfg.quickChatCommands == null) cfg.quickChatCommands = new String[0];
                if (cfg.quickChatKeys == null)     cfg.quickChatKeys = new int[0];
                if (cfg.quickChatRepeat == null)   cfg.quickChatRepeat = new boolean[0];
                cfg.normalizeQuickChat();
                if (cfg.quickChatRepeatIntervalTicks < 1) cfg.quickChatRepeatIntervalTicks = 1;
                return cfg;
            } catch (IOException e) { e.printStackTrace(); }
        }
        BatClientConfig cfg = new BatClientConfig();
        cfg.save();
        return cfg;
    }
}
