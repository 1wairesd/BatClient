package com.wairesd.batmine.batclient.client.chat;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Центральный менеджер чат-системы.
 * Хранит все окна, раздаёт входящие сообщения, сохраняет конфиг.
 */
public class ChatManager {

    private static final Logger LOGGER = LoggerFactory.getLogger("BatClient/Chat");
    private static final Gson   GSON   = new GsonBuilder().setPrettyPrinting().create();
    private static final Path   PATH   = FabricLoader.getInstance()
            .getConfigDir().resolve("batclient-chat.json");

    // ── Singleton ─────────────────────────────────────────────────────────────
    private static ChatManager INSTANCE;
    public static ChatManager get() {
        if (INSTANCE == null) INSTANCE = new ChatManager();
        return INSTANCE;
    }

    // ── State ─────────────────────────────────────────────────────────────────
    /** Включена ли кастомная чат-система. Если false — работает ванильный чат. */
    public boolean enabled = false;

    // ── Настройки фич ─────────────────────────────────────────────────────────
    /** Показывать время перед сообщением [HH:mm]. */
    public boolean showTimestamps = false;
    /** Формат времени. */
    public String  timestampFormat = "HH:mm";
    /** Пинг: звук + подсветка когда упоминают. */
    public boolean pingEnabled = true;
    /** Использовать ник игрока для пинга (иначе — pingKeyword). */
    public boolean pingUsePlayerName = true;
    /** Дополнительное ключевое слово для пинга (или основное если pingUsePlayerName=false). */
    public String  pingKeyword = "";
    /** ID звука пинга. */
    public String  pingSound = "minecraft:block.note_block.pling";
    /** Громкость пинга 0..1. */
    public float   pingVolume = 1.0f;
    /** Плавное появление новых сообщений (slide + fade in). */
    public boolean smoothAppear = true;
    /** Разрешить копирование сообщения кликом. */
    public boolean copyEnabled = true;
    /** Стакать одинаковые подряд идущие сообщения (счётчик xN). */
    public boolean stackMessages = true;
    /** Клавиша-модификатор для копирования по клику (код InputConstants 26.x). -1 = без модификатора. */
    public int copyModifierKey = com.mojang.blaze3d.platform.InputConstants.KEY_LSHIFT;
    /**
     * Не показывать в "Все"/showAll вкладках сообщения, которые попали под фильтр
     * любой другой вкладки (глобально по всем окнам).
     */
    public boolean excludeFilteredFromAll = true;

    private final List<ChatWindow> windows = new ArrayList<>();

    /** Тик клиента, обновляется каждый кадр (для fade). */
    public int currentTick = 0;

    // ── Отслеживание своих отправленных сообщений (чтобы не пинговать эхо) ────
    private transient String lastSentMessage = null;
    private transient long   lastSentMs = 0;
    private static final long SELF_ECHO_WINDOW_MS = 3000;

    /** Вызывается при отправке своего сообщения/команды. */
    public void onSelfSend(String content) {
        if (content == null) return;
        lastSentMessage = content.toLowerCase();
        lastSentMs = System.currentTimeMillis();
    }

    /** Похоже ли входящее сообщение на эхо только что отправленного нами. */
    private boolean isSelfEcho(String plainLower) {
        if (lastSentMessage == null) return false;
        if (System.currentTimeMillis() - lastSentMs > SELF_ECHO_WINDOW_MS) return false;
        // Сообщение сервера обычно содержит наш текст целиком
        return plainLower.contains(lastSentMessage);
    }

    // ── Drag/resize runtime ───────────────────────────────────────────────────
    public transient ChatWindow activeWindow = null; // окно которое двигают/ресайзят
    public transient boolean dragging  = false;
    public transient boolean resizing  = false;
    public transient boolean resizeRight  = false;
    public transient boolean resizeTop     = false;  // тянем верхний край (увеличивает высоту вверх)
    public transient int dragOffX, dragOffY;
    public transient int startX, startY, startW, startH, startMX, startMY;

    private ChatManager() { load(); }

    // ── Windows ───────────────────────────────────────────────────────────────
    public List<ChatWindow> getWindows() { return windows; }

    public ChatWindow addWindow(String name, int x, int y, int w, int h) {
        ChatWindow win = new ChatWindow(name, x, y, w, h);
        windows.add(win);
        save();
        return win;
    }

    public void removeWindow(ChatWindow win) {
        windows.remove(win);
        save();
    }

    // ── Messaging ───────────────────────────────────────────────────────────
    /** Вызывается из ChatHudMixin при новом сообщении. */
    public void onMessage(Component message) {
        if (!enabled) return;
        ChatMessage msg = new ChatMessage(message, currentTick);

        // Пинг: проверяем упоминание (но не на эхо нашего собственного сообщения)
        if (pingEnabled) {
            String plain = msg.plain().toLowerCase();

            if (isSelfEcho(plain)) {
                // Это отголосок нашего только что отправленного сообщения — не пингуем
            } else {
                boolean hit = false;

                if (pingUsePlayerName) {
                    net.minecraft.client.Minecraft mc =
                        net.minecraft.client.Minecraft.getInstance();
                    if (mc.player != null) {
                        String name = mc.player.getName().getString().toLowerCase();
                        if (!name.isBlank() && plain.contains(name)) hit = true;
                    }
                }
                if (!hit && pingKeyword != null && !pingKeyword.isBlank()
                        && plain.contains(pingKeyword.toLowerCase())) {
                    hit = true;
                }

                if (hit) {
                    msg.pinged = true;
                    playPingSound();
                }
            }
        }

        // Глобально определяем: попало ли сообщение под фильтр какой-либо
        // фильтрованной (не showAll) вкладки во ВСЕХ окнах.
        boolean matchedByFilter = false;
        if (excludeFilteredFromAll) {
            String plain = msg.plain();
            outer:
            for (ChatWindow win : windows) {
                for (ChatTab t : win.tabs) {
                    if (!t.showAll && t.matches(plain)) {
                        matchedByFilter = true;
                        break outer;
                    }
                }
            }
        }

        for (ChatWindow win : windows) {
            win.distribute(msg, matchedByFilter);
        }
    }

    /** Воспроизводит звук пинга. */
    private void playPingSound() {
        try {
            net.minecraft.client.Minecraft mc =
                net.minecraft.client.Minecraft.getInstance();
            net.minecraft.resources.Identifier id =
                net.minecraft.resources.Identifier.tryParse(pingSound);
            if (id == null) return;
            // Ищем звук в реестре; если нет — создаём variable-range event
            net.minecraft.sounds.SoundEvent event =
                net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.getValue(id);
            if (event == null) {
                event = net.minecraft.sounds.SoundEvent.createVariableRangeEvent(id);
            }
            // master(sound, volume, pitch)
            mc.getSoundManager().play(
                net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(event, 1.0f, pingVolume));
        } catch (Exception e) {
            LOGGER.warn("[BatClient] Не удалось проиграть звук пинга: {}", e.getMessage());
        }
    }

    /**
     * Сброс прокрутки всех вкладок к низу (свежие сообщения).
     * Вызывается при закрытии чат-экрана — как ванильный ChatHud.resetScroll().
     */
    public void resetScroll() {
        for (ChatWindow win : windows) {
            for (ChatTab t : win.tabs) t.scroll = 0;
        }
    }

    /** Очистить все сообщения (при /clear или reset). */
    public void clearAll() {
        for (ChatWindow win : windows) {
            for (ChatTab t : win.tabs) t.clear();
        }
    }

    // ── Defaults ────────────────────────────────────────────────────────────
    /**
     * Создаёт дефолтное окно если список пуст.
     * Одно окно "Основной" с вкладками Все/Личные.
     */
    public void ensureDefaults() {
        if (!windows.isEmpty()) return;
        // y = расстояние от НИЗА экрана до нижнего края чата (как ванила ~40px)
        ChatWindow win = new ChatWindow("Основной", 4, 40, 320, 90);
        win.addTab("Все", true);
        windows.add(win);
        save();
    }

    // ── Persist ───────────────────────────────────────────────────────────────
    public void save() {
        try {
            SaveData d = new SaveData();
            d.enabled = enabled;
            d.windows = windows;
            d.showTimestamps    = showTimestamps;
            d.timestampFormat   = timestampFormat;
            d.pingEnabled       = pingEnabled;
            d.pingUsePlayerName = pingUsePlayerName;
            d.pingKeyword       = pingKeyword;
            d.pingSound         = pingSound;
            d.pingVolume        = pingVolume;
            d.smoothAppear      = smoothAppear;
            d.copyEnabled       = copyEnabled;
            d.stackMessages     = stackMessages;
            d.copyModifierKey   = copyModifierKey;
            d.excludeFilteredFromAll = excludeFilteredFromAll;
            Files.writeString(PATH, GSON.toJson(d));
        } catch (IOException e) {
            LOGGER.error("[BatClient] Не удалось сохранить чат: {}", e.getMessage());
        }
    }

    private void load() {
        if (!Files.exists(PATH)) return;
        try {
            SaveData d = GSON.fromJson(Files.readString(PATH), SaveData.class);
            if (d == null) return;
            enabled = d.enabled;
            showTimestamps    = d.showTimestamps;
            if (d.timestampFormat != null) timestampFormat = d.timestampFormat;
            pingEnabled       = d.pingEnabled;
            pingUsePlayerName = d.pingUsePlayerName;
            if (d.pingKeyword != null) pingKeyword = d.pingKeyword;
            if (d.pingSound   != null) pingSound   = d.pingSound;
            if (d.pingVolume  > 0)     pingVolume  = d.pingVolume;
            smoothAppear      = d.smoothAppear;
            copyEnabled       = d.copyEnabled;
            stackMessages     = d.stackMessages;
            if (d.copyModifierKey != 0) copyModifierKey = d.copyModifierKey;
            // Старый конфиг мог хранить GLFW-код LSHIFT=304 — переводим в код 26.x (225).
            if (copyModifierKey == 304) copyModifierKey = com.mojang.blaze3d.platform.InputConstants.KEY_LSHIFT;
            if (copyModifierKey == 306) copyModifierKey = com.mojang.blaze3d.platform.InputConstants.KEY_LALT;
            if (copyModifierKey == 305) copyModifierKey = com.mojang.blaze3d.platform.InputConstants.KEY_LCONTROL;
            excludeFilteredFromAll = d.excludeFilteredFromAll;
            windows.clear();
            if (d.windows != null) {
                for (ChatWindow w : d.windows) {
                    w.initRuntime();
                    windows.add(w);
                }
            }
        } catch (Exception e) {
            LOGGER.error("[BatClient] Ошибка загрузки чата: {}", e.getMessage());
        }
    }

    private static class SaveData {
        boolean enabled;
        List<ChatWindow> windows;
        boolean showTimestamps;
        String  timestampFormat;
        boolean pingEnabled = true;
        boolean pingUsePlayerName = true;
        String  pingKeyword;
        String  pingSound;
        float   pingVolume = 1.0f;
        boolean smoothAppear = true;
        boolean copyEnabled = true;
        boolean stackMessages = true;
        int     copyModifierKey = com.mojang.blaze3d.platform.InputConstants.KEY_LSHIFT;
        boolean excludeFilteredFromAll = true;
    }
}
