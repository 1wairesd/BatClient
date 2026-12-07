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
    public boolean physgunScrollLock     = true;
    public boolean physgunBeam           = true;
    public boolean physgunRaiseArms        = false;
    // Ствол пушки относительно кисти в системе руки (пиксели модели): x вбок, y вдоль руки вниз, z вперёд.
    // Луч идёт от этой точки и двигается вместе с рукой. Подбирается командой /batmuzzle.
    public double  physgunHandX          = -1.5;
    public double  physgunHandY          = 24.0;
    public double  physgunHandZ          = -3.0;
    // Первое лицо: ствол относительно камеры (блоки): вправо / вниз / вперёд. Команда /batmuzzle fp.
    public double  physgunFpRight        = 0.30;
    public double  physgunFpDown         = 0.25;
    public double  physgunFpForward      = 0.60;
    // Запасная точка, если модель игрока в этом кадре не рисовалась: вбок / вперёд / вверх от ног (блоки).
    public double  physgunMuzzleSide     = 0.4;
    public double  physgunMuzzleForward  = 0.6;
    public double  physgunMuzzleHeight   = 0.0;

    // Viewmodel (как в CS): смещения рук от первого лица в блоках. 0 = позиции игры.
    // physgun* — когда в руках физган, hand* — всё остальное и пустая рука. fov 0 = дефолт игры.
    public double  physgunViewX = 0, physgunViewY = 0, physgunViewZ = 0, physgunViewFov = 0;
    public double  handViewX    = 0, handViewY    = 0, handViewZ    = 0, handViewFov    = 0;

    public String[]  quickChatCommands = new String[0];
    public int[]     quickChatKeys     = new int[0];
    // true = quickChatKeys уже в новой (SDL/InputConstants) нумерации 26.x.
    // false при загрузке старых конфигов -> разовая конвертация GLFW-кодов.
    public boolean   bindsMigrated26   = false;
    // Режим "зажать и спамить": пока клавиша слота зажата, команда повторяется.
    // Параллельный массив к quickChatCommands/quickChatKeys (по слотам).
    public boolean[] quickChatRepeat   = new boolean[0];
    // Как часто повторять команду при зажатии (в игровых тиках, 20 тиков = 1 сек).
    // Минимум зажимается в load(), чтобы не спамить каждый тик и не ловить антифлуд.
    public int       quickChatRepeatIntervalTicks = 4;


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

    /** Сброс viewmodel физгана к позициям игры. */
    public void resetPhysgunView() {
        physgunViewX = physgunViewY = physgunViewZ = physgunViewFov = 0;
    }

    /** Сброс viewmodel остальных предметов / пустой руки. */
    public void resetHandView() {
        handViewX = handViewY = handViewZ = handViewFov = 0;
    }

    public static BatClientConfig get() {
        if (INSTANCE == null) INSTANCE = load();
        return INSTANCE;
    }

    public void save() {
        write(this);
    }

    private static void write(BatClientConfig cfg) {
        try { Files.writeString(CONFIG_PATH, GSON.toJson(cfg)); }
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
                // Разовая конвертация старых GLFW-кодов биндов в нумерацию 26.x.
                if (!cfg.bindsMigrated26) {
                    for (int i = 0; i < cfg.quickChatKeys.length; i++) {
                        cfg.quickChatKeys[i] = BindCodec.fromLegacy(cfg.quickChatKeys[i]);
                    }
                    cfg.bindsMigrated26 = true;
                    write(cfg);
                }
                return cfg;
            } catch (IOException e) { e.printStackTrace(); }
        }
        BatClientConfig cfg = new BatClientConfig();
        cfg.save();
        return cfg;
    }
}
