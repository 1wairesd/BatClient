package com.wairesd.batmine.batclient.client.chat;

import com.mojang.blaze3d.platform.InputConstants;
import com.wairesd.batmine.batclient.core.chat.ChatConfigStore;
import com.wairesd.batmine.batclient.core.chat.ChatMessage;
import com.wairesd.batmine.batclient.core.chat.ChatState;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Версионная обвязка чата 26.3: синглтон, путь к конфигу, звук пинга и ник игрока.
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
        // 26.x живёт без GLFW — нумерация клавиш своя.
        super(InputConstants.KEY_LSHIFT);
        setStore(new Store());
        load();
    }

    // ── Messaging ───────────────────────────────────────────────────────────
    /** Вызывается из ChatHudMixin при новом сообщении. */
    public void onMessage(Component message) {
        if (!enabled) return;
        // Плоский текст извлекается один раз здесь — ядро в Minecraft API не ходит.
        // Тик берём у счётчика HUD в момент прихода пакета: прежняя запись
        // {@code currentTick} каждый кадр делала рендер источником данных для сообщений,
        // то есть общим изменяемым состоянием с точкой записи вне её владельца (§13/§10).
        int hudTick = Minecraft.getInstance().gui.hud.getGuiTicks();
        ChatMessage msg = new ChatMessage(message, message.getString(), hudTick);
        accept(msg, playerName(), this::playPingSound);
    }

    /** Ник локального игрока либо {@code null}, если игрока ещё нет. */
    private static String playerName() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player == null ? null : mc.player.getName().getString();
    }

    /** Воспроизводит звук пинга. */
    private void playPingSound(String soundId, float volume) {
        try {
            Minecraft mc = Minecraft.getInstance();
            Identifier id = Identifier.tryParse(soundId);
            if (id == null) return;
            // Ищем звук в реестре; если нет — создаём variable-range event
            SoundEvent event = BuiltInRegistries.SOUND_EVENT.getValue(id);
            if (event == null) {
                event = SoundEvent.createVariableRangeEvent(id);
            }
            // master(sound, volume, pitch)
            mc.getSoundManager().play(SimpleSoundInstance.forUI(event, 1.0f, volume));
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
                if (!ChatConfigStore.readInto(PATH, state)) return;
            } catch (Exception e) {
                LOGGER.error("[BatClient] Ошибка загрузки чата: {}", e.getMessage());
                return;
            }
            // Конфиг из 21.x мог храниться с GLFW-кодами клавиш — переводим в нумерацию 26.x.
            switch (state.copyModifierKey) {
                case 304 -> state.copyModifierKey = InputConstants.KEY_LSHIFT;
                case 305 -> state.copyModifierKey = InputConstants.KEY_LCONTROL;
                case 306 -> state.copyModifierKey = InputConstants.KEY_LALT;
                default -> { }
            }
        }
    }
}
