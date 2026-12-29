package com.echovoid.cinematic.core.eval;

import com.echovoid.cinematic.core.math.*;
import com.echovoid.cinematic.core.model.*;
import com.google.gson.JsonArray;
import java.util.*;

/** Вычисляет положение камеры в любой момент сцены: семь типов камер, кривые, зум, наклон, переходы и дрожание. */
public final class CameraEvaluator {
    private static final CameraPose WIDE = new CameraPose(new Vec3d(0, 4, -9), 0, 15, 0, 70, 0, 9);
    private final List<Clip> cameras = new ArrayList<>();
    private final List<Clip> shakes = new ArrayList<>();
    private final Map<Clip, Track3> tracks = new IdentityHashMap<>();

    private final Map<Clip, Keys> keyed = new IdentityHashMap<>();

    private record Track3(List<Json.PathPoint> points, Path path) {}

    public CameraEvaluator(Scene scene) {
        for (Clip c : scene.clips) {
            if (c.type == ClipType.CAMERA) cameras.add(c);
            if (c.type == ClipType.SHAKE) shakes.add(c);
        }
        cameras.sort(Comparator.comparingInt(c -> c.start));
    }

    public CameraPose sample(double t, TargetResolver targets) {
        int i = -1;
        for (int k = 0; k < cameras.size(); k++) if (cameras.get(k).start <= t) i = k;
        if (i < 0 && !cameras.isEmpty()) i = 0;
        CameraPose pose = WIDE;
        double shake = 0, speed = 1;
        if (i >= 0) {
            Clip c = cameras.get(i);
            pose = pose(c, t, targets);
            double blend = c.num("blend");
            if (blend > 0 && i > 0 && t < c.start + blend) {
                Clip prev = cameras.get(i - 1);
                pose = pose(prev, Math.min(t, prev.end()), targets).mix(pose, Easing.EASE_IN_OUT.apply((t - c.start) / blend));
            }
            shake = c.num("shake");
            speed = c.num("shakeSpeed");
        }
        pose = shake(pose, t, shake, speed);
        for (Clip s : shakes) pose = shake(pose, t, s.num("intensity") * s.envelope(t), s.num("speed"));
        return pose;
    }

    private static CameraPose shake(CameraPose p, double t, double power, double speed) {
        if (power <= 0) return p;
        double x = t * 0.35 * Math.max(0.01, speed);
        return new CameraPose(p.pos().add(Noise.at(x, 1) * 0.08 * power, Noise.at(x, 2) * 0.08 * power, Noise.at(x, 3) * 0.08 * power),
            (float) (p.yaw() + Noise.at(x, 4) * 1.4 * power), (float) (p.pitch() + Noise.at(x, 5) * 1.4 * power),
            (float) (p.roll() + Noise.at(x, 6) * power), p.fov(), p.dof(), p.focus());
    }

    private CameraPose pose(Clip c, double t, TargetResolver targets) {
        double[] bezier = null;
        if (c.params.get("bezier") instanceof JsonArray a && a.size() == 4)
            bezier = new double[] {a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble(), a.get(3).getAsDouble()};
        double e = Easing.byName(c.str("easing")).apply(Easing.clamp01(c.progress(t) * Math.max(0, c.num("speed"))), bezier);

        String mode = c.str("mode"), target = c.str("target");
        Vec3d feet = target.isEmpty() ? null : targets.feet(target, t);
        Vec3d look = feet != null ? feet.add(0, 1.4, 0) : c.vec("lookAt", null);

        Vec3d pos;
        float yaw = 0, pitch = 0, roll = 0, fov = Float.NaN;
        boolean aim = look != null;
        switch (mode) {
            case "follow" -> {
                if (feet == null) return WIDE;
                Vec3d off = c.vec("offset", new Vec3d(0.8, 2, 4.5));
                double r = Math.toRadians(targets.yaw(target, t));
                // Базис NPC: вперёд = (-sin, cos), вправо = (-cos, -sin).
                pos = feet.add(-Math.cos(r) * off.x() + Math.sin(r) * off.z(), off.y(), -Math.sin(r) * off.x() - Math.cos(r) * off.z());
                if (c.bool("collide")) pos = targets.clear(feet.add(0, ActorSampler.EYE, 0), pos);
            }
            case "orbit" -> {
                Vec3d center = feet != null ? feet : c.vec("lookAt", Vec3d.ZERO);
                double r0 = c.num("radius"), r1 = c.num("radiusTo") > 0 ? c.num("radiusTo") : r0, r = r0 + (r1 - r0) * e;
                double a = Math.toRadians(c.num("startAngle") + c.num("sweep") * e);
                pos = center.add(Math.sin(a) * r, c.num("height"), -Math.cos(a) * r);
                look = feet != null ? feet.add(0, 1.4, 0) : center;
                if (c.bool("collide")) pos = targets.clear(look, pos);
                aim = true;
            }
            case "keyed" -> {
                Keys k = keyed.computeIfAbsent(c, x -> new Keys(x.params.get("keys"), 7));
                if (k.isEmpty()) return WIDE;
                double[] v = k.at(t - c.start, false);
                pos = new Vec3d(v[0], v[1], v[2]);
                yaw = (float) v[3];
                pitch = (float) v[4];
                roll = (float) v[5];
                if (v[6] > 0) fov = (float) v[6];
                aim = false;
            }
            case "first_person" -> {
                if (feet == null) return WIDE;
                pos = feet.add(0, ActorSampler.EYE, 0);
                yaw = targets.yaw(target, t);
                pitch = targets.pitch(target, t);
                aim = false;
            }
            default -> {
                Track3 tr = tracks.computeIfAbsent(c, CameraEvaluator::track);
                if (tr.points.isEmpty()) {
                    if (look == null) return WIDE;
                    pos = look.add(0, 2, -7);
                } else {
                    Path.Location l = mode.equals("static") ? new Path.Location(0, 0) : tr.path.locate(e);
                    pos = tr.path.at(l);
                    Json.PathPoint a = tr.points.get(l.segment()), b = tr.points.get(Math.min(l.segment() + 1, tr.points.size() - 1));
                    double u = l.fraction();
                    boolean angles = !Float.isNaN(a.yaw()) || !Float.isNaN(b.yaw());
                    if (angles) {
                        yaw = Vec3d.lerpAngle(or(a.yaw(), b.yaw()), or(b.yaw(), a.yaw()), u);
                        pitch = CameraPose.lerp(or(or(a.pitch(), b.pitch()), 0), or(or(b.pitch(), a.pitch()), 0), u);
                    }
                    roll = CameraPose.lerp(or(a.roll(), 0), or(b.roll(), 0), u);
                    if (!Float.isNaN(a.fov()) || !Float.isNaN(b.fov())) fov = CameraPose.lerp(or(a.fov(), b.fov()), or(b.fov(), a.fov()), u);
                    if (!angles && !aim) { // ничего не задано — смотрим вперёд по ходу движения
                        Vec3d dir = tr.path.tangent(e);
                        if (dir != null) {
                            yaw = Vec3d.yawTo(Vec3d.ZERO, dir);
                            pitch = Vec3d.pitchTo(Vec3d.ZERO, dir);
                        }
                    }
                    if (mode.equals("drone")) roll += bank(tr.path, e);
                }
            }
        }
        if (aim) {
            yaw = Vec3d.yawTo(pos, look);
            pitch = Vec3d.pitchTo(pos, look);
        }
        if (Float.isNaN(fov)) {
            double f0 = c.num("fov"), f1 = c.num("fovTo") > 0 ? c.num("fovTo") : f0;
            fov = (float) (f0 + (f1 - f0) * e);
        }
        double focus = c.num("focus") > 0 ? c.num("focus") : look != null ? pos.distance(look) : 8;
        return new CameraPose(pos, yaw, Math.max(-90, Math.min(90, pitch)), (float) (roll + c.num("roll")),
            Math.max(5, Math.min(150, fov)), (float) Easing.clamp01(c.num("dof")), (float) focus);
    }

    /** Дрон кренится в повороте, как настоящий FPV-пролёт. */
    private static float bank(Path path, double e) {
        Vec3d a = path.tangent(e - 0.04), b = path.tangent(e + 0.04);
        if (a == null || b == null) return 0;
        return Math.max(-20, Math.min(20, Vec3d.wrap(Vec3d.yawTo(Vec3d.ZERO, b) - Vec3d.yawTo(Vec3d.ZERO, a)) * 0.6f));
    }

    private static Track3 track(Clip c) {
        List<Json.PathPoint> pts = c.points();
        return new Track3(pts, pts.isEmpty() ? null : new Path(pts.stream().map(Json.PathPoint::pos).toList(), c.bool("smooth")));
    }

    private static float or(float a, float b) { return Float.isNaN(a) ? b : a; }
}
