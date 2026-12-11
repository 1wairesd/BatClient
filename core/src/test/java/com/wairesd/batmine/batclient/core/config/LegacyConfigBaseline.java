package com.wairesd.batmine.batclient.core.config;

/**
 * Дословная копия {@code BatClientConfig} до рефакторинга C2 — только то, что
 * влияет на форму {@code batclient.json} и на согласование массивов биндов.
 *
 * <p>Нужна затем, чтобы тесты сравнивали новое поведение с прежним кодом, а не с
 * моим представлением о нём. Путь к файлу и миграция GLFW-кодов в ядро не входят —
 * они остались в версионном слое.</p>
 */
final class LegacyConfigBaseline {

    private LegacyConfigBaseline() {}

    /** Поля, их порядок и значения по умолчанию — как в файле до C2. */
    static class LegacyConfig {
        public boolean hologramOcclusion     = true;
        public String  hologramOcclusionMode = "LINE";
        public boolean particleCulling       = true;
        public boolean packetDeduplication   = true;
        public boolean textRenderCache       = true;
        public boolean invisibleArmorStandSkip = true;
        public boolean physgunScrollLock     = true;
        public boolean physgunBeam           = true;
        public boolean physgunRaiseArms        = false;
        public double  physgunHandX          = -1.5;
        public double  physgunHandY          = 24.0;
        public double  physgunHandZ          = -3.0;
        public double  physgunFpRight        = 0.30;
        public double  physgunFpDown         = 0.25;
        public double  physgunFpForward      = 0.60;
        public double  physgunMuzzleSide     = 0.4;
        public double  physgunMuzzleForward  = 0.6;
        public double  physgunMuzzleHeight   = 0.0;

        public double  physgunViewX = 0, physgunViewY = 0, physgunViewZ = 0, physgunViewFov = 0;
        public double  handViewX    = 0, handViewY    = 0, handViewZ    = 0, handViewFov    = 0;

        public String[]  quickChatCommands = new String[0];
        public int[]     quickChatKeys     = new int[0];
        public boolean[] quickChatRepeat   = new boolean[0];
        public int       quickChatRepeatIntervalTicks = 4;

        public boolean discordRpcEnabled = true;
        public String  discordAppId      = "";
        public String  discordRpcDetails = "";
        public String  discordRpcState   = "BatMine";
    }

    /** Конфиг 26.x до C2: тот же набор плюс флаг миграции биндов. */
    static final class LegacyConfig26 extends LegacyConfig {
        // В прежнем файле этот ключ стоял между quickChatKeys и quickChatRepeat.
        public boolean bindsMigrated26 = false;
    }

    /** Дословный перенос прежнего {@code normalizeQuickChat()}. */
    static void normalize(LegacyConfig cfg) {
        if (cfg.quickChatCommands == null) cfg.quickChatCommands = new String[0];
        if (cfg.quickChatKeys     == null) cfg.quickChatKeys     = new int[0];
        if (cfg.quickChatRepeat   == null) cfg.quickChatRepeat   = new boolean[0];

        int len = Math.min(cfg.quickChatCommands.length, cfg.quickChatKeys.length);

        String[]  cmds = new String[len];
        int[]     keys = new int[len];
        boolean[] rep  = new boolean[len];
        System.arraycopy(cfg.quickChatCommands, 0, cmds, 0, len);
        System.arraycopy(cfg.quickChatKeys,     0, keys, 0, len);
        System.arraycopy(cfg.quickChatRepeat, 0, rep, 0, Math.min(len, cfg.quickChatRepeat.length));

        cfg.quickChatCommands = cmds;
        cfg.quickChatKeys     = keys;
        cfg.quickChatRepeat   = rep;
    }

    /** Дословный перенос прежней части {@code load()}, которая чинит значения. */
    static void legacyLoadRepair(LegacyConfig cfg) {
        if (cfg.quickChatCommands == null) cfg.quickChatCommands = new String[0];
        if (cfg.quickChatKeys     == null) cfg.quickChatKeys     = new int[0];
        if (cfg.quickChatRepeat   == null) cfg.quickChatRepeat   = new boolean[0];
        normalize(cfg);
        if (cfg.quickChatRepeatIntervalTicks < 1) cfg.quickChatRepeatIntervalTicks = 1;
    }
}
