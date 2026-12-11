package com.wairesd.batmine.batclient.client.discord;

import com.wairesd.batmine.batclient.client.BatClientConfig;
import com.wairesd.batmine.batclient.core.discord.DiscordPresence;
import com.wairesd.batmine.batclient.core.discord.DiscordRpcClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

/**
 * Мост между версией Minecraft и платформо-независимым {@link DiscordRpcClient}.
 *
 * <p>Единственная ответственность — снять состояние игры в immutable-снимок. Протокол,
 * транспорт, переподключение и сборка payload живут в ядре и не дублируются между
 * сборками 1.21 и 26.
 *
 * <p>Обращение к {@link Minecraft} допускается только из клиентского треда: снимок
 * формируется в {@link #update()}, а фоновый поток планирует отправку по уже
 * записанному значению.
 */
public final class DiscordRPCManager {

    private static DiscordRPCManager INSTANCE;

    private final DiscordRpcClient client;

    private DiscordRPCManager() {
        this.client = new DiscordRpcClient(new DiscordRpcClient.Settings() {
            @Override
            public boolean enabled() {
                return BatClientConfig.get().discordRpcEnabled;
            }

            @Override
            public String appId() {
                return BatClientConfig.get().discordAppId;
            }
        });
    }

    public static DiscordRPCManager get() {
        if (INSTANCE == null) INSTANCE = new DiscordRPCManager();
        return INSTANCE;
    }

    public void start() { client.start(); }

    public void stop() { client.stop(); }

    public boolean isConnected() { return client.isConnected(); }

    /** Публикует текущее состояние игры. Только из клиентского треда. */
    public void update() {
        client.publish(snapshot());
    }

    private static DiscordPresence.Snapshot snapshot() {
        BatClientConfig cfg = BatClientConfig.get();
        Minecraft mc = Minecraft.getInstance();

        boolean inGame = mc != null && mc.level != null;
        String address = null;
        if (inGame) {
            ServerData server = mc.getCurrentServer();
            address = server != null ? server.ip : null;
        }
        return new DiscordPresence.Snapshot(inGame, address, cfg.discordRpcState, cfg.discordRpcDetails);
    }
}
