package com.echovoid.cinematic.core.eval;

import com.echovoid.cinematic.core.math.Vec3d;

/** Кадр камеры: позиция глаза, углы, FOV и глубина резкости. */
public record CameraPose(Vec3d pos, float yaw, float pitch, float roll, float fov, float dof, float focus) {
    public CameraPose mix(CameraPose o, double t) {
        return new CameraPose(pos.lerp(o.pos, t), Vec3d.lerpAngle(yaw, o.yaw, t), lerp(pitch, o.pitch, t), Vec3d.lerpAngle(roll, o.roll, t),
            lerp(fov, o.fov, t), lerp(dof, o.dof, t), lerp(focus, o.focus, t));
    }

    static float lerp(float a, float b, double t) { return (float) (a + (b - a) * t); }
}
