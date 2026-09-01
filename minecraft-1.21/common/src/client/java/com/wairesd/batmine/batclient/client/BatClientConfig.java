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

    public String[] quickChatCommands = new String[0];
    public int[]    quickChatKeys     = new int[0];

    // Discord RPC
    public boolean discordRpcEnabled = true;
    public String  discordAppId      = "";   // Discord Application ID (оставить пустым = дефолт)
    public String  discordRpcDetails = "";   // Переопределить строку Details (пустое = авто)
    public String  discordRpcState   = "BatMine"; // Строка State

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
                if (cfg.quickChatCommands.length != cfg.quickChatKeys.length) {
                    int len = Math.min(cfg.quickChatCommands.length, cfg.quickChatKeys.length);
                    String[] cmds = new String[len];
                    int[]    keys = new int[len];
                    System.arraycopy(cfg.quickChatCommands, 0, cmds, 0, len);
                    System.arraycopy(cfg.quickChatKeys,     0, keys, 0, len);
                    cfg.quickChatCommands = cmds;
                    cfg.quickChatKeys     = keys;
                }
                return cfg;
            } catch (IOException e) { e.printStackTrace(); }
        }
        BatClientConfig cfg = new BatClientConfig();
        cfg.save();
        return cfg;
    }
}
