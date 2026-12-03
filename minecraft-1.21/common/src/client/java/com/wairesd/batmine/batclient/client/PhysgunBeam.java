package com.wairesd.batmine.batclient.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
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

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Луч физгана, нарисованный модом. Сервер присылает только "игрок X держит сущность Y цветом C";
 * концы луча считаются здесь каждый кадр по плавным позициям сущностей, поэтому по сети ничего не ходит.
 * Луч рисуется одной лентой, всегда повёрнутой к камере, с мягкой текстурой: светлая сердцевина и свечение по краям.
 */
public final class PhysgunBeam {
    private static final Identifier TEXTURE = Identifier.of("batclient", "textures/misc/physgun_beam.png");
    /** Сервер переотправляет луч каждые несколько секунд; потерянный пакет "стоп" не оставит луч навсегда. */
    private static final long EXPIRE_NANOS = 12_000_000_000L;
    private static final int MAX_SEGMENTS = 160;
    private static final Identifier STREAKS = Identifier.of("minecraft", "textures/entity/beacon_beam.png");
    private static final float CORE_RADIUS = 0.028f;
    private static final float STREAK_RADIUS = 0.075f;
    private static final float HALO_RADIUS = 0.15f;
    private static final Vec3d UP = new Vec3d(0, 1, 0);
    /** Muzzle with raised arms: shoulder height, sideways, and how far along the view direction the gun reaches. */
    private static final double ARMS_HEIGHT = 1.36;
    private static final double ARMS_SIDE = 0.12;
    private static final double ARMS_REACH = 0.95;

    /**
     * Слой луча: прозрачный слой сущностей, который пишет глубину (у слоя маяка запись глубины выключена, и облака,
     * рисуемые позже, перекрывали бы луч). В 1.21.10 это RenderLayer.getEntityTranslucent, в 1.21.11 метод переехал
     * в RenderLayers.entityTranslucent, поэтому модуль 1.21.11 подменяет эту функцию (рефлексия не работает из-за
     * обфусцированных имён).
     */
    /**
     * Слой свечения: прозрачный, БЕЗ записи глубины (слой луча маяка). Иначе полупрозрачные края свечения
     * записали бы глубину, и вода, которая рисуется позже, пропадала бы полосой вокруг луча.
     * В 1.21.11 метод переехал в RenderLayers.beaconBeam, модуль 1.21.11 подменяет и эту функцию.
     */
    public static volatile java.util.function.Function<Identifier, RenderLayer> glowLayers =
            id -> RenderLayer.getBeaconBeam(id, true);

    public static volatile java.util.function.Function<Identifier, RenderLayer> layers =
            id -> RenderLayer.getEntityTranslucent(id);

    private static final Map<Integer, Beam> BEAMS = new HashMap<>();
    /** Muzzle offset from the player's position (world blocks), written by the model mixin in the same frame. */
    private static final Map<Integer, Hand> HANDS = new HashMap<>();

    private static final class Hand {
        double x, y, z;
        long at;
    }
    /** Own buffer: at END_MAIN the shared one has already been flushed for this frame. */
    private static VertexConsumerProvider.Immediate buffer;
    private static BufferAllocator allocator;

    private static final class Beam {
        int target;
        int rgb;
        long seen;
        /** Which segments are inside water, cached per client tick. */
        boolean[] wet;
        boolean anyWet;
        long wetTick = Long.MIN_VALUE;
        int wetN;
    }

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
        BEAMS.clear();
        HANDS.clear();
    }

    public static void add(int holderId, int targetId, int rgb) {
        Beam b = BEAMS.computeIfAbsent(holderId, k -> new Beam());
        b.target = targetId;
        b.rgb = rgb & 0xFFFFFF;
        b.seen = System.nanoTime();
    }

    /** True while the mod draws a beam for this player and shows him aiming with raised arms. */
    public static boolean raisesArms(int holderId) {
        BatClientConfig cfg = BatClientConfig.get();
        return cfg.physgunBeam && cfg.physgunRaiseArms && BEAMS.containsKey(holderId);
    }

    /** True while a beam for this player exists, i.e. his muzzle position is worth computing. */
    public static boolean tracks(int holderId) {
        return BEAMS.containsKey(holderId) && BatClientConfig.get().physgunBeam;
    }

    public static void setHand(int holderId, double x, double y, double z) {
        Hand h = HANDS.computeIfAbsent(holderId, k -> new Hand());
        h.x = x;
        h.y = y;
        h.z = z;
        h.at = System.nanoTime();
    }

    public static void remove(int holderId) {
        BEAMS.remove(holderId);
        HANDS.remove(holderId);
    }

    private static void render(WorldRenderContext ctx, boolean corePass) {
        if (BEAMS.isEmpty() || !BatClientConfig.get().physgunBeam) {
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
        boolean drawn = false;
        if (buffer == null) {
            allocator = new BufferAllocator(262144);
            buffer = VertexConsumerProvider.immediate(allocator);
        }
        for (Iterator<Beam> it = BEAMS.values().iterator(); it.hasNext(); ) {
            Beam b = it.next();
            if (now - b.seen > EXPIRE_NANOS) {
                it.remove();
                continue;
            }
        }
        for (Map.Entry<Integer, Beam> en : BEAMS.entrySet()) {
            Entity holder = world.getEntityById(en.getKey());
            Entity target = world.getEntityById(en.getValue().target);
            if (holder == null || target == null) {
                continue;
            }
            Vec3d eye = holder.getCameraPosVec(td);
            Vec3d dir = holder.getRotationVec(td);
            double side = holder instanceof LivingEntity le && le.getMainArm() == Arm.LEFT ? -1.0 : 1.0;
            Vec3d start;
            Hand hand = HANDS.get(en.getKey());
            boolean handFresh = hand != null && now - hand.at < 200_000_000L;
            // the camera entity, not the own player: spectating a holder (gamemode 3) shows his beam from the
            // first-person gun position, computed with the viewer's own local settings
            boolean firstPerson = holder == mc.getCameraEntity() && mc.options.getPerspective().isFirstPerson();
            if (handFresh && !firstPerson) {
                // the muzzle follows the real arm of the player model (walking, swinging, sneaking)
                start = holder.getLerpedPos(td).add(hand.x, hand.y, hand.z);
            } else if (holder instanceof LivingEntity body && !firstPerson && BatClientConfig.get().physgunRaiseArms) {
                // both arms are raised along the view direction (crossbow-like pose): the gun starts at the shoulders
                double k = body.getScale() * (body.isSneaking() ? 0.85 : 1.0);
                Vec3d r = dir.crossProduct(UP);
                r = r.lengthSquared() < 1.0E-6 ? new Vec3d(1, 0, 0) : r.normalize();
                start = holder.getLerpedPos(td)
                        .add(0, ARMS_HEIGHT * k, 0)
                        .add(r.multiply(ARMS_SIDE * side * k))
                        .add(dir.multiply(ARMS_REACH * k));
            } else if (holder instanceof LivingEntity body && !firstPerson) {
                // third person (and other players): the gun hangs at the body, not at the eyes. The muzzle sits in
                // front of the hand, which follows the body yaw, so it does not swing with every head movement.
                double yaw = Math.toRadians(MathHelper.lerpAngleDegrees(td, body.lastBodyYaw, body.bodyYaw));
                double k = body.getScale() * (body.isSneaking() ? 0.85 : 1.0);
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
            if (len < 0.4) {
                continue;
            }
            drawn = true;
            draw(world, ctx.matrices().peek(), cam, start, end, dir, camUp, len, en.getValue().rgb, time, corePass,
                    en.getValue());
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

    // Scratch arrays reused every frame (rendering runs on the render thread only): no per-frame allocation.
    private static final int CAP = MAX_SEGMENTS + 1;
    private static final double[] PX = new double[CAP], PY = new double[CAP], PZ = new double[CAP];
    private static final double[] TX = new double[CAP], TY = new double[CAP], TZ = new double[CAP];
    private static final double[] DIST = new double[CAP];
    private static final double[] LX = new double[CAP], LY = new double[CAP], LZ = new double[CAP];
    private static final double[] HX = new double[CAP], HY = new double[CAP], HZ = new double[CAP];
    private static final BlockPos.Mutable BP = new BlockPos.Mutable();

    private static void draw(ClientWorld world, MatrixStack.Entry e, Vec3d cam, Vec3d start, Vec3d end,
                             Vec3d dir, Vec3d refUp, double len, int rgb, double time, boolean corePass, Beam beam) {
        // many short segments (about 6 per block) so the curve looks smooth instead of stepped
        int n = MathHelper.clamp((int) (len * 6), 16, MAX_SEGMENTS);
        // the beam leaves along the view direction and bends to the target (quadratic Bezier)
        double sx = start.x, sy = start.y, sz = start.z;
        double ex = end.x, ey = end.y, ez = end.z;
        double cx = sx + dir.x * len * 0.45, cy = sy + dir.y * len * 0.45, cz = sz + dir.z * len * 0.45;
        for (int i = 0; i <= n; i++) {
            double t = (double) i / n;
            double a = (1 - t) * (1 - t), b = 2 * (1 - t) * t, c = t * t;
            PX[i] = a * sx + b * cx + c * ex;
            PY[i] = a * sy + b * cy + c * ey;
            PZ[i] = a * sz + b * cz + c * ez;
            // exact curve tangent (derivative of the Bezier), no jumps between segments
            double dx = 2 * (1 - t) * (cx - sx) + 2 * t * (ex - cx);
            double dy = 2 * (1 - t) * (cy - sy) + 2 * t * (ey - cy);
            double dz = 2 * (1 - t) * (cz - sz) + 2 * t * (ez - cz);
            double dl = dx * dx + dy * dy + dz * dz;
            if (dl < 1.0E-9) {
                TX[i] = dir.x;
                TY[i] = dir.y;
                TZ[i] = dir.z;
            } else {
                dl = Math.sqrt(dl);
                TX[i] = dx / dl;
                TY[i] = dy / dl;
                TZ[i] = dz / dl;
            }
        }
        // a soft wobble perpendicular to the beam, carried along it so it does not twist
        double qx = 0, qy = 0, qz = 0;
        boolean havePrev = false;
        for (int i = 0; i <= n; i++) {
            double tx = TX[i], ty = TY[i], tz = TZ[i];
            double ax, ay, az;
            if (havePrev) {
                double d = qx * tx + qy * ty + qz * tz;
                ax = qx - tx * d;
                ay = qy - ty * d;
                az = qz - tz * d;
            } else {
                ax = ty * refUp.z - tz * refUp.y;
                ay = tz * refUp.x - tx * refUp.z;
                az = tx * refUp.y - ty * refUp.x;
            }
            double al = ax * ax + ay * ay + az * az;
            if (al < 1.0E-6) {
                ax = -tz;
                ay = 0;
                az = tx;
                al = ax * ax + az * az;
                if (al < 1.0E-6) {
                    ax = 1;
                    az = 0;
                    al = 1;
                }
            }
            al = Math.sqrt(al);
            qx = ax / al;
            qy = ay / al;
            qz = az / al;
            havePrev = true;
            double t = (double) i / n;
            double wave = Math.sin(t * Math.PI * 3 - time * 6) * 0.05 * Math.sin(t * Math.PI);
            PX[i] += qx * wave;
            PY[i] += qy * wave;
            PZ[i] += qz * wave;
        }
        DIST[0] = 0;
        for (int i = 1; i <= n; i++) {
            double dx = PX[i] - PX[i - 1], dy = PY[i] - PY[i - 1], dz = PZ[i] - PZ[i - 1];
            DIST[i] = DIST[i - 1] + Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
        // Segments inside water: looked up once per client tick and per beam, shared by both passes and all
        // frames of that tick (the beam moves only a hair within a tick).
        long now = world.getTime();
        if (beam.wet == null || beam.wet.length < n) {
            beam.wet = new boolean[CAP];
            beam.wetTick = Long.MIN_VALUE;
        }
        if (beam.wetTick != now || beam.wetN != n) {
            boolean anyWet = false;
            for (int i = 0; i < n; i++) {
                boolean w = world.getFluidState(BP.set(
                        MathHelper.floor((PX[i] + PX[i + 1]) * 0.5),
                        MathHelper.floor((PY[i] + PY[i + 1]) * 0.5),
                        MathHelper.floor((PZ[i] + PZ[i + 1]) * 0.5))).isIn(FluidTags.WATER);
                beam.wet[i] = w;
                anyWet |= w;
            }
            beam.anyWet = anyWet;
            beam.wetTick = now;
            beam.wetN = n;
        }
        // Strips that always face the camera (no crossing planes: no bright joints, no flicker).
        // Core pass (before water, writes depth): the narrow white-hot core, plus the glow of segments inside
        // water, so the water surface tints them instead of hiding them.
        // Glow pass (after water, no depth write): the beacon beam texture with its streaks running along the
        // beam and a faint wide halo, for the dry segments.
        double scroll = time * 0.7;
        int only = corePass ? 1 : 0; // 1 = wet segments only, 0 = dry segments only
        boolean glowHere = corePass ? beam.anyWet : !allWet(beam.wet, n);
        if (corePass) {
            strip(buffer.getBuffer(layers.apply(TEXTURE)), e, cam, n, time, CORE_RADIUS,
                    argb(mix(rgb, 0xFFFFFF, 0.65f), 0.95f), 0.0, 0.0, 0.0, null, -1);
        }
        if (glowHere) {
            strip(buffer.getBuffer(glowLayers.apply(STREAKS)), e, cam, n, time, STREAK_RADIUS,
                    argb(rgb, 0.55f), -0.004, 0.5, scroll, beam.wet, only);
            strip(buffer.getBuffer(glowLayers.apply(TEXTURE)), e, cam, n, time, HALO_RADIUS,
                    argb(rgb, 0.28f), -0.008, 0.0, 0.0, beam.wet, only);
        }
    }

    private static boolean allWet(boolean[] wet, int n) {
        for (int i = 0; i < n; i++) {
            if (!wet[i]) {
                return false;
            }
        }
        return true;
    }

    /** @param only -1 = every segment, 1 = wet segments only, 0 = dry segments only */
    private static void strip(VertexConsumer vc, MatrixStack.Entry e, Vec3d cam, int n, double time, float r,
                              int argb, double lift, double vScale, double vScroll, boolean[] wet, int only) {
        double camX = cam.x, camY = cam.y, camZ = cam.z;
        for (int i = 0; i <= n; i++) {
            double vx = camX - PX[i], vy = camY - PY[i], vz = camZ - PZ[i];
            double dc = Math.sqrt(vx * vx + vy * vy + vz * vz);
            if (dc < 1.0E-6) {
                vx = 0;
                vy = 0;
                vz = 1;
            } else {
                vx /= dc;
                vy /= dc;
                vz /= dc;
            }
            // side = tangent x view
            double ax = TY[i] * vz - TZ[i] * vy;
            double ay = TZ[i] * vx - TX[i] * vz;
            double az = TX[i] * vy - TY[i] * vx;
            double al = ax * ax + ay * ay + az * az;
            if (al < 1.0E-9) {
                ax = 1;
                ay = 0;
                az = 0;
            } else {
                al = Math.sqrt(al);
                ax /= al;
                ay /= al;
                az /= al;
            }
            // thin at the muzzle, full width after the first 1.5 blocks; a slow pulse runs along the beam
            double grow = 0.3 + 0.7 * Math.min(1.0, DIST[i] / 1.5);
            double pulse = 1.0 + 0.08 * Math.sin(DIST[i] * 2.2 - time * 7);
            double w = r * grow * pulse;
            double mx = PX[i] + vx * lift, my = PY[i] + vy * lift, mz = PZ[i] + vz * lift;
            LX[i] = mx - ax * w;
            LY[i] = my - ay * w;
            LZ[i] = mz - az * w;
            HX[i] = mx + ax * w;
            HY[i] = my + ay * w;
            HZ[i] = mz + az * w;
        }
        for (int i = 0; i < n; i++) {
            if (only >= 0 && wet[i] != (only == 1)) {
                continue;
            }
            float v0 = (float) (DIST[i] * vScale - vScroll);
            float v1 = (float) (DIST[i + 1] * vScale - vScroll);
            vert(vc, e, LX[i] - camX, LY[i] - camY, LZ[i] - camZ, 0, v0, argb);
            vert(vc, e, HX[i] - camX, HY[i] - camY, HZ[i] - camZ, 1, v0, argb);
            vert(vc, e, HX[i + 1] - camX, HY[i + 1] - camY, HZ[i + 1] - camZ, 1, v1, argb);
            vert(vc, e, LX[i + 1] - camX, LY[i + 1] - camY, LZ[i + 1] - camZ, 0, v1, argb);
        }
    }

    private static void vert(VertexConsumer vc, MatrixStack.Entry e, double x, double y, double z,
                             float u, float v, int argb) {
        vc.vertex(e, (float) x, (float) y, (float) z)
                .color(argb)
                .texture(u, v)
                .overlay(OverlayTexture.DEFAULT_UV)
                .light(LightmapTextureManager.MAX_LIGHT_COORDINATE)
                .normal(e, 0, 1, 0);
    }
    private static int argb(int rgb, float alpha) {
        return ((int) (alpha * 255) << 24) | (rgb & 0xFFFFFF);
    }

    private static int mix(int a, int b, float t) {
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return (r << 16) | (g << 8) | bl;
    }
}