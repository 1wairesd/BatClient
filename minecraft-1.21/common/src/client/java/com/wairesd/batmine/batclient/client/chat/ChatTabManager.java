package com.wairesd.batmine.batclient.client.chat;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.text.Text;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Singleton — управляет всеми чат-вкладками.
 * Хранит список вкладок, фильтрует входящие сообщения, сохраняет/загружает конфиг.
 */
public class ChatTabManager {

    private static final Logger LOGGER = LoggerFactory.getLogger("BatClient/ChatTabs");
    private static final Gson   GSON   = new GsonBuilder().setPrettyPrinting().create();
    private static final Path   PATH   = FabricLoader.getInstance()
            .getConfigDir().resolve("batclient-chattabs.json");

    // ── Singleton ─────────────────────────────────────────────────────────────
    private static ChatTabManager INSTANCE;
    public  static ChatTabManager get() {
        if (INSTANCE == null) INSTANCE = new ChatTabManager();
        return INSTANCE;
    }

    // ── State ─────────────────────────────────────────────────────────────────
    private final List<ChatTab> tabs = new ArrayList<>();
    private int activeIndex = 0;

    /** Режим отображения: false = вкладки над чатом (Б), true = плавающие окна (А) */
    public boolean floatingMode = false;

    /** Включена ли система чат-вкладок вообще */
    public boolean enabled = false;

    private ChatTabManager() {
        load();
    }

    // ── Public API ────────────────────────────────────────────────────────────

    public List<ChatTab> getTabs() { return tabs; }

    public ChatTab getActive() {
        if (tabs.isEmpty()) return null;
        return tabs.get(Math.min(activeIndex, tabs.size() - 1));
    }

    public int getActiveIndex() { return activeIndex; }

    public void setActive(int idx) {
        if (idx < 0 || idx >= tabs.size()) return;
        ChatTab prev = getActive();
        if (prev != null) prev.active = false;
        activeIndex = idx;
        ChatTab next = tabs.get(idx);
        next.active = true;
        next.markRead();
    }

    /** Вызывается из Mixin при получении нового сообщения. */
    public void onMessage(Text message) {
        if (!enabled || tabs.isEmpty()) return;
        String plain = message.getString();
        boolean matched = false;
        for (ChatTab tab : tabs) {
            if (tab.matches(plain)) {
                tab.addMessage(message);
                matched = true;
            }
        }
        // Если не подошло ни под одну — кладём в «Все» (первая showAll вкладка)
        if (!matched) {
            tabs.stream().filter(t -> t.showAll).findFirst()
                .ifPresent(t -> t.addMessage(message));
        }
    }

    // ── Tab CRUD ──────────────────────────────────────────────────────────────

    public ChatTab addTab(String name, boolean showAll) {
        ChatTab tab = new ChatTab(name, showAll);
        tabs.add(tab);
        if (tabs.size() == 1) setActive(0);
        save();
        return tab;
    }

    public void removeTab(ChatTab tab) {
        int idx = tabs.indexOf(tab);
        if (idx < 0) return;
        tabs.remove(idx);
        if (activeIndex >= tabs.size()) activeIndex = Math.max(0, tabs.size() - 1);
        if (!tabs.isEmpty()) setActive(activeIndex);
        save();
    }

    public void moveTab(int fromIdx, int toIdx) {
        if (fromIdx < 0 || fromIdx >= tabs.size()) return;
        if (toIdx   < 0 || toIdx   >= tabs.size()) return;
        ChatTab tab = tabs.remove(fromIdx);
        tabs.add(toIdx, tab);
        // Корректируем activeIndex
        if (activeIndex == fromIdx) activeIndex = toIdx;
        else if (activeIndex > fromIdx && activeIndex <= toIdx) activeIndex--;
        else if (activeIndex < fromIdx && activeIndex >= toIdx) activeIndex++;
        save();
    }

    /** Создаёт дефолтный набор вкладок если список пуст. */
    public void ensureDefaults() {
        if (!tabs.isEmpty()) return;
        addTab("Все",     true);
        addTab("Сервер",  false);
        addTab("Личные",  false);
        // Дефолтные фильтры для «Личные» — команды /msg /tell /w
        ChatTab pm = tabs.get(2);
        pm.filters.add("/msg");
        pm.filters.add("/tell");
        pm.filters.add("[PM]");
        pm.filters.add("→");
        setActive(0);
        save();
    }

    // ── Persist ───────────────────────────────────────────────────────────────

    public void save() {
        try {
            SaveData data = new SaveData();
            data.tabs         = tabs;
            data.floatingMode = floatingMode;
            data.enabled      = enabled;
            Files.writeString(PATH, GSON.toJson(data));
        } catch (IOException e) {
            LOGGER.error("[BatClient] Не удалось сохранить чат-вкладки: {}", e.getMessage());
        }
    }

    private void load() {
        if (!Files.exists(PATH)) return;
        try {
            String json = Files.readString(PATH);
            SaveData data = GSON.fromJson(json, SaveData.class);
            if (data == null) return;
            floatingMode = data.floatingMode;
            enabled      = data.enabled;
            if (data.tabs != null) {
                tabs.clear();
                for (ChatTab t : data.tabs) {
                    t.initRuntime();
                    tabs.add(t);
                }
            }
            if (!tabs.isEmpty()) setActive(0);
        } catch (Exception e) {
            LOGGER.error("[BatClient] Ошибка загрузки чат-вкладок: {}", e.getMessage());
        }
    }

    // ── Inner: save format ────────────────────────────────────────────────────
    private static class SaveData {
        List<ChatTab> tabs;
        boolean floatingMode;
        boolean enabled;
    }
}
