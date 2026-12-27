package com.echovoid.cinematic.core.eval;

import com.echovoid.cinematic.core.math.*;
import com.echovoid.cinematic.core.model.*;
import java.util.*;

/**
 * Вычисляет состояние NPC для любого тика как чистую функцию сценария.
 * Поэтому перемотка работает в обе стороны, а актёры не рассинхронизируются с камерой и друг с другом.
 */
public final class ActorSampler {
    public static final double EYE = 1.62;
    private final Scene scene;
    private final Map<String, List<Clip>> byActor = new HashMap<>();
    private final List<Clip> attacks = new ArrayList<>();
    private final Map<String, Path> paths = new HashMap<>();

    public ActorSampler(Scene scene) {
        this.scene = scene;
        List<Clip> sorted = new ArrayList<>(scene.clips);
        sorted.sort(Comparator.comparingInt(c -> c.start));
        for (Clip c : sorted) {
            if (c.type != ClipType.ACTION && c.type != ClipType.ANIMATION && c.type != ClipType.EMOTION && c.type != ClipType.DIALOGUE) continue;
            String who = c.str("actor");
            if (who.endsWith("*")) { // группа: "choir_*" — все, чей id начинается с choir_
                for (Actor a : scene.actors) if (a.id.startsWith(who.substring(0, who.length() - 1))) byActor.computeIfAbsent(a.id, k -> new ArrayList<>()).add(c);
            } else {
                byActor.computeIfAbsent(who, k -> new ArrayList<>()).add(c);
            }
            if (c.type == ClipType.ACTION && c.str("action").equals("attack")) attacks.add(c);
        }
    }

    public ActorState sample(String actorId, double t) {
        ActorState s = body(actorId, t);
        if (s == null) return null;
        head(actorId, t, s);
        for (Clip c : attacks) {
            double hit = c.start + Math.min(6, c.duration * 0.5);
            if (c.str("target").equals(actorId) && t >= hit && t < hit + 10) s.hurtAt = hit;
        }
        return s;
    }

    public Vec3d position(String actorId, double t) {
        ActorState s = body(actorId, t);
        return s == null ? null : s.pos.add(0, s.lift, 0);
    }

    /** Положение, поза и предметы — без взгляда, чтобы NPC, глядящие друг на друга, не вызывали рекурсию. */
    private ActorState body(String actorId, double t) {
        Actor def = scene.actor(actorId);
        if (def == null) return null;
        ActorState s = new ActorState();
        s.pos = def.pos;
        s.yaw = def.yaw;
        s.emotion = def.emotion;
        s.mainHand = def.mainHand;
        s.offHand = def.offHand;
        s.visible = !def.hidden;
        for (Clip c : byActor.getOrDefault(actorId, List.of())) {
            if (c.start > t) break;
            boolean active = c.activeAt(t);
            switch (c.type) {
                case EMOTION -> { if (active || c.bool("hold")) s.emotion = c.str("emotion"); }
                case ANIMATION -> { if (active || c.bool("hold")) pose(s, c.str("animation"), c, c.num("animSpeed")); }
                case DIALOGUE -> {
                    if (active && t >= c.start + c.num("delay") && !c.str("gesture").isEmpty() && s.animation.isEmpty())
                        pose(s, c.str("gesture"), c, 0.8 + 0.4 * def.personality.energy);
                }
                default -> action(s, c, t, active);
            }
        }
        return s;
    }

    private static void pose(ActorState s, String animation, Clip c, double speed) {
        s.animation = animation;
        s.animStart = c.start;
        s.animSpeed = speed;
    }

    private void action(ActorState s, Clip c, double t, boolean active) {
        String a = c.str("action");
        double p = c.progress(t);
        s.moving = s.running = false;
        s.lift = 0;
        // Новое действие отменяет удержанную позу предыдущего.
        if (!c.bool("keep") && !a.equals("look") && !a.equals("equip") && !a.equals("appear") && !a.equals("vanish")) s.animation = "";
        boolean hold = active || c.bool("hold");
        switch (a) {
            case "walk", "run" -> {
                Path path = path(c, s.pos);
                double e = Easing.byName(c.str("easing")).apply(p);
                s.pos = path.at(e);
                s.ground = c.bool("ground");
                Vec3d dir = path.tangent(e);
                if (dir != null && Math.hypot(dir.x(), dir.z()) > 1e-5) s.yaw = Vec3d.yawTo(Vec3d.ZERO, dir);
                if (c.has("at")) s.yaw = Vec3d.yawTo(s.pos, c.vec("at", s.pos)); // бой: шаг в сторону или назад лицом к цели
                if (!active && c.has("yaw")) s.yaw = (float) c.num("yaw");
                s.moving = active;
                s.running = active && a.equals("run");
            }
            case "jump" -> {
                Vec3d to = destination(c, s.pos);
                s.pos = s.pos.lerp(to, p);
                s.lift = 4 * c.num("height") * p * (1 - p);
                if (active) pose(s, "jump", c, 1);
            }
            case "teleport" -> {
                s.pos = destination(c, s.pos);
                if (c.has("yaw")) s.yaw = (float) c.num("yaw");
            }
            case "turn" -> {
                Vec3d at = target(c, t);
                float to = at != null ? Vec3d.yawTo(s.pos, at) : (float) c.num("yaw");
                s.yaw = Vec3d.lerpAngle(s.yaw, to, Easing.EASE_IN_OUT.apply(p));
            }
            case "fall" -> {
                s.pos = s.pos.lerp(destination(c, s.pos), p * p); // ускорение, как при падении
                pose(s, "fall", c, c.num("animSpeed"));
            }
            case "death" -> pose(s, "death", c, c.num("animSpeed"));
            case "sit", "kneel" -> { if (hold) pose(s, a, c, c.num("animSpeed")); }
            case "point", "wave", "attack", "interact" -> {
                Vec3d at = target(c, t);
                if (at != null) s.yaw = Vec3d.lerpAngle(s.yaw, Vec3d.yawTo(s.pos, at), Easing.clamp01((t - c.start) / 6));
                if (hold) pose(s, a, c, c.num("animSpeed"));
            }
            case "custom" -> { if (hold) pose(s, c.str("animation"), c, c.num("animSpeed")); }
            case "equip" -> {
                if (c.str("hand").equals("off")) s.offHand = c.str("item"); else s.mainHand = c.str("item");
            }
            case "appear" -> s.visible = true;
            case "vanish" -> s.visible = false;
            default -> { }
        }
    }

    private void head(String actorId, double t, ActorState s) {
        s.headYaw = s.yaw;
        Vec3d at = null;
        double weight = 0;
        for (Clip c : byActor.getOrDefault(actorId, List.of())) {
            if (c.start > t) break;
            Vec3d v = null;
            boolean on = c.activeAt(t);
            if (c.type == ClipType.DIALOGUE && !c.str("lookAt").isEmpty()) v = eye(c.str("lookAt"), t);
            else if (c.type == ClipType.ACTION && Set.of("look", "point", "interact", "attack").contains(c.str("action"))) {
                v = target(c, t);
                on |= c.bool("hold");
            }
            if (v != null && on) {
                at = v;
                weight = Easing.EASE_IN_OUT.apply((t - c.start) / 8);
                if (!c.bool0("hold")) weight = Math.min(weight, Easing.EASE_IN_OUT.apply((c.end() - t) / 8));
            }
        }
        if (at == null) return;
        Vec3d eyes = s.pos.add(0, EYE + s.lift, 0);
        float delta = Math.max(-75, Math.min(75, Vec3d.wrap(Vec3d.yawTo(eyes, at) - s.yaw)));
        s.headYaw = (float) (s.yaw + delta * weight);
        s.pitch = (float) (Math.max(-70, Math.min(70, Vec3d.pitchTo(eyes, at))) * weight);
    }

    private Vec3d eye(String actorId, double t) {
        Vec3d p = position0(actorId, t);
        return p == null ? null : p.add(0, EYE, 0);
    }

    private Vec3d target(Clip c, double t) {
        String target = c.str("target");
        return target.isEmpty() || target.equals(c.str("actor")) ? c.vec("at", null) : eye(target, t);
    }

    /** Только позиция: учитывает перемещения, но не повороты к целям, поэтому взаимные цели безопасны. */
    private Vec3d position0(String actorId, double t) {
        Actor def = scene.actor(actorId);
        if (def == null) return null;
        Vec3d pos = def.pos;
        for (Clip c : byActor.getOrDefault(actorId, List.of())) {
            if (c.start > t) break;
            if (c.type != ClipType.ACTION) continue;
            double p = c.progress(t);
            switch (c.str("action")) {
                case "walk", "run" -> pos = path(c, pos).at(Easing.byName(c.str("easing")).apply(p));
                case "jump" -> pos = pos.lerp(destination(c, pos), p).add(0, 4 * c.num("height") * p * (1 - p), 0);
                case "teleport" -> pos = destination(c, pos);
                case "fall" -> pos = pos.lerp(destination(c, pos), p * p);
                default -> { }
            }
        }
        return pos;
    }

    private static Vec3d destination(Clip c, Vec3d from) {
        List<Json.PathPoint> pts = c.points();
        return pts.isEmpty() ? from : pts.get(pts.size() - 1).pos();
    }

    private Path path(Clip c, Vec3d from) {
        return paths.computeIfAbsent(c.id + from, k -> { // у каждого участника группы свой старт
            List<Vec3d> pts = new ArrayList<>();
            pts.add(from);
            for (Json.PathPoint q : c.points()) pts.add(q.pos());
            return new Path(pts, c.bool("smooth"));
        });
    }
}
