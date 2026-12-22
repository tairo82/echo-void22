package com.echovoid.cinematic.core.eval;

import com.echovoid.cinematic.core.math.Vec3d;

/** Где находится NPC прямо сейчас (в координатах сцены). На клиенте отвечает реальная сущность, в тестах — сэмплер. */
public interface TargetResolver {
    /** Позиция ног или null, если NPC не найден. */
    Vec3d feet(String actor, double t);
    float yaw(String actor, double t);
    float pitch(String actor, double t);

    /** Отодвигает камеру от препятствия между целью и камерой. */
    default Vec3d clear(Vec3d from, Vec3d camera) { return camera; }

    static TargetResolver of(ActorSampler sampler) {
        return new TargetResolver() {
            @Override public Vec3d feet(String a, double t) { return sampler.position(a, t); }
            @Override public float yaw(String a, double t) { ActorState s = sampler.sample(a, t); return s == null ? 0 : s.headYaw; }
            @Override public float pitch(String a, double t) { ActorState s = sampler.sample(a, t); return s == null ? 0 : s.pitch; }
        };
    }
}
