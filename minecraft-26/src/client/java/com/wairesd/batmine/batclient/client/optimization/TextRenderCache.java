package com.wairesd.batmine.batclient.client.optimization;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.network.chat.Component;

public class TextRenderCache {

    private static final TextRenderCache INSTANCE = new TextRenderCache();
    public static TextRenderCache get() { return INSTANCE; }

    private static final int MAX_ENTRIES = 512;

    private final Int2ObjectOpenHashMap<CacheEntry> cache = new Int2ObjectOpenHashMap<>();

    private TextRenderCache() {}

    public record CacheEntry(int textHash, Component text) {}

    public Component getCached(int entityId, int textHash) {
        CacheEntry entry = cache.get(entityId);
        if (entry != null && entry.textHash() == textHash) return entry.text();
        return null;
    }

    public void put(int entityId, int textHash, Component text) {
        if (cache.size() >= MAX_ENTRIES) {
            var keys = cache.keySet().toIntArray();
            for (int i = 0; i < keys.length / 4; i++) cache.remove(keys[i]);
        }
        cache.put(entityId, new CacheEntry(textHash, text));
    }

    /**
     * Единая точка сброса — {@code RenderCaches.reset()} на входе и выходе из мира (§13).
     * Инкремимального {@code invalidate(entityId)} больше нет: вызова в него не было,
     * а освобождение места и так делает потолок {@link #MAX_ENTRIES}.
     */
    public void clear() { cache.clear(); }
}
