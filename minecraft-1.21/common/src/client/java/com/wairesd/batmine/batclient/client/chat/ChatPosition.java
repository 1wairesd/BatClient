package com.wairesd.batmine.batclient.client.chat;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.hud.ChatHud;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Хранит позицию и размер ванильного чата.
 *
 * offsetX/offsetY — смещение от стандартной позиции (2, screenH-40).
 * customWidth     — ширина в пикселях (0 = использовать ванильную опцию).
 * customHeight    — высота в пикселях (0 = использовать ванильную опцию).
 *
 * Управление размером реализуется через подмену значений
 * chatWidth / chatHeightFocused / chatHeightUnfocused в GameOptions.
 */
public class ChatPosition {

    private static final Logger LOGGER = LoggerFactory.getLogger("BatClient/ChatPos");
    private static final Gson   GSON   = new GsonBuilder().setPrettyPrinting().create();
    private static final Path   PATH   = FabricLoader.getInstance()
            .getConfigDir().resolve("batclient-chatpos.json");

    // ── Singleton ─────────────────────────────────────────────────────────────
    private static ChatPosition INSTANCE;
    public static ChatPosition get() {
        if (INSTANCE == null) INSTANCE = new ChatPosition();
        return INSTANCE;
    }

    // ── Persisted fields ──────────────────────────────────────────────────────
    public boolean enabled     = false; // включено ли управление чатом
    public int     offsetX     = 0;     // смещение по X
    public int     offsetY     = 0;     // смещение по Y
    public int     customWidth  = 0;    // ширина px (0 = авто)
    public int     customHeight = 0;    // высота px (0 = авто)

    // ── Runtime drag/resize state ─────────────────────────────────────────────
    public transient boolean dragging    = false;
    public transient boolean resizing    = false;
    public transient boolean resizeRight  = false;
    public transient boolean resizeBottom = false;
    public transient int     dragOffX    = 0;
    public transient int     dragOffY    = 0;
    public transient int     resizeStartW  = 0;
    public transient int     resizeStartH  = 0;
    public transient int     resizeStartMX = 0;
    public transient int     resizeStartMY = 0;

    private ChatPosition() { load(); }

    // ── API ───────────────────────────────────────────────────────────────────

    /**
     * Возвращает ширину чата в пикселях.
     * Если customWidth задан — используем его, иначе ванильная опция.
     */
    public int getWidthPx() {
        if (!enabled || customWidth <= 0) {
            MinecraftClient mc = MinecraftClient.getInstance();
            return ChatHud.getWidth(mc.options.getChatWidth().getValue());
        }
        return customWidth;
    }

    /**
     * Возвращает высоту чата в пикселях (focused).
     */
    public int getHeightPx() {
        if (!enabled || customHeight <= 0) {
            MinecraftClient mc = MinecraftClient.getInstance();
            return ChatHud.getHeight(mc.options.getChatHeightFocused().getValue());
        }
        return customHeight;
    }

    /**
     * Переводит наш customWidth в значение 0..1 для chatWidth опции.
     * MC: ChatHud.getWidth(scale) = (int)(320 * scale * 4 + 40)  примерно.
     * Обратная функция: scale = (w - 40) / (320 * 4).
     * Используем фактическое значение через binary search по ChatHud.getWidth.
     */
    public double widthToScale(int px) {
        // ChatHud.getWidth принимает double 0..1, возвращает int
        // Ищем ближайшее значение
        double best = 0;
        int bestDiff = Integer.MAX_VALUE;
        for (int i = 0; i <= 100; i++) {
            double scale = i / 100.0;
            int w = ChatHud.getWidth(scale);
            int diff = Math.abs(w - px);
            if (diff < bestDiff) { bestDiff = diff; best = scale; }
        }
        return best;
    }

    public double heightToScale(int px) {
        double best = 0;
        int bestDiff = Integer.MAX_VALUE;
        for (int i = 0; i <= 100; i++) {
            double scale = i / 100.0;
            int h = ChatHud.getHeight(scale);
            int diff = Math.abs(h - px);
            if (diff < bestDiff) { bestDiff = diff; best = scale; }
        }
        return best;
    }

    public void reset() {
        offsetX = 0; offsetY = 0;
        customWidth = 0; customHeight = 0;
        save();
    }

    // ── Persist ───────────────────────────────────────────────────────────────
    public void save() {
        try {
            SaveData d = new SaveData();
            d.enabled = enabled; d.offsetX = offsetX; d.offsetY = offsetY;
            d.customWidth = customWidth; d.customHeight = customHeight;
            Files.writeString(PATH, GSON.toJson(d));
        } catch (IOException e) {
            LOGGER.error("[BatClient] Не удалось сохранить позицию чата: {}", e.getMessage());
        }
    }

    private void load() {
        if (!Files.exists(PATH)) return;
        try {
            SaveData d = GSON.fromJson(Files.readString(PATH), SaveData.class);
            if (d == null) return;
            enabled = d.enabled; offsetX = d.offsetX; offsetY = d.offsetY;
            customWidth = d.customWidth; customHeight = d.customHeight;
        } catch (Exception e) {
            LOGGER.error("[BatClient] Ошибка загрузки позиции чата: {}", e.getMessage());
        }
    }

    private static class SaveData {
        boolean enabled;
        int offsetX, offsetY, customWidth, customHeight;
    }
}
