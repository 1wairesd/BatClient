package com.wairesd.batmine.batclient.client;

import com.wairesd.batmine.batclient.core.physgun.PhysgunWire;
import com.wairesd.batmine.batclient.core.physgun.ScrollLock;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Связь с плагином BatPhysgun. Пока игрок держит объект физганом, сервер присылает "holding";
 * в это время колесо мыши не переключает слот хотбара, а шлёт на сервер шаг +1/-1
 * (отдаление / приближение объекта). Без плагина или с выключенной опцией ничего не меняется.
 * <p>
 * Формат: ровно один байт в обе стороны. S2C: 1 = держит, 0 = отпустил. C2S: 1 = вверх, -1 = вниз.
 * Расшифровка байтов и таймаут блокировки — в {@code PhysgunWire} и {@link ScrollLock}; здесь регистрация
 * пакетов и отправка, то есть только API Minecraft этой версии.
 */
public final class PhysgunScroll {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("batmine", "physgun");

    /** Блокировка колёсика: состояние и решение — в ядре. */
    private static final ScrollLock LOCK = new ScrollLock();
    private static int capsTimer;

    /** Call after the beam option changed: the server hears about it within a tick. */
    public static void refreshCapabilities() {
        capsTimer = 0;
    }

    private PhysgunScroll() {
    }

    /** Server message: 1 byte = holding / released, longer = beam add / remove (see PhysgunBeam). */
    public record StatePayload(byte[] data) implements CustomPacketPayload {
        public static final Type<StatePayload> TYPE = new Type<>(ID);
        public static final StreamCodec<RegistryFriendlyByteBuf, StatePayload> CODEC = StreamCodec.ofMember(
                (value, buf) -> buf.writeBytes(value.data()),
                buf -> {
                    byte[] data = new byte[Math.min(buf.readableBytes(), PhysgunWire.MAX_PAYLOAD)];
                    buf.readBytes(data);
                    buf.skipBytes(buf.readableBytes());
                    return new StatePayload(data);
                });

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record NotchPayload(byte value) implements CustomPacketPayload {
        public static final Type<NotchPayload> TYPE = new Type<>(ID);
        public static final StreamCodec<RegistryFriendlyByteBuf, NotchPayload> CODEC = StreamCodec.ofMember(
                (value, buf) -> buf.writeByte(value.value()),
                buf -> new NotchPayload(buf.readByte()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public static void register() {
        // 26.3: playS2C()/playC2S() переименованы в clientboundPlay()/serverboundPlay()
        PayloadTypeRegistry.clientboundPlay().register(StatePayload.TYPE, StatePayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(NotchPayload.TYPE, NotchPayload.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(StatePayload.TYPE, (payload, context) -> {
            byte[] d = payload.data();
            switch (PhysgunWire.classify(d)) {
                case CAPS_PING -> {
                    // the plugin was (re)loaded and asks what this client supports
                    capsTimer = 0;
                }
                case HOLDING_ON -> LOCK.update(true, System.nanoTime());
                case HOLDING_OFF -> LOCK.update(false, System.nanoTime());
                case BEAM_ADD -> PhysgunBeam.add(PhysgunWire.holderId(d), PhysgunWire.targetId(d), PhysgunWire.rgb(d));
                case BEAM_REMOVE -> PhysgunBeam.remove(PhysgunWire.holderId(d));
                case IGNORE -> {
                    // незнакомый пакет: молча пропускаем, как и раньше
                }
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> LOCK.clear());
        // a proxy server switch sends a new login without a disconnect; do not keep the wheel locked
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            LOCK.clear();
            capsTimer = 0;
        });
        // tell the server whether this client draws the beam, so it can skip the particles; repeated now and then
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null || --capsTimer > 0 || !ClientPlayNetworking.canSend(NotchPayload.TYPE)) {
                return;
            }
            capsTimer = ScrollLock.CAPS_REPEAT_TICKS;
            ClientPlayNetworking.send(new NotchPayload(PhysgunWire.capability(BatClientConfig.get().physgunBeam)));
        });
        PhysgunBeam.register();
    }

    /**
     * Вызывается из миксина колеса мыши.
     *
     * @return true, если прокрутка забрана и слот хотбара менять не нужно
     */
    public static boolean onScroll(double vertical) {
        long now = System.nanoTime();
        if (!LOCK.takesScroll(now, vertical, BatClientConfig.get().physgunScrollLock)) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.screen() != null || !ClientPlayNetworking.canSend(NotchPayload.TYPE)) {
            return false;
        }
        ClientPlayNetworking.send(new NotchPayload(PhysgunWire.notch(vertical)));
        return true;
    }
}