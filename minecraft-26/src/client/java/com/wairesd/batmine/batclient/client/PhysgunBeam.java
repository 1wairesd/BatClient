package com.wairesd.batmine.batclient.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.function.Function;

/**
 * Луч физгана, нарисованный модом. Сервер присылает только "игрок X держит сущность Y цветом C";
 * концы луча считаются здесь каждый кадр по плавным позициям сущностей, поэтому по сети ничего не ходит.
 * Луч рисуется одной лентой, всегда повёрнутой к камере, с мягкой текстурой: светлая сердцевина и свечение по краям.
 *
 * 26.3: вместо немедленной отрисовки в MultiBufferSource геометрия отдаётся в SubmitNodeCollector
 * (submitCustomGeometry) на LevelRenderEvents.COLLECT_SUBMITS. PoseStack контекста уже сдвинут на
 * камеру, поэтому вершины остаются в системе "мир минус камера", как раньше.
 */
public final class PhysgunBeam {
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("batclient", "textures/misc/physgun_beam.png");
    /** Сервер переотправляет луч каждые несколько секунд; потерянный пакет "стоп" не оставит луч навсегда. */
    private static final long EXPIRE_NANOS = 12_000_000_000L;
    private static final int MAX_SEGMENTS = 160;
    private static final Identifier STREAKS = Identifier.fromNamespaceAndPath("minecraft", "textures/entity/beacon_beam.png");
    private static final float CORE_RADIUS = 0.028f;
    private static final float STREAK_RADIUS = 0.075f;
    private static final float HALO_RADIUS = 0.15f;
    /** LightTexture в 26.3 убран, но упакованный свет тот же: block 15 | sky 15. */
    private static final int FULL_BRIGHT = 0xF000F0;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    /** Muzzle with raised arms: shoulder height, sideways, and how far along the view direction the gun reaches. */
    private static final double ARMS_HEIGHT = 1.36;
    private static final double ARMS_SIDE = 0.12;
    private static final double ARMS_REACH = 0.95;

    /**
     * Слой луча: прозрачный слой сущностей, который пишет глубину (у слоя маяка запись глубины выключена, и облака,
     * рисуемые позже, перекрывали бы луч). В 26.3 слои лежат в net.minecraft.client.renderer.rendertype,
     * поэтому модуль 26.3 подменяет эту функцию.
     */
    public static volatile Function<Identifier, RenderType> layers = RenderTypes::entityTranslucent;

    /**
     * Слой свечения: прозрачный, БЕЗ записи глубины (слой луча маяка). Иначе полупрозрачные края свечения
     * записали бы глубину, и вода, которая рисуется позже, пропадала бы полосой вокруг луча.
     */
    public static volatile Function<Identifier, RenderType> glowLayers = id -> RenderTypes.beaconBeam(id, true);

    private static final Map<Integer, Beam> BEAMS = new HashMap<>();
    /** Muzzle offset from the player's position (world blocks), written by the model mixin in the same frame. */
    private static final Map<Integer, Hand> HANDS = new HashMap<>();

    private static final class Hand {
        double x, y, z;
        long at;
    }

    private static final class Beam {
        int target;
        int rgb;
        long seen;
        /** Which segments are inside water, cached per client tick (26.3: kept from the 1.21.11 logic). */
        boolean[] wet;
        boolean anyWet;
        long wetTick = Long.MIN_VALUE;
        int wetN;
    }

    private PhysgunBeam() {
    }

    public static void register() {
        // 26.3: вся геометрия кадра собирается в один collector; разделения на "до воды / после воды"
        // больше нет — и сердцевина, и свечение попадают в прозрачную фазу в порядке отправки.
        LevelRenderEvents.COLLECT_SUBMITS.register(PhysgunBeam::collect);
        PhysgunMuzzleCommand.register();
        PhysgunViewCommand.register();
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> clearAll());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clearAll());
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

    private static void collect(LevelRenderContext ctx) {
        if (BEAMS.isEmpty() || !BatClientConfig.get().physgunBeam) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel world = mc.level;
        if (world == null || ctx.levelState() == null) {
            return;
        }
        CameraRenderState camState = ctx.levelState().cameraRenderState;
        if (camState == null || camState.pos == null) {
            return;
        }
        float td = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        // the camera the level pose stack is centred on: vertices stay "world minus camera"
        Vec3 cam = camState.pos;
        // camera up vector in world space (view space +Y rotated by the camera orientation)
        Vec3 camUp = cameraUp(camState);
        long now = System.nanoTime();
        double time = now / 1.0e9;
        for (Iterator<Beam> it = BEAMS.values().iterator(); it.hasNext(); ) {
            Beam b = it.next();
            if (now - b.seen > EXPIRE_NANOS) {
                it.remove();
            }
        }
        PoseStack matrices = ctx.poseStack();
        SubmitNodeCollector collector = ctx.submitNodeCollector();
        if (matrices == null || collector == null) {
            return;
        }
        for (Map.Entry<Integer, Beam> en : BEAMS.entrySet()) {
            Entity holder = world.getEntity(en.getKey());
            Entity target = world.getEntity(en.getValue().target);
            if (holder == null || target == null) {
                continue;
            }
            Beam b = en.getValue();
            Vec3 dir = holder.getViewVector(td);
            double side = holder instanceof LivingEntity le && le.getMainArm() == HumanoidArm.LEFT ? -1.0 : 1.0;
            Vec3 start;
            Hand hand = HANDS.get(en.getKey());
            boolean handFresh = hand != null && now - hand.at < 200_000_000L;
            // the camera entity, not the own player: spectating a holder (gamemode 3) shows his beam from the
            // first-person gun position, computed with the viewer's own local settings
            boolean firstPerson = holder == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson();
            if (handFresh && !firstPerson) {
                // the muzzle follows the real arm of the player model (walking, swinging, sneaking)
                start = holder.getPosition(td).add(hand.x, hand.y, hand.z);
            } else if (holder instanceof LivingEntity body && !firstPerson && BatClientConfig.get().physgunRaiseArms) {
                // both arms are raised along the view direction (crossbow-like pose): the gun starts at the shoulders
                double k = body.getScale() * (body.isShiftKeyDown() ? 0.85 : 1.0);
                Vec3 r = dir.cross(UP);
                r = r.lengthSqr() < 1.0E-6 ? new Vec3(1, 0, 0) : r.normalize();
                start = holder.getPosition(td)
                        .add(0, ARMS_HEIGHT * k, 0)
                        .add(r.scale(ARMS_SIDE * side * k))
                        .add(dir.scale(ARMS_REACH * k));
            } else if (holder instanceof LivingEntity body && !firstPerson) {
                // third person (and other players): the gun hangs at the body, not at the eyes. The muzzle sits in
                // front of the hand, which follows the body yaw, so it does not swing with every head movement.
                double yaw = Math.toRadians(Mth.rotLerp(td, body.yBodyRotO, body.yBodyRot));
                double k = body.getScale() * (body.isShiftKeyDown() ? 0.85 : 1.0);
                Vec3 fwd = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
                Vec3 rgt = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
                start = holder.getPosition(td)
                        .add(rgt.scale(BatClientConfig.get().physgunMuzzleSide * side * k))
                        .add(fwd.scale(BatClientConfig.get().physgunMuzzleForward * k))
                        .add(0, BatClientConfig.get().physgunMuzzleHeight * k, 0);
            } else {
                // first person: offsets in camera axes (right/up from the camera itself), so looking straight up or
                // down does not flip or shift the start the way world-up based offsets did
                start = firstPersonMuzzle(mc, ctx, camState, holder, cam, camUp, td, side);
            }
            Vec3 end = target.getPosition(td);
            if (!(target instanceof Display)) {
                end = end.add(0, target.getBoundingBox().getYsize() / 2.0, 0);
            }
            double len = end.subtract(start).length();
            if (len < 0.4) {
                continue;
            }
            submitBeam(world, cam, camUp, start, end, dir, len, b, time, matrices, collector);
        }
    }

    /** Вектор "верх" камеры в мировых координатах. */
    private static Vec3 cameraUp(CameraRenderState camState) {
        if (camState.orientation == null) {
            return UP;
        }
        org.joml.Vector3f upV = new org.joml.Vector3f(0, 1, 0);
        camState.orientation.transform(upV);
        return new Vec3(upV.x, upV.y, upV.z);
    }

    /**
     * Where the gun muzzle is on screen in first person. The held item is not drawn with the world camera:
     * it lags a little behind fast turns (vanilla hand sway, 0.1 of the turn still to catch up) and it always
     * uses its own field of view, while the world widens it when sprinting or flying. The same two
     * corrections are applied here, so the beam stays at the gun.
     */
    private static Vec3 firstPersonMuzzle(Minecraft mc, LevelRenderContext ctx, CameraRenderState camState,
                                          Entity holder, Vec3 cam, Vec3 camUp, float td, double side) {
        Vec3 fwd = holder.getViewVector(td);
        Vec3 right = fwd.cross(camUp);
        right = right.lengthSqr() < 1.0E-6 ? new Vec3(1, 0, 0) : right.normalize();
        BatClientConfig fp = BatClientConfig.get();
        // muzzle in hand view space: +x right, +y up, -z forward
        org.joml.Vector3f v = new org.joml.Vector3f(
                (float) ((fp.physgunFpRight + fp.physgunViewX) * side),
                (float) (-fp.physgunFpDown + fp.physgunViewZ),
                (float) (-fp.physgunFpForward - fp.physgunViewY));
        if (holder instanceof net.minecraft.client.player.LocalPlayer pl) {
            float swayPitch = (pl.getViewXRot(td) - Mth.lerp(td, pl.xBobO, pl.xBob)) * 0.1f;
            float swayYaw = (pl.getViewYRot(td) - Mth.lerp(td, pl.yBobO, pl.yBob)) * 0.1f;
            // same order as the hand renderer: rotate X, then Y (applied to the vertex Y first)
            v.rotateY((float) Math.toRadians(swayYaw)).rotateX((float) Math.toRadians(swayPitch));
        }
        // 26.3: рука проектируется отдельной матрицей (CameraRenderState.hudFov inside render3dHud),
        // мир — своим fov; поправка tan(world/2)/tan(hand/2) остаётся нужной.
        double world = ctx.gameRenderer().mainCamera().getFov();
        double handFovOverride = PhysgunViewModel.handFov();
        double hand = handFovOverride > 1 ? handFovOverride : camState.hudFov;
        if (world > 1 && hand > 1) {
            // same screen position at the same depth: scale the sideways offsets by the projection ratio
            double k = Math.tan(Math.toRadians(world) / 2) / Math.tan(Math.toRadians(hand) / 2);
            v.x *= (float) k;
            v.y *= (float) k;
        }
        return cam.add(right.scale(v.x)).add(camUp.scale(v.y)).add(fwd.scale(-v.z));
    }

    // Scratch arrays reused every frame (rendering runs on the render thread only): no per-frame allocation
    // for the curve itself. Submitted strips copy their finished vertices out of them (see Strip).
    private static final int CAP = MAX_SEGMENTS + 1;
    private static final double[] PX = new double[CAP], PY = new double[CAP], PZ = new double[CAP];
    private static final double[] TX = new double[CAP], TY = new double[CAP], TZ = new double[CAP];
    private static final double[] DIST = new double[CAP];
    private static final double[] LX = new double[CAP], LY = new double[CAP], LZ = new double[CAP];
    private static final double[] HX = new double[CAP], HY = new double[CAP], HZ = new double[CAP];

    private static void submitBeam(ClientLevel world, Vec3 cam, Vec3 refUp, Vec3 start, Vec3 end,
                                   Vec3 dir, double len, Beam b, double time,
                                   PoseStack matrices, SubmitNodeCollector collector) {
        // many short segments (about 6 per block) so the curve looks smooth instead of stepped
        int n = Mth.clamp((int) (len * 6), 16, MAX_SEGMENTS);
        // the beam leaves along the view direction and bends to the target (quadratic Bezier)
        double sx = start.x, sy = start.y, sz = start.z;
        double ex = end.x, ey = end.y, ez = end.z;
        double cx = sx + dir.x * len * 0.45, cy = sy + dir.y * len * 0.45, cz = sz + dir.z * len * 0.45;
        for (int i = 0; i <= n; i++) {
            double t = (double) i / n;
            double a = (1 - t) * (1 - t), bw = 2 * (1 - t) * t, c = t * t;
            PX[i] = a * sx + bw * cx + c * ex;
            PY[i] = a * sy + bw * cy + c * ey;
            PZ[i] = a * sz + bw * cz + c * ez;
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
        // Segments inside water: looked up once per client tick and per beam (like on 1.21.11).
        // 26.3: OIT blends translucents without a strict order, so the old "wet glow before water"
        // pass cannot be restored; wet glow is drawn dimmed and water-tinted instead.
        long tick = world.getGameTime();
        if (b.wet == null || b.wet.length < n) {
            b.wet = new boolean[CAP];
            b.wetTick = Long.MIN_VALUE;
        }
        if (b.wetTick != tick || b.wetN != n) {
            boolean anyWet = false;
            BlockPos.MutableBlockPos bp = new BlockPos.MutableBlockPos();
            for (int i = 0; i < n; i++) {
                boolean w = world.getFluidState(bp.set(
                        Mth.floor((PX[i] + PX[i + 1]) * 0.5),
                        Mth.floor((PY[i] + PY[i + 1]) * 0.5),
                        Mth.floor((PZ[i] + PZ[i + 1]) * 0.5))).is(FluidTags.WATER);
                b.wet[i] = w;
                anyWet |= w;
            }
            b.anyWet = anyWet;
            b.wetTick = tick;
            b.wetN = n;
        }
        // Strips that always face the camera (no crossing planes: no bright joints, no flicker).
        double scroll = time * 0.7;
        // core: full brightness, writes depth (as on 1.21.11)
        submit(strip(n, cam, CORE_RADIUS, argb(mix(b.rgb, 0xFFFFFF, 0.65f), 0.95f),
                0.0, 0.0, 0.0, time, b.wet, -1), layers.apply(TEXTURE), matrices, collector);
        // dry glow: exactly as on 1.21.11
        submit(strip(n, cam, STREAK_RADIUS, argb(b.rgb, 0.55f),
                -0.004, 0.5, scroll, time, b.wet, 0), glowLayers.apply(STREAKS), matrices, collector);
        submit(strip(n, cam, HALO_RADIUS, argb(b.rgb, 0.28f),
                -0.008, 0.0, 0.0, time, b.wet, 0), glowLayers.apply(TEXTURE), matrices, collector);
        if (b.anyWet) {
            // wet glow: dimmed and tinted like under water
            int wrgb = mix(b.rgb, 0x3F76E4, 0.35f);
            submit(strip(n, cam, STREAK_RADIUS, argb(wrgb, 0.38f),
                    -0.004, 0.5, scroll, time, b.wet, 1), glowLayers.apply(STREAKS), matrices, collector);
            submit(strip(n, cam, HALO_RADIUS, argb(wrgb, 0.18f),
                    -0.008, 0.0, 0.0, time, b.wet, 1), glowLayers.apply(TEXTURE), matrices, collector);
        }
    }

    private static void submit(Strip s, RenderType layer, PoseStack matrices, SubmitNodeCollector collector) {
        if (layer == null || s == null) {
            return;
        }
        collector.submitCustomGeometry(matrices, layer, (pose, vc) -> emit(s, vc, pose));
    }

    /**
     * Одна лента, повёрнутая к камере. Точки считаются в рабочих массивах, но копируются: submitCustomGeometry
     * вызывает renderer позже, когда рабочие массивы уже заняты следующим лучом.
     */
    private static Strip strip(int n, Vec3 cam, float r, int argb, double lift, double vScale, double vScroll,
                               double time, boolean[] wet, int only) {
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
            LX[i] = mx - ax * w - camX;
            LY[i] = my - ay * w - camY;
            LZ[i] = mz - az * w - camZ;
            HX[i] = mx + ax * w - camX;
            HY[i] = my + ay * w - camY;
            HZ[i] = mz + az * w - camZ;
        }
        float[] p = new float[(n + 1) * 6];
        float[] v = new float[n + 1];
        for (int i = 0; i <= n; i++) {
            int o = i * 6;
            p[o] = (float) LX[i];
            p[o + 1] = (float) LY[i];
            p[o + 2] = (float) LZ[i];
            p[o + 3] = (float) HX[i];
            p[o + 4] = (float) HY[i];
            p[o + 5] = (float) HZ[i];
            v[i] = (float) (DIST[i] * vScale - vScroll);
        }
        return new Strip(n, p, v, argb, wet, only);
    }

    private static final class Strip {
        final int n;
        final float[] p;
        final float[] v;
        final int argb;
        /** @param only -1 = every segment, 1 = wet segments only, 0 = dry segments only */
        final boolean[] wet;
        final int only;

        Strip(int n, float[] p, float[] v, int argb, boolean[] wet, int only) {
            this.n = n;
            this.p = p;
            this.v = v;
            this.argb = argb;
            this.wet = wet;
            this.only = only;
        }
    }

    private static void emit(Strip s, VertexConsumer vc, PoseStack.Pose e) {
        for (int i = 0; i < s.n; i++) {
            if (s.only >= 0 && s.wet != null && s.wet[i] != (s.only == 1)) {
                continue;
            }
            int a = i * 6;
            int b = (i + 1) * 6;
            vert(vc, e, s.p[a], s.p[a + 1], s.p[a + 2], 0f, s.v[i], s.argb);
            vert(vc, e, s.p[a + 3], s.p[a + 4], s.p[a + 5], 1f, s.v[i], s.argb);
            vert(vc, e, s.p[b + 3], s.p[b + 4], s.p[b + 5], 1f, s.v[i + 1], s.argb);
            vert(vc, e, s.p[b], s.p[b + 1], s.p[b + 2], 0f, s.v[i + 1], s.argb);
        }
    }

    private static void vert(VertexConsumer vc, PoseStack.Pose e, float x, float y, float z,
                             float u, float v, int argb) {
        vc.addVertex(e, x, y, z)
                .setColor(argb)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(FULL_BRIGHT)
                .setNormal(e, 0, 1, 0);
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
