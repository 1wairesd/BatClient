package com.wairesd.batmine.batclient.core.optimization;

/**
 * Правило дедупликации пакетов метаданных (§13) — только решения, без Minecraft.
 *
 * <p>Прежний {@code EntityMetadataDeduplicator} целиком (карты + границы + константы)
 * был скопирован в обе сборки слово в слово: 72 строки дубля на каждую правку порога.
 * Хранение осталось версионным — быстрые int-карты из fastutil не могут войти в ядро
 * ({@code CoreDependencyTest}), а писать свой open-addressing ради трёх карт значило бы
 * усложнить горячий участок кода без измеримой пользы. Сюда переехало ровно то, что
 * можно проверить без игры: границы «стоит на месте», «хеш изменился», «повторов слишком
 * много» и потолок отслеживаемой памяти.</p>
 */
public final class EntityDedupPolicy {

    private EntityDedupPolicy() {}

    /** Сколько тиков сущность должна стоять неподвижно, чтобы её метаданные начали стакаться. */
    public static final int STATIC_THRESHOLD_TICKS = 100;
    /** Сколько одинаковых пакетов подряд ещё принимаем, прежде чем начать отбрасывать. */
    public static final int DEDUP_COUNT = 5;
    /**
     * Потолок отслеживаемых сущностей на каждую карту. Клиентские id переиспользуются,
     * поэтому записи о вышедших из вида сущностях остаются живыми до сброса; потолок
     * превращает неограниченный рост в самоочищение кеша (промах = просто не dedup’им).
     */
    public static final int MAX_TRACKED_ENTITIES = 4096;

    /** Хеш {@code 0} зарезервирован как «записи нет»: адаптер не передаёт такой хеш в правило. */
    public static final int NO_HASH = 0;

    /** Стоит ли сущность достаточно долго, чтобы её метаданные можно было стакать. */
    public static boolean standsStill(long nowTick, long lastMoveTick) {
        return nowTick - lastMoveTick >= STATIC_THRESHOLD_TICKS;
    }

    /** Первое ли это содержимое (или содержимое изменилось) — тогда пакет пропускаем к обработчику. */
    public static boolean hashChanged(int storedHash, int newHash) {
        return storedHash != newHash || storedHash == NO_HASH;
    }

    /** Превышен ли лимит повторов; {@code repeatCount} — уже увеличенный счётчик. */
    public static boolean repeatedBeyondLimit(int repeatCount) {
        return repeatCount > DEDUP_COUNT;
    }

    /** Переполнена ли таблица — сигнал сбросить её целиком. */
    public static boolean overCapacity(int tracked) {
        return tracked > MAX_TRACKED_ENTITIES;
    }
}
