package com.wairesd.batmine.batclient.client;

import com.wairesd.batmine.batclient.core.physgun.BeamCurve;
import com.wairesd.batmine.batclient.core.physgun.BeamMath;
import com.wairesd.batmine.batclient.core.physgun.BeamStrip;
import com.wairesd.batmine.batclient.core.physgun.BeamTable;
import com.wairesd.batmine.batclient.core.physgun.MuzzleTransform;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.DisplayEntity;
import net.minecraft.util.Arm;
import net.minecraft.util.Identifier;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import java.util.Map;
import java.util.function.Function;

/**
 * Луч физгана, нарисованный модом. Сервер присылает только "игрок X держит сущность Y цветом C";
 * концы луча считаются здесь каждый кадр по плавным позициям сущностей, поэтому по сети ничего не ходит.
 * Луч рисуется одной лентой, всегда повёрнутой к камере, с мягкой текстурой: светлая сердцевина и свечение по краям.
 *
 * <p>1.21.11: два прохода — сердцевина до воды (пишет глубину), свечение после воды (не пишет). Отрисовка
 * немедленная, в собственный {@link VertexConsumerProvider.Immediate}: в END_MAIN общий буфер уже слит.</p>
 *
 * <p>Форма кривой, лента, реестр лучей и правила воды живут в {@code core/physgun} — здесь только то, что ядро
 * знать не может: где взять сущности, каким слоем рисовать и как отдать вершины потребителю. Рабочие массивы
 * переиспользуются ({@link BeamCurve} + один {@link BeamStrip}): вершины уходят потребителю сразу, поэтому
 * пул лент, нужный 26.3 с отложенной отрисовкой, здесь не требуется.</p>
 */
public final class PhysgunBeam {
    private static final Identifier TEXTURE = Identifier.of("batclient", "textures/misc/physgun_beam.png");
    private static final Identifier STREAKS = Identifier.of("minecraft", "textures/entity/beacon_beam.png");
    private static final Vec3d UP = new Vec3d(0, 1, 0);

    /**
     * Слой луча: прозрачный слой сущностей, который пишет глубину (у слоя маяка запись глубины выключена, и облака,
     * рисуемые позже, перекрывали бы луч). Используем RenderLayers.entityTranslucent из API 1.21.11.
     */
    public static volatile Function<Identifier, RenderLayer> layers = id -> RenderLayers.entityTranslucent(id);

    /**
     * Слой свечения: прозрачный, БЕЗ записи глубины (слой луча маяка). Иначе полупрозрачные края свечения
     * записали бы глубину, и вода, которая рисуется позже, пропадала бы полосой вокруг луча.
     * В 1.21.11 метод переехал в RenderLayers.beaconBeam, модуль 1.21.11 подменяет и эту функцию.
     */
    public static volatile Function<Identifier, RenderLayer> glowLayers = id -> RenderLayers.beaconBeam(id, true);

    /** Кто держит что и где у него дуло: состояние принадлежит ядру (см. {@link BeamTable}). */
    private static final BeamTable TABLE = new BeamTable();
    /** Кривая текущего луча и одна лента: слои одного луча считаются по очереди, буферы переиспользуются. */
    private static final BeamCurve CURVE = new BeamCurve();
    private static final BeamStrip STRIP = new BeamStrip();
    private static final BlockPos.Mutable BP = new BlockPos.Mutable();

    /** Own buffer: at END_MAIN the shared one has already been flushed for this frame. */
    private static VertexConsumerProvider.Immediate buffer;
    private static BufferAllocator allocator;

    private PhysgunBeam() {
    }

    public static void register() {
        // BEFORE_TRANSLUCENT, like vanilla entities: the beam writes depth, so water behind it is not drawn over it,
        // while water in front tints it (a beam under the surface stays visible from outside the water)
        WorldRenderEvents.BEFORE_TRANSLUCENT.register(ctx -> render(ctx, true));
        // the soft glow does not write depth, so it is drawn after the water (and is hidden only by what is
        // really in front of it, including the water surface when the beam is under water)
        WorldRenderEvents.END_MAIN.register(ctx -> render(ctx, false));
        PhysgunMuzzleCommand.register();
        PhysgunViewCommand.register();
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> clearAll());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clearAll());
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            if (allocator != null) {
                allocator.close();
                allocator = null;
                buffer = null;
            }
        });
    }

    private static void clearAll() {
        TABLE.clear();
    }

    public static void add(int holderId, int targetId, int rgb) {
        TABLE.add(holderId, targetId, rgb, System.nanoTime());
    }

    /** True while the mod draws a beam for this player and shows him aiming with raised arms. */
    public static boolean raisesArms(int holderId) {
        return TABLE.raisesArms(holderId, BatClientConfig.get());
    }

    /** True while a beam for this player exists, i.e. his muzzle position is worth computing. */
    public static boolean tracks(int holderId) {
        return TABLE.tracks(holderId, BatClientConfig.get());
    }

    /**
     * Дуло из модели игрока: миксин отдаёт координаты в модельном пространстве, пересчёт
     * в мировые и запись в реестр делает ядро ({@link MuzzleTransform#apply}).
     */
    public static void trackMuzzle(int holderId, float vx, float vy, float vz,
                                   float modelScale, double bodyYawDegrees) {
        MuzzleTransform.apply(TABLE, holderId, vx, vy, vz, modelScale, bodyYawDegrees);
    }

    public static void remove(int holderId) {
        TABLE.remove(holderId);
    }

    private static void render(WorldRenderContext ctx, boolean corePass) {
        if (TABLE.isEmpty() || !BatClientConfig.get().physgunBeam) {
            return;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        ClientWorld world = mc.world;
        if (world == null) {
            return;
        }
        float td = mc.getRenderTickCounter().getTickProgress(false);
        Vec3d cam = ctx.gameRenderer().getCamera().getCameraPos();
        // camera up vector in world space (view space +Y rotated by the camera rotation)
        org.joml.Vector3f upV = new org.joml.Vector3f(0, 1, 0);
        ctx.gameRenderer().getCamera().getRotation().transform(upV);
        Vec3d camUp = new Vec3d(upV.x, upV.y, upV.z);
        long now = System.nanoTime();
        double time = now / 1.0e9;
        TABLE.pruneExpired(now);
        boolean drawn = false;
        if (buffer == null) {
            allocator = new BufferAllocator(262144);
            buffer = VertexConsumerProvider.immediate(allocator);
        }
        for (Map.Entry<Integer, BeamTable.Beam> en : TABLE.entries()) {
            Entity holder = world.getEntityById(en.getKey());
            Entity target = world.getEntityById(en.getValue().target);
            if (holder == null || target == null) {
                continue;
            }
            Vec3d dir = holder.getRotationVec(td);
            double side = holder instanceof LivingEntity le && le.getMainArm() == Arm.LEFT ? -1.0 : 1.0;
            Vec3d start;
            BeamTable.Hand hand = TABLE.hand(en.getKey());
            boolean handFresh = hand != null && BeamMath.handFresh(now, hand.at);
            // the camera entity, not the own player: spectating a holder (gamemode 3) shows his beam from the
            // first-person gun position, computed with the viewer's own local settings
            boolean firstPerson = holder == mc.getCameraEntity() && mc.options.getPerspective().isFirstPerson();
            if (handFresh && !firstPerson) {
                // the muzzle follows the real arm of the player model (walking, swinging, sneaking)
                start = holder.getLerpedPos(td).add(hand.x, hand.y, hand.z);
            } else if (holder instanceof LivingEntity body && !firstPerson && BatClientConfig.get().physgunRaiseArms) {
                // both arms are raised along the view direction (crossbow-like pose): the gun starts at the shoulders
                double k = body.getScale() * (body.isSneaking() ? BeamMath.SNEAK_SCALE : 1.0);
                Vec3d r = dir.crossProduct(UP);
                r = r.lengthSquared() < 1.0E-6 ? new Vec3d(1, 0, 0) : r.normalize();
                start = holder.getLerpedPos(td)
                        .add(0, BeamMath.ARMS_HEIGHT * k, 0)
                        .add(r.multiply(BeamMath.ARMS_SIDE * side * k))
                        .add(dir.multiply(BeamMath.ARMS_REACH * k));
            } else if (holder instanceof LivingEntity body && !firstPerson) {
                // third person (and other players): the gun hangs at the body, not at the eyes. The muzzle sits in
                // front of the hand, which follows the body yaw, so it does not swing with every head movement.
                double yaw = Math.toRadians(MathHelper.lerpAngleDegrees(td, body.lastBodyYaw, body.bodyYaw));
                double k = body.getScale() * (body.isSneaking() ? BeamMath.SNEAK_SCALE : 1.0);
                Vec3d fwd = new Vec3d(-Math.sin(yaw), 0, Math.cos(yaw));
                Vec3d rgt = new Vec3d(-Math.cos(yaw), 0, -Math.sin(yaw));
                start = holder.getLerpedPos(td)
                        .add(rgt.multiply(BatClientConfig.get().physgunMuzzleSide * side * k))
                        .add(fwd.multiply(BatClientConfig.get().physgunMuzzleForward * k))
                        .add(0, BatClientConfig.get().physgunMuzzleHeight * k, 0);
            } else {
                // first person: offsets in camera axes (right/up from the camera itself), so looking straight up or
                // down does not flip or shift the start the way world-up based offsets did
                start = firstPersonMuzzle(mc, ctx, holder, cam, camUp, td, side);
            }
            Vec3d end = target.getLerpedPos(td);
            if (!(target instanceof DisplayEntity)) {
                end = end.add(0, target.getBoundingBox().getLengthY() / 2.0, 0);
            }
            double len = end.subtract(start).length();
            if (len < BeamMath.MIN_LENGTH) {
                continue;
            }
            drawn = true;
            draw(world, ctx.matrices().peek(), cam, camUp, start, end, dir, len, en.getValue(), time, corePass);
        }
        if (drawn) {
            buffer.draw();
        }
    }

    /**
     * Where the gun muzzle is on screen in first person. The held item is not drawn with the world camera:
     * it lags a little behind fast turns (vanilla hand sway, 0.1 of the turn still to catch up) and it always
     * uses the base field of view, while the world widens it when sprinting or flying. The same two
     * corrections are applied here, so the beam stays at the gun.
     */
    private static Vec3d firstPersonMuzzle(MinecraftClient mc, WorldRenderContext ctx, Entity holder, Vec3d cam,
                                           Vec3d camUp, float td, double side) {
        net.minecraft.client.render.Camera camera = ctx.gameRenderer().getCamera();
        Vec3d fwd = holder.getRotationVec(td);
        Vec3d right = fwd.crossProduct(camUp);
        right = right.lengthSquared() < 1.0E-6 ? new Vec3d(1, 0, 0) : right.normalize();
        BatClientConfig fp = BatClientConfig.get();
        // muzzle in hand view space: +x right, +y up, -z forward
        org.joml.Vector3f v = new org.joml.Vector3f(
                (float) ((fp.physgunFpRight + fp.physgunViewX) * side),
                (float) (-fp.physgunFpDown + fp.physgunViewZ),
                (float) (-fp.physgunFpForward - fp.physgunViewY));
        if (holder instanceof net.minecraft.client.network.ClientPlayerEntity pl) {
            float swayPitch = (pl.getPitch(td) - MathHelper.lerp(td, pl.lastRenderPitch, pl.renderPitch)) * 0.1f;
            float swayYaw = (pl.getYaw(td) - MathHelper.lerp(td, pl.lastRenderYaw, pl.renderYaw)) * 0.1f;
            // same order as HeldItemRenderer: rotate X, then Y (applied to the vertex Y first)
            v.rotateY((float) Math.toRadians(swayYaw)).rotateX((float) Math.toRadians(swayPitch));
        }
        try {
            com.wairesd.batmine.batclient.mixin.client.GameRendererFovAccessor fov =
                    (com.wairesd.batmine.batclient.mixin.client.GameRendererFovAccessor) ctx.gameRenderer();
            double world = fov.batclient$getFov(camera, td, true);
            double hand = fov.batclient$getFov(camera, td, false);
            if (world > 1 && hand > 1) {
                // same screen position at the same depth: scale the sideways offsets by the projection ratio
                double k = Math.tan(Math.toRadians(world) / 2) / Math.tan(Math.toRadians(hand) / 2);
                v.x *= (float) k;
                v.y *= (float) k;
            }
        } catch (ClassCastException ignored) {
            // accessor not applied: keep the plain offset
        }
        return cam.add(right.multiply(v.x)).add(camUp.multiply(v.y)).add(fwd.multiply(-v.z));
    }

    private static void draw(ClientWorld world, MatrixStack.Entry e, Vec3d cam, Vec3d refUp, Vec3d start, Vec3d end,
                             Vec3d dir, double len, BeamTable.Beam beam, double time, boolean corePass) {
        CURVE.build(start.x, start.y, start.z, end.x, end.y, end.z,
                dir.x, dir.y, dir.z, refUp.x, refUp.y, refUp.z, len, time);
        int n = CURVE.n;
        // Segments inside water: looked up once per client tick and per beam, shared by both passes and all
        // frames of that tick (the beam moves only a hair within a tick).
        long tick = world.getTime();
        if (beam.wetStale(tick, n)) {
            boolean anyWet = false;
            for (int i = 0; i < n; i++) {
                boolean w = world.getFluidState(BP.set(CURVE.blockX(i), CURVE.blockY(i), CURVE.blockZ(i)))
                        .isIn(FluidTags.WATER);
                beam.wet[i] = w;
                anyWet |= w;
            }
            beam.wetRefreshed(tick, n, anyWet);
        }
        // Core pass (before water, writes depth): the narrow white-hot core, plus the glow of segments inside
        // water, so the water surface tints them instead of hiding them.
        // Glow pass (after water, no depth write): the beacon beam texture with its streaks running along the
        // beam and a faint wide halo, for the dry segments.
        double scroll = time * BeamMath.SCROLL_SPEED;
        int only = corePass ? 1 : 0; // 1 = wet segments only, 0 = dry segments only
        boolean glowHere = corePass ? beam.anyWet : !BeamMath.allWet(beam.wet, n);
        int rgb = beam.rgb;
        if (corePass) {
            strip(buffer.getBuffer(layers.apply(TEXTURE)), e, cam, time, BeamMath.CORE_RADIUS,
                    BeamMath.argb(BeamMath.mix(rgb, BeamMath.CORE_TINT, BeamMath.CORE_TINT_MIX), BeamMath.CORE_ALPHA),
                    0.0, 0.0, 0.0, null, -1);
        }
        if (glowHere) {
            // мокрого оттенка здесь нет намеренно: подводные сегменты уходят в проход до воды,
            // и их тонирует сама поверхность воды — в отличие от 26.3, где слои не разделяются
            strip(buffer.getBuffer(glowLayers.apply(STREAKS)), e, cam, time, BeamMath.STREAK_RADIUS,
                    BeamMath.argb(rgb, BeamMath.STREAK_ALPHA),
                    BeamMath.STREAK_LIFT, BeamMath.STREAK_V_SCALE, scroll, beam.wet, only);
            strip(buffer.getBuffer(glowLayers.apply(TEXTURE)), e, cam, time, BeamMath.HALO_RADIUS,
                    BeamMath.argb(rgb, BeamMath.HALO_ALPHA), BeamMath.HALO_LIFT, 0.0, 0.0, beam.wet, only);
        }
    }

    /**
     * Лента поверх общей кривой: буфер один и вершины уходят потребителю сразу, между слоями их содержимое
     * уже не нужно, поэтому переиспользовать один объект безопасно.
     */
    private static void strip(VertexConsumer vc, MatrixStack.Entry e, Vec3d cam, double time, float r,
                              int argb, double lift, double vScale, double vScroll, boolean[] wet, int only) {
        STRIP.build(CURVE, cam.x, cam.y, cam.z, r, lift, vScale, vScroll, time, argb, wet, only);
        for (int i = 0; i < STRIP.n; i++) {
            if (!STRIP.drawsSegment(i)) {
                continue;
            }
            vert(vc, e, STRIP.lx(i), STRIP.ly(i), STRIP.lz(i), 0, STRIP.v[i], argb);
            vert(vc, e, STRIP.hx(i), STRIP.hy(i), STRIP.hz(i), 1, STRIP.v[i], argb);
            vert(vc, e, STRIP.hx(i + 1), STRIP.hy(i + 1), STRIP.hz(i + 1), 1, STRIP.v[i + 1], argb);
            vert(vc, e, STRIP.lx(i + 1), STRIP.ly(i + 1), STRIP.lz(i + 1), 0, STRIP.v[i + 1], argb);
        }
    }

    private static void vert(VertexConsumer vc, MatrixStack.Entry e, float x, float y, float z,
                             float u, float v, int argb) {
        vc.vertex(e, x, y, z)
                .color(argb)
                .texture(u, v)
                .overlay(OverlayTexture.DEFAULT_UV)
                .light(LightmapTextureManager.MAX_LIGHT_COORDINATE)
                .normal(e, 0, 1, 0);
    }
}
