package com.wairesd.batmine.batclient.client.optimization;

import com.wairesd.batmine.batclient.client.chat.BatChatRenderer;

/**
 * Инвентарь кешированного состояния рендера (1.21.11) — §13.
 *
 * <p>Каждый кеш ниже переживает выход из мира, если его не трогать: строки переноса,
 * имена над стойками, хеши метаданных и лучи проверки перекрытия
 * ({@link HologramOcclusionCaches}). Смысл у них только
 * внутри одного мира, поэтому точка сброса одна — этот метод; вызывают его
 * {@code JOIN} и {@code DISCONNECT} в {@code BatclientClient}.</p>
 *
 * <p>Particle culling и Physgun-лучи в списке не значатся намеренно: первое не кеширует
 * состояние (проверено в чанке C7: миксин ничего не хранит, а {@code lineCache} и
 * {@code wholeCache} ограничены 2–3 кадрами), вторым владеют
 * {@code BeamTable} и {@code ScrollLock} из ядра, которые сбрасываются своими
 * обработчиками соединений.</p>
 */
public final class RenderCaches {

    private RenderCaches() {}

    /** Забыть всё, что посчитано по прежнему миру. */
    public static void reset() {
        TextRenderCache.get().clear();
        EntityMetadataDeduplicator.get().clear();
        HologramOcclusionCaches.reset();
        BatChatRenderer.get().reset();
    }
}
