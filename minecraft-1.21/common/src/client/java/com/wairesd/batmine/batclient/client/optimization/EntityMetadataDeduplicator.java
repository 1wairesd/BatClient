package com.wairesd.batmine.batclient.client.optimization;

import com.wairesd.batmine.batclient.core.optimization.EntityDedupPolicy;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.ArmorStandEntity;

/**
 * Хранение состояния дедупликации (1.21.11). Границы правила — в ядре,
 * {@link EntityDedupPolicy}; здесь только fastutil-карты и обращения к миру: карты
 * не могут войти в ядро, а своё хеширование ради трёх int-полей означало бы
 * усложнить горячий участок без измеримой пользы (§13).
 */
public class EntityMetadataDeduplicator {

    private static final EntityMetadataDeduplicator INSTANCE = new EntityMetadataDeduplicator();
    public static EntityMetadataDeduplicator get() { return INSTANCE; }

    private final Int2IntOpenHashMap  metaHash      = new Int2IntOpenHashMap();
    private final Int2IntOpenHashMap  repeatCount   = new Int2IntOpenHashMap();
    private final Int2LongOpenHashMap lastMoveTick  = new Int2LongOpenHashMap();

    private EntityMetadataDeduplicator() {
        metaHash.defaultReturnValue(EntityDedupPolicy.NO_HASH);
        repeatCount.defaultReturnValue(0);
        lastMoveTick.defaultReturnValue(0L);
    }

    public void onEntityMoved(int entityId) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null) return;
        lastMoveTick.put(entityId, mc.world.getTime());
        metaHash.remove(entityId);
        repeatCount.remove(entityId);
        enforceCapacity();
    }

    public boolean shouldSkip(int entityId, int newHash) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null) return false;

        Entity entity = mc.world.getEntityById(entityId);
        if (!(entity instanceof ArmorStandEntity stand)) return false;
        if (!stand.isInvisible()) return false;

        long currentTick = mc.world.getTime();
        long lastMove    = lastMoveTick.getOrDefault(entityId, 0L);
        if (!EntityDedupPolicy.standsStill(currentTick, lastMove)) return false;

        int prevHash = metaHash.get(entityId);

        if (EntityDedupPolicy.hashChanged(prevHash, newHash)) {
            metaHash.put(entityId, newHash);
            repeatCount.put(entityId, 1);
            enforceCapacity();
            return false;
        }

        int count = repeatCount.get(entityId) + 1;
        repeatCount.put(entityId, count);
        return EntityDedupPolicy.repeatedBeyondLimit(count);
    }

    /**
     * Клиентские id переиспользуются, а выхода сущности из вида мы не отслеживаем,
     * поэтому записи о прежних сущностях копились бы до конца сессии. Потолок
     * превращает неограниченный рост в самоочищение: промах лишь отменяет дедупликацию
     * на один пакет, обработчик получает корректные метаданные (§13).
     */
    private void enforceCapacity() {
        if (EntityDedupPolicy.overCapacity(lastMoveTick.size())
                || EntityDedupPolicy.overCapacity(metaHash.size())) {
            clear();
        }
    }

    public void clear() {
        metaHash.clear();
        repeatCount.clear();
        lastMoveTick.clear();
    }
}
