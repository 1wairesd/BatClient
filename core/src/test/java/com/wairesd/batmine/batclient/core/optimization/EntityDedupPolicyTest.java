package com.wairesd.batmine.batclient.core.optimization;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Границы правила дедупликации метаданных и его эквивалентность прежнему коду (§13/§14).
 *
 * <p>Эталон — {@link LegacyDedup}: дословный перенос {@code EntityMetadataDeduplicator}
 * из HEAD, где вместо Minecraft-карт и мира — {@code HashMap} и подставные тики. Новый
 * вариант ({@link PolicyDedup}) повторяет форму будущего версионного адаптера: те же карты,
 * но границы берутся из {@link EntityDedupPolicy}. На детерминированном потоке событий
 * решения обязаны совпадать целиком, включая момент «начали отбрасывать».</p>
 */
class EntityDedupPolicyTest {

    @Test
    void staticThresholdIsInclusive() {
        assertFalse(EntityDedupPolicy.standsStill(99, 0), "на 99-м тике ещё дёргаем обработчик");
        assertTrue(EntityDedupPolicy.standsStill(100, 0), "100 тиков — порог включительно");
        assertTrue(EntityDedupPolicy.standsStill(101, 0));
    }

    @Test
    void absentOrChangedHashAlwaysPasses() {
        assertTrue(EntityDedupPolicy.hashChanged(EntityDedupPolicy.NO_HASH, 7),
                "первое содержимое проходим всегда, даже если новый хеш совпал с «пустым»");
        assertFalse(EntityDedupPolicy.hashChanged(7, 7));
        assertTrue(EntityDedupPolicy.hashChanged(7, 8));
    }

    @Test
    void fiveIdenticalPacketsStillPassAndSixthIsDropped() {
        // Счётчик адаптер увеличивает до проверки: 5 одинаковых пропускаем, с 6-го — нет.
        assertFalse(EntityDedupPolicy.repeatedBeyondLimit(1));
        assertFalse(EntityDedupPolicy.repeatedBeyondLimit(EntityDedupPolicy.DEDUP_COUNT));
        assertTrue(EntityDedupPolicy.repeatedBeyondLimit(EntityDedupPolicy.DEDUP_COUNT + 1));
    }

    @Test
    void capacityGuardFiresOnlyPastTheLimit() {
        assertFalse(EntityDedupPolicy.overCapacity(EntityDedupPolicy.MAX_TRACKED_ENTITIES));
        assertTrue(EntityDedupPolicy.overCapacity(EntityDedupPolicy.MAX_TRACKED_ENTITIES + 1));
    }

    @Test
    void decisionsMatchLegacyCodeOnStructuredStream() {
        LegacyDedup legacy = new LegacyDedup();
        PolicyDedup policy = new PolicyDedup();
        Random random = new Random(20261210L);

        // Раунды повторяют жизнь голограммы: сущность стоит, сервер сыплет одинаковыми
        // пакетами метаданных, изредка её сдвигают. Порядок событий одинаков в обеих
        // реализациях, поэтому сравниваем не только финальное состояние, а каждый ответ.
        for (int round = 0; round < 3_000; round++) {
            int id = random.nextInt(6);
            int hash = 11 + random.nextInt(3);

            for (int tick = 1 + random.nextInt(220); tick > 0; tick--) {
                legacy.gameTime++;
                policy.gameTime++;
            }
            for (int burst = 1 + random.nextInt(10); burst > 0; burst--) {
                assertEquals(legacy.shouldSkip(id, hash), policy.shouldSkip(id, hash),
                        "раунд " + round + " id=" + id + " hash=" + hash);
            }
            if (random.nextInt(3) == 0) {
                legacy.onEntityMoved(id);
                policy.onEntityMoved(id);
            }
            for (int burst = 1 + random.nextInt(4); burst > 0; burst--) {
                assertEquals(legacy.shouldSkip(id, hash), policy.shouldSkip(id, hash),
                        "раунд " + round + " после движения id=" + id);
            }
        }

        // Поток обязан был дойти и до отбрасывания, иначе сравнение ничего не доказывает.
        assertTrue(policy.dropped > 0, "тест не дошёл до отбрасывания пакетов");
        assertTrue(policy.passedAfterMove > 0, "тест не дошёл до сброса записи при движении");
    }

    @Test
    void firstPacketOfStillEntityPassesAndIsRemembered() {
        PolicyDedup policy = new PolicyDedup();
        policy.gameTime = EntityDedupPolicy.STATIC_THRESHOLD_TICKS;

        assertFalse(policy.shouldSkip(1, 42), "первый пакет известного хеша проходит");
        assertEquals(1, policy.trackedSize(), "прошедший пакет запоминаем");
    }

    // ── Дословный прежний код (HEAD) на подставных картах ─────────────────────

    private static final class LegacyDedup {

        private static final int STATIC_THRESHOLD = 100;
        private static final int DEDUP_COUNT = 5;

        final Map<Integer, Integer> metaHash = new HashMap<>();
        final Map<Integer, Integer> repeatCount = new HashMap<>();
        final Map<Integer, Long> lastMoveTick = new HashMap<>();
        final Set<Integer> invisibleStands = new HashSet<>(Set.of(0, 1, 2, 3, 4, 5));
        long gameTime;

        void onEntityMoved(int entityId) {
            lastMoveTick.put(entityId, gameTime);
            metaHash.remove(entityId);
            repeatCount.remove(entityId);
        }

        boolean shouldSkip(int entityId, int newHash) {
            if (!invisibleStands.contains(entityId)) return false;

            long currentTick = gameTime;
            long lastMove = lastMoveTick.getOrDefault(entityId, 0L);
            if (currentTick - lastMove < STATIC_THRESHOLD) return false;

            int prevHash = metaHash.getOrDefault(entityId, 0);

            if (prevHash != newHash || prevHash == 0) {
                metaHash.put(entityId, newHash);
                repeatCount.put(entityId, 1);
                return false;
            }

            int count = repeatCount.getOrDefault(entityId, 0) + 1;
            repeatCount.put(entityId, count);
            return count > DEDUP_COUNT;
        }
    }

    // ── Форма будущего адаптера: те же карты, решения из ядра ────────────────

    private static final class PolicyDedup {

        final Map<Integer, Integer> metaHash = new HashMap<>();
        final Map<Integer, Integer> repeatCount = new HashMap<>();
        final Map<Integer, Long> lastMoveTick = new HashMap<>();
        final Set<Integer> invisibleStands = new HashSet<>(Set.of(0, 1, 2, 3, 4, 5));
        long gameTime;
        int dropped;
        int passedAfterMove;

        void onEntityMoved(int entityId) {
            lastMoveTick.put(entityId, gameTime);
            metaHash.remove(entityId);
            repeatCount.remove(entityId);
            passedAfterMove++;
        }

        boolean shouldSkip(int entityId, int newHash) {
            if (!invisibleStands.contains(entityId)) return false;

            long lastMove = lastMoveTick.getOrDefault(entityId, 0L);
            if (!EntityDedupPolicy.standsStill(gameTime, lastMove)) return false;

            int prevHash = metaHash.getOrDefault(entityId, EntityDedupPolicy.NO_HASH);

            if (EntityDedupPolicy.hashChanged(prevHash, newHash)) {
                metaHash.put(entityId, newHash);
                repeatCount.put(entityId, 1);
                return false;
            }

            int count = repeatCount.getOrDefault(entityId, 0) + 1;
            repeatCount.put(entityId, count);
            boolean skip = EntityDedupPolicy.repeatedBeyondLimit(count);
            if (skip) dropped++;
            return skip;
        }

        int trackedSize() {
            return metaHash.size();
        }
    }
}
