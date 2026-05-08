package com.wairesd.batmine.batclient.client.optimization;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.ArmorStandEntity;

public class EntityMetadataDeduplicator {

    private static final EntityMetadataDeduplicator INSTANCE = new EntityMetadataDeduplicator();
    public static EntityMetadataDeduplicator get() { return INSTANCE; }

    private static final int STATIC_THRESHOLD = 100;
    private static final int DEDUP_COUNT = 5;

    private final Int2IntOpenHashMap  metaHash      = new Int2IntOpenHashMap();
    private final Int2IntOpenHashMap  repeatCount   = new Int2IntOpenHashMap();
    private final Int2LongOpenHashMap lastMoveTick  = new Int2LongOpenHashMap();

    private EntityMetadataDeduplicator() {
        metaHash.defaultReturnValue(0);
        repeatCount.defaultReturnValue(0);
        lastMoveTick.defaultReturnValue(0L);
    }

    public void onEntityMoved(int entityId) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null) return;
        lastMoveTick.put(entityId, mc.world.getTime());
        metaHash.remove(entityId);
        repeatCount.remove(entityId);
    }

    public boolean shouldSkip(int entityId, int newHash) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null) return false;

        Entity entity = mc.world.getEntityById(entityId);
        if (!(entity instanceof ArmorStandEntity stand)) return false;
        if (!stand.isInvisible()) return false;

        long currentTick = mc.world.getTime();
        long lastMove    = lastMoveTick.getOrDefault(entityId, 0L);
        if (currentTick - lastMove < STATIC_THRESHOLD) return false;

        int prevHash = metaHash.get(entityId);

        if (prevHash != newHash || prevHash == 0) {
            metaHash.put(entityId, newHash);
            repeatCount.put(entityId, 1);
            return false;
        }

        int count = repeatCount.get(entityId) + 1;
        repeatCount.put(entityId, count);
        return count > DEDUP_COUNT;
    }

    public void onEntityRemoved(int entityId) {
        metaHash.remove(entityId);
        repeatCount.remove(entityId);
        lastMoveTick.remove(entityId);
    }

    public void clear() {
        metaHash.clear();
        repeatCount.clear();
        lastMoveTick.clear();
    }
}
