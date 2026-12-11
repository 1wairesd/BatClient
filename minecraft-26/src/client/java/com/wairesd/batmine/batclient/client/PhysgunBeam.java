package com.wairesd.batmine.batclient.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.wairesd.batmine.batclient.core.physgun.BeamCurve;
import com.wairesd.batmine.batclient.core.physgun.BeamMath;
import com.wairesd.batmine.batclient.core.physgun.BeamStrip;
import com.wairesd.batmine.batclient.core.physgun.BeamTable;
import com.wairesd.batmine.batclient.core.physgun.MuzzleTransform;
import com.wairesd.batmine.batclient.core.physgun.StripPool;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import java.util.Map;
import java.util.function.Function;

/**
 * Луч физгана, нарисованный модом. Сервер присылает только "игрок X держит сущность Y цветом C";
 * концы луча считаются здесь каждый кадр по плавным позициям сущностей, поэтому по сети ничего не ходит.
 * Луч рисуется одной лентой, всегда повёрнутой к камере, с мягкой текстурой: светлая сердцевина и свечение по краям.
 *
 * <p>26.3: вместо немедленной отрисовки в MultiBufferSource геометрия отдаётся в SubmitNodeCollector
 * (submitCustomGeometry) на LevelRenderEvents.COLLECT_SUBMITS. PoseStack контекста уже сдвинут на
 * камеру, поэтому вершины остаются в системе "мир минус камера", как раньше.</p>
 *
 * <p>Форма кривой, лента, реестр лучей и правила воды живут в {@code core/physgun} — здесь только то,
 * что ядро знать не может: где взять сущности, каким слоем рисовать и как отдать вершины collector'у.
 * Буферы лент берутся из {@link StripPool}: вызов потребителя происходит позже сборки кадра, поэтому
 * ленте нужен собственный буфер, но не обязательно новый.</p>
 */
public final class PhysgunBeam {
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("batclient", "textures/misc/physgun_beam.png");
    /**
     * В 26.3 ванильная текстура луча маяка переехала в подкаталог {@code entity/beacon/}.
     * Прежний путь {@code textures/entity/beacon_beam.png} здесь не существует — лента
     * полос получала заглушку отсутствующей текстуры, её сетка и прокручивалась по лучу
     * вместе с {@code scroll}, разбивая свечение на чередующиеся куски.
     */
    private static final Identifier STREAKS = Identifier.fromNamespaceAndPath("minecraft", "textures/entity/beacon/beacon_beam.png");
    private static final Vec3 UP = new Vec3(0, 1, 0);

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

    /** Кто держит что и где у него дуло: состояние принадлежит ядру (см. {@link BeamTable}). */
    private static final BeamTable TABLE = new BeamTable();
    /** Переиспользуемые буферы лент: отрисовка отложена, поэтому кадр не может обойтись одним scratch. */
    private static final StripPool POOL = new StripPool();
    /** Кривая текущего луча: слои одного луча считаются по очереди, между лучами буфер переиспользуется. */
    private static final BeamCurve CURVE = new BeamCurve();
    private static final BlockPos.MutableBlockPos BP = new BlockPos.MutableBlockPos();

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

    private static void collect(LevelRenderContext ctx) {
        if (TABLE.isEmpty() || !BatClientConfig.get().physgunBeam) {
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
        TABLE.pruneExpired(now);
        PoseStack matrices = ctx.poseStack();
        SubmitNodeCollector collector = ctx.submitNodeCollector();
        if (matrices == null || collector == null) {
            return;
        }
        POOL.beginFrame();
        for (Map.Entry<Integer, BeamTable.Beam> en : TABLE.entries()) {
            Entity holder = world.getEntity(en.getKey());
            BeamTable.Beam b = en.getValue();
            Entity target = world.getEntity(b.target);
            if (holder == null || target == null) {
                continue;
            }
            Vec3 dir = holder.getViewVector(td);
            double side = holder instanceof LivingEntity le && le.getMainArm() == HumanoidArm.LEFT ? -1.0 : 1.0;
            Vec3 start;
            BeamTable.Hand hand = TABLE.hand(en.getKey());
            boolean handFresh = hand != null && BeamMath.handFresh(now, hand.at);
            // the camera entity, not the own player: spectating a holder (gamemode 3) shows his beam from the
            // first-person gun position, computed with the viewer's own local settings
            boolean firstPerson = holder == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson();
            if (handFresh && !firstPerson) {
                // the muzzle follows the real arm of the player model (walking, swinging, sneaking)
                start = holder.getPosition(td).add(hand.x, hand.y, hand.z);
            } else if (holder instanceof LivingEntity body && !firstPerson && BatClientConfig.get().physgunRaiseArms) {
                // both arms are raised along the view direction (crossbow-like pose): the gun starts at the shoulders
                double k = body.getScale() * (body.isShiftKeyDown() ? BeamMath.SNEAK_SCALE : 1.0);
                Vec3 r = dir.cross(UP);
                r = r.lengthSqr() < 1.0E-6 ? new Vec3(1, 0, 0) : r.normalize();
                start = holder.getPosition(td)
                        .add(0, BeamMath.ARMS_HEIGHT * k, 0)
                        .add(r.scale(BeamMath.ARMS_SIDE * side * k))
                        .add(dir.scale(BeamMath.ARMS_REACH * k));
            } else if (holder instanceof LivingEntity body && !firstPerson) {
                // third person (and other players): the gun hangs at the body, not at the eyes. The muzzle sits in
                // front of the hand, which follows the body yaw, so it does not swing with every head movement.
                double yaw = Math.toRadians(Mth.rotLerp(td, body.yBodyRotO, body.yBodyRot));
                double k = body.getScale() * (body.isShiftKeyDown() ? BeamMath.SNEAK_SCALE : 1.0);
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
            if (len < BeamMath.MIN_LENGTH) {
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

    private static void submitBeam(ClientLevel world, Vec3 cam, Vec3 refUp, Vec3 start, Vec3 end,
                                   Vec3 dir, double len, BeamTable.Beam b, double time,
                                   PoseStack matrices, SubmitNodeCollector collector) {
        CURVE.build(start.x, start.y, start.z, end.x, end.y, end.z,
                dir.x, dir.y, dir.z, refUp.x, refUp.y, refUp.z, len, time);
        int n = CURVE.n;
        // Segments inside water: looked up once per client tick and per beam (like on 1.21.11).
        // 26.3: OIT blends translucents without a strict order, so the old "wet glow before water"
        // pass cannot be restored; wet glow is drawn dimmed and water-tinted instead.
        long tick = world.getGameTime();
        if (b.wetStale(tick, n)) {
            boolean anyWet = false;
            for (int i = 0; i < n; i++) {
                boolean w = world.getFluidState(BP.set(CURVE.blockX(i), CURVE.blockY(i), CURVE.blockZ(i)))
                        .is(FluidTags.WATER);
                b.wet[i] = w;
                anyWet |= w;
            }
            b.wetRefreshed(tick, n, anyWet);
        }
        // Strips that always face the camera (no crossing planes: no bright joints, no flicker).
        double scroll = time * BeamMath.SCROLL_SPEED;
        int rgb = b.rgb;
        // core: full brightness, writes depth (as on 1.21.11)
        submit(strip(cam, BeamMath.CORE_RADIUS,
                        BeamMath.argb(BeamMath.mix(rgb, BeamMath.CORE_TINT, BeamMath.CORE_TINT_MIX), BeamMath.CORE_ALPHA),
                        0.0, 0.0, 0.0, time, b.wet, -1), layers.apply(TEXTURE), matrices, collector);
        // dry glow: exactly as on 1.21.11
        submit(strip(cam, BeamMath.STREAK_RADIUS, BeamMath.argb(rgb, BeamMath.STREAK_ALPHA),
                        BeamMath.STREAK_LIFT, BeamMath.STREAK_V_SCALE, scroll, time, b.wet, 0),
                glowLayers.apply(STREAKS), matrices, collector);
        submit(strip(cam, BeamMath.HALO_RADIUS, BeamMath.argb(rgb, BeamMath.HALO_ALPHA),
                        BeamMath.HALO_LIFT, 0.0, 0.0, time, b.wet, 0), glowLayers.apply(TEXTURE), matrices, collector);
        if (b.anyWet) {
            // wet glow: dimmed and tinted like under water
            int wrgb = BeamMath.mix(rgb, BeamMath.WET_TINT, BeamMath.WET_TINT_MIX);
            submit(strip(cam, BeamMath.STREAK_RADIUS, BeamMath.argb(wrgb, BeamMath.WET_STREAK_ALPHA),
                            BeamMath.STREAK_LIFT, BeamMath.STREAK_V_SCALE, scroll, time, b.wet, 1),
                    glowLayers.apply(STREAKS), matrices, collector);
            submit(strip(cam, BeamMath.HALO_RADIUS, BeamMath.argb(wrgb, BeamMath.WET_HALO_ALPHA),
                            BeamMath.HALO_LIFT, 0.0, 0.0, time, b.wet, 1),
                    glowLayers.apply(TEXTURE), matrices, collector);
        }
    }

    private static void submit(BeamStrip s, RenderType layer, PoseStack matrices, SubmitNodeCollector collector) {
        if (layer == null || s == null) {
            return;
        }
        collector.submitCustomGeometry(matrices, layer, (pose, vc) -> emit(s, vc, pose));
    }

    /**
     * Лента из пула: {@code submitCustomGeometry} вызывает потребителя позже, когда кривая этого луча
     * уже занята следующим, поэтому данные должны лежать в собственном буфере — но не обязательно новом.
     */
    private static BeamStrip strip(Vec3 cam, double r, int argb, double lift, double vScale, double vScroll,
                                   double time, boolean[] wet, int only) {
        BeamStrip s = POOL.acquire();
        s.build(CURVE, cam.x, cam.y, cam.z, r, lift, vScale, vScroll, time, argb, wet, only);
        return s;
    }

    private static void emit(BeamStrip s, VertexConsumer vc, PoseStack.Pose e) {
        for (int i = 0; i < s.n; i++) {
            if (!s.drawsSegment(i)) {
                continue;
            }
            int a = i * BeamStrip.FLOATS_PER_POINT;
            int b = (i + 1) * BeamStrip.FLOATS_PER_POINT;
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
                .setLight(BeamMath.FULL_BRIGHT)
                .setNormal(e, 0, 1, 0);
    }
}
