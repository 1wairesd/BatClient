package com.wairesd.batmine.batclient.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/**
 * Safe Join / Anti-Kick.
 *
 * Проблема пользователя: после захода сервер телепортирует игрока в невалидную
 * позицию (например Y = -20000000, глубоко в void). Там игрок:
 *   1) имеет гигантскую "скорость" -> кик "moved too quickly";
 *   2) получает урон void каждый тик -> умирает за ~5 тиков.
 *
 * Что делает клиент (в рамках возможного):
 *   - Пока заморозка активна, НЕ отправляет пакеты движения (как при открытом ESC):
 *     сервер не видит "прыжка скорости" и с меньшей вероятностью кикает за скорость.
 *   - С ПЕРВОГО тика спамит команду телепорта (/spawn и т.п.) несколько раз подряд,
 *     чтобы сервер обработал её раньше, чем накопится смертельный урон void.
 *   - Если игрок всё же умер — по желанию автоматически жмёт "Respawn".
 *
 * Важно: урон void и смерть считаются НА СЕРВЕРЕ. Клиент не может их отменить.
 * Единственный клиентский шанс — успеть телепортнуться до смерти. Если сервер
 * убивает/кикает раньше, чем принимает команду, спасти может только правка
 * playerdata со стороны администрации.
 */
public final class SafeJoinManager {

    private static final SafeJoinManager INSTANCE = new SafeJoinManager();

    /** Активна ли заморозка отправки пакетов движения прямо сейчас. */
    private boolean frozen = false;
    /** Тик клиента, на котором заморозка автоматически снимется (0 = не задано). */
    private long unfreezeAtTick = 0;

    /** Сколько раз ещё нужно отправить команду телепорта. */
    private int commandsLeft = 0;
    /** Тик клиента, на котором можно отправить следующую команду. */
    private long nextCommandTick = 0;

    private long tickCounter = 0;
    /** Тик, раньше которого повторный авто-респавн не отправляем. */
    private long nextRespawnTick = 0;

    private SafeJoinManager() {}

    public static SafeJoinManager get() {
        return INSTANCE;
    }

    /** Блокировать ли отправку пакетов движения в данный момент. Читается из миксина. */
    public boolean shouldBlockMovement() {
        return frozen;
    }

    public boolean isFrozen() {
        return frozen;
    }

    /** Включить заморозку и запустить спам командой телепорта. */
    public void freezeFor(int ticks) {
        BatClientConfig cfg = BatClientConfig.get();
        frozen = true;
        unfreezeAtTick = tickCounter + Math.max(1, ticks);
        // Запускаем серию отправок команды — с ПЕРВОГО тика (nextCommandTick = now).
        commandsLeft = Math.max(1, cfg.safeJoinCommandAttempts);
        nextCommandTick = tickCounter; // отправить немедленно на ближайшем tick()
        actionBar(Formatting.YELLOW + "SafeJoin: активно (заморозка + телепорт)");
    }

    /** Переключить заморозку вручную (хоткей/кнопка). */
    public void toggle() {
        if (frozen) {
            unfreeze();
        } else {
            BatClientConfig cfg = BatClientConfig.get();
            freezeFor(cfg.safeJoinFreezeSeconds * 20);
        }
    }

    public void unfreeze() {
        if (!frozen && commandsLeft == 0) return;
        frozen = false;
        unfreezeAtTick = 0;
        commandsLeft = 0;
        actionBar(Formatting.GREEN + "SafeJoin: остановлено");
    }

    /** Вызывается из ClientPlayConnectionEvents.JOIN. */
    public void onJoin() {
        BatClientConfig cfg = BatClientConfig.get();
        if (!cfg.safeJoinEnabled) return;
        if (!cfg.safeJoinAutoOnJoin) return;
        freezeFor(cfg.safeJoinFreezeSeconds * 20);
    }

    /** Вызывается каждый клиентский тик. */
    public void tick(MinecraftClient client) {
        tickCounter++;

        BatClientConfig cfg = BatClientConfig.get();

        // Авто-респавн: если мы застряли и уже умерли — сразу жмём Respawn.
        // Часто это ставит игрока на нормальную точку спавна и рвёт цикл смерти.
        if (cfg.safeJoinEnabled && cfg.safeJoinAutoRespawn
                && client.player != null && client.player.isDead()
                && tickCounter >= nextRespawnTick) {
            client.player.requestRespawn();
            nextRespawnTick = tickCounter + 20; // не чаще раза в секунду
            actionBar(Formatting.GOLD + "SafeJoin: авто-респавн");
        }

        if (!frozen && commandsLeft <= 0) return;

        // Спам командой телепорта, пока есть попытки.
        if (commandsLeft > 0 && client.player != null && tickCounter >= nextCommandTick) {
            String cmd = cfg.safeJoinRescueCommand;
            if (cmd != null && !cmd.isBlank()) {
                sendCommand(client, cmd.trim());
            }
            commandsLeft--;
            nextCommandTick = tickCounter + Math.max(1, cfg.safeJoinCommandInterval);
        }

        // Авто-снятие заморозки по таймеру.
        if (frozen && unfreezeAtTick != 0 && tickCounter >= unfreezeAtTick) {
            frozen = false;
            unfreezeAtTick = 0;
            actionBar(Formatting.GREEN + "SafeJoin: движение разблокировано");
        }
    }

    private void sendCommand(MinecraftClient client, String cmd) {
        if (client.player == null) return;
        if (cmd.startsWith("/")) {
            client.player.networkHandler.sendChatCommand(cmd.substring(1));
        } else {
            client.player.networkHandler.sendChatMessage(cmd);
        }
    }

    private void actionBar(String msg) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player != null) {
            mc.player.sendMessage(Text.literal(msg), true);
        }
    }
}
