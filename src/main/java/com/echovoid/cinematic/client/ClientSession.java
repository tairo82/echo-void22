package com.echovoid.cinematic.client;

import com.echovoid.cinematic.client.fx.Ambience;
import com.echovoid.cinematic.client.record.Recorder;
import com.echovoid.cinematic.client.render.Animations;
import com.echovoid.cinematic.client.sound.SceneAudio;
import com.echovoid.cinematic.core.eval.*;
import com.echovoid.cinematic.core.math.Vec3d;
import com.echovoid.cinematic.core.model.*;
import com.google.gson.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Показ на стороне зрителя: часы, камера, эффекты, звук и запись. */
public final class ClientSession implements TargetResolver {
    public static ClientSession current;

    public final int id;
    public final boolean preview;
    public Scene scene;
    public Vec3 origin;
    public boolean paused;
    /** Эффекты текущего кадра. */
    public FrameEffects fx = new FrameEffects();
    public CameraPose pose;
    /** Время текущего кадра в тиках. */
    public double time;
    private double clock;
    private float partial;
    private ActorSampler sampler;
    private CameraEvaluator camera;
    private EffectSampler effects;
    private final Map<String, Integer> entities = new HashMap<>();
    private final Ambience ambience;
    private final SceneAudio audio;
    private Recorder recorder;

    private ClientSession(int id, boolean preview) {
        this.id = id;
        this.preview = preview;
        this.ambience = new Ambience(this);
        this.audio = new SceneAudio(this);
    }

    static void play(JsonObject doc) {
        int id = (int) Json.num(doc, "session", 0);
        if (current == null || current.id != id) {
            if (current != null) current.dispose();
            current = new ClientSession(id, Json.bool(doc, "preview", false));
        }
        current.load(doc);
    }

    private void load(JsonObject doc) {
        Vec3d o = Json.vec(doc.get("origin"), Vec3d.ZERO);
        origin = new Vec3(o.x(), o.y(), o.z());
        setScene(SceneParser.parse(Json.obj(doc, "scene")));
        entities.clear();
        Json.obj(doc, "entities").entrySet().forEach(e -> entities.put(e.getKey(), e.getValue().getAsInt()));
        clock = Json.num(doc, "tick", 0);
        paused = Json.bool(doc, "paused", false);
        String rec = Json.str(doc, "record", "");
        if (!rec.isEmpty() && recorder == null) recorder = Recorder.start(this, rec);
    }

    /** Правка из редактора видна сразу, не дожидаясь ответа сервера. */
    public void setScene(Scene s) {
        scene = s;
        sampler = new ActorSampler(s);
        camera = new CameraEvaluator(s);
        effects = new EffectSampler(s);
        Animations.setSceneAnimations(s.animations);
        ambience.invalidate();
    }

    public void seekLocal(double t) {
        clock = Math.max(0, Math.min(scene.duration, t));
        audio.stopAll();
    }

    void sync(int tick, boolean pause) {
        if (pause != paused || Math.abs(tick - clock) > 3) clock = tick;
        else clock += (tick - clock) * 0.1; // мелкое расхождение сетевых часов гасим незаметно для глаза
        paused = pause;
    }

    void tick() {
        if (!paused) clock = Math.min(scene.duration, clock + 1);
        ambience.tick(clock);
        audio.tick(clock);
    }

    void frame(float partialTick) {
        partial = partialTick;
        time = Math.min(scene.duration, paused || Minecraft.getInstance().isPaused() ? clock : clock + partialTick);
        fx = effects.sample(time);
        ambience.dayTime();
        CameraPose p = camera.sample(time, this);
        pose = new CameraPose(p.pos().add(origin.x, origin.y, origin.z), p.yaw(), p.pitch(), p.roll(), p.fov(), p.dof(), p.focus());
        if (!FreeCam.active()) CameraRig.apply(pose);
    }

    void frameRendered() { if (recorder != null) recorder.capture(time / 20.0); }

    public boolean recording() { return recorder != null; }
    public ActorSampler sampler() { return sampler; }
    public CameraEvaluator camera() { return camera; }

    public Entity entity(String actor) {
        Integer n = entities.get(actor);
        var level = Minecraft.getInstance().level;
        return n == null || level == null ? null : level.getEntity(n);
    }

    static void stop(boolean quit) {
        if (current == null) return;
        ClientSession s = current;
        current = null;
        s.dispose();
        if (!FreeCam.active()) CameraRig.release();
    }

    private void dispose() {
        audio.stopAll();
        ambience.restore();
        Animations.setSceneAnimations(new JsonObject());
        if (recorder != null) recorder.finish(scene.duration / 20.0);
        recorder = null;
    }

    // Камера следит за настоящими сущностями: их позиции уже сглажены игрой, и NPC не дрожит в кадре.
    @Override public Vec3d feet(String actor, double t) {
        Entity e = entity(actor);
        if (e == null) return sampler.position(actor, t);
        Vec3 p = e.getPosition(partial);
        return new Vec3d(p.x - origin.x, p.y - origin.y, p.z - origin.z);
    }

    @Override public Vec3d clear(Vec3d from, Vec3d camera) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return camera;
        Vec3 a = new Vec3(from.x() + origin.x, from.y() + origin.y, from.z() + origin.z), b = new Vec3(camera.x() + origin.x, camera.y() + origin.y, camera.z() + origin.z);
        HitResult hit = mc.level.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        if (hit.getType() == HitResult.Type.MISS) return camera;
        // Чуть ближе препятствия, чтобы край кадра не срезал блок.
        double full = from.distance(camera), k = Math.max(0.12, (hit.getLocation().distanceTo(a) - 0.3) / full);
        return from.lerp(camera, Math.min(1, k));
    }

    @Override public float yaw(String actor, double t) {
        Entity e = entity(actor);
        if (e != null) return e.getViewYRot(partial);
        ActorState s = sampler.sample(actor, t);
        return s == null ? 0 : s.headYaw;
    }

    @Override public float pitch(String actor, double t) {
        Entity e = entity(actor);
        if (e != null) return e.getViewXRot(partial);
        ActorState s = sampler.sample(actor, t);
        return s == null ? 0 : s.pitch;
    }
}
