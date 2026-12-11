package com.wairesd.batmine.batclient.client.chat;

import com.wairesd.batmine.batclient.core.chat.ChatConfigStore;
import com.wairesd.batmine.batclient.core.chat.ChatMessage;
import com.wairesd.batmine.batclient.core.chat.ChatState;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.registry.Registries;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Версионная обвязка чата 1.21.11: синглтон, путь к конфигу, звук пинга и ник игрока.
 *
 * <p>Всё состояние и вся логика (окна, вкладки, фильтры, упоминания, drag/resize,
 * форма JSON) живут в {@link ChatState} и {@code core.chat}; здесь только то, что
 * требует Minecraft API.</p>
 */
public final class ChatManager extends ChatState {

    private static final Logger LOGGER = LoggerFactory.getLogger("BatClient/Chat");
    private static final Path   PATH   = FabricLoader.getInstance()
            .getConfigDir().resolve("batclient-chat.json");

    // ── Singleton ─────────────────────────────────────────────────────────────
    private static ChatManager INSTANCE;
    public static ChatManager get() {
        if (INSTANCE == null) INSTANCE = new ChatManager();
        return INSTANCE;
    }

    private ChatManager() {
        // 1.21 читает модификатор через GLFW — там своя нумерация клавиш.
        super(GLFW.GLFW_KEY_LEFT_SHIFT);
        setStore(new Store());
        load();
    }

    // ── Messaging ───────────────────────────────────────────────────────────
    /** Вызывается из ChatHudMixin при новом сообщении. */
    public void onMessage(Text message) {
        if (!enabled) return;
        // Плоский текст извлекается один раз здесь — ядро в Minecraft API не ходит.
        // Тик берём у счётчика HUD в момент прихода пакета: прежняя запись
        // {@code currentTick} каждый кадр делала рендер источником данных для сообщений,
        // то есть общим изменяемым состоянием с точкой записи вне её владельца (§13/§10).
        int hudTick = MinecraftClient.getInstance().inGameHud.getTicks();
        ChatMessage msg = new ChatMessage(message, message.getString(), hudTick);
        accept(msg, playerName(), this::playPingSound);
    }

    /** Ник локального игрока либо {@code null}, если игрока ещё нет. */
    private static String playerName() {
        MinecraftClient mc = MinecraftClient.getInstance();
        return mc.player == null ? null : mc.player.getName().getString();
    }

    /** Воспроизводит звук пинга. */
    private void playPingSound(String soundId, float volume) {
        try {
            MinecraftClient mc = MinecraftClient.getInstance();
            Identifier id = Identifier.tryParse(soundId);
            if (id == null) return;
            // Ищем звук в реестре; если нет — создаём variable-range event
            SoundEvent event = Registries.SOUND_EVENT.get(id);
            if (event == null) {
                event = SoundEvent.of(id);
            }
            // master(sound, volume, pitch)
            mc.getSoundManager().play(PositionedSoundInstance.master(event, 1.0f, volume));
        } catch (Exception e) {
            LOGGER.warn("[BatClient] Не удалось проиграть звук пинга: {}", e.getMessage());
        }
    }

    /**
     * Хранение: где лежит файл, как писать атомарно и как протоколировать сбои —
     * решение версионного слоя, ядро об этом ничего не знает.
     */
    private static final class Store implements ChatState.Store {

        @Override
        public void write(ChatState state) {
            try {
                ChatConfigStore.write(PATH, state);
            } catch (Exception e) {
                LOGGER.error("[BatClient] Не удалось сохранить чат: {}", e.getMessage());
            }
        }

        @Override
        public void read(ChatState state) {
            try {
                ChatConfigStore.readInto(PATH, state);
            } catch (Exception e) {
                LOGGER.error("[BatClient] Ошибка загрузки чата: {}", e.getMessage());
            }
        }
    }
}
