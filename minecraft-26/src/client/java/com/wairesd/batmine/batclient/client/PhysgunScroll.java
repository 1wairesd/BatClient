package com.wairesd.batmine.batclient.client;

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
 */
public final class PhysgunScroll {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("batmine", "physgun");

    private static volatile boolean holding;
    /** The server repeats "holding" every 2 s; without a repeat for 5 s (plugin unloaded) the lock goes away. */
    private static volatile long holdingSeen;
    private static final long HOLDING_TIMEOUT_NANOS = 5_000_000_000L;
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
                    byte[] data = new byte[Math.min(buf.readableBytes(), 64)];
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
            if (d.length == 1 && d[0] == 4) {
                // the plugin was (re)loaded and asks what this client supports
                capsTimer = 0;
            } else if (d.length == 1) {
                holding = d[0] == 1;
                holdingSeen = System.nanoTime();
            } else if (d.length == 12 && d[0] == 2) {
                java.nio.ByteBuffer b = java.nio.ByteBuffer.wrap(d, 1, 11);
                int holderId = b.getInt();
                int targetId = b.getInt();
                PhysgunBeam.add(holderId, targetId, ((b.get() & 255) << 16) | ((b.get() & 255) << 8) | (b.get() & 255));
            } else if (d.length == 5 && d[0] == 3) {
                PhysgunBeam.remove(java.nio.ByteBuffer.wrap(d, 1, 4).getInt());
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> holding = false);
        // a proxy server switch sends a new login without a disconnect; do not keep the wheel locked
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            holding = false;
            capsTimer = 0;
        });
        // tell the server whether this client draws the beam, so it can skip the particles; repeated now and then
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null || --capsTimer > 0 || !ClientPlayNetworking.canSend(NotchPayload.TYPE)) {
                return;
            }
            capsTimer = 600;
            ClientPlayNetworking.send(new NotchPayload((byte) (BatClientConfig.get().physgunBeam ? 10 : 11)));
        });
        PhysgunBeam.register();
    }

    /**
     * Вызывается из миксина колеса мыши.
     *
     * @return true, если прокрутка забрана и слот хотбара менять не нужно
     */
    public static boolean onScroll(double vertical) {
        if (holding && System.nanoTime() - holdingSeen > HOLDING_TIMEOUT_NANOS) {
            holding = false;
        }
        if (!holding || vertical == 0 || !BatClientConfig.get().physgunScrollLock) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.screen() != null || !ClientPlayNetworking.canSend(NotchPayload.TYPE)) {
            return false;
        }
        ClientPlayNetworking.send(new NotchPayload((byte) (vertical > 0 ? 1 : -1)));
        return true;
    }
}