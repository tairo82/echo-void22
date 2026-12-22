package com.echovoid.cinematic.core.math;

/** Неизменяемый вектор ядра. Ядро не зависит от Minecraft, поэтому имеет собственный тип. */
public record Vec3d(double x, double y, double z) {
    public static final Vec3d ZERO = new Vec3d(0, 0, 0);

    public Vec3d add(Vec3d o) { return new Vec3d(x + o.x, y + o.y, z + o.z); }
    public Vec3d add(double dx, double dy, double dz) { return new Vec3d(x + dx, y + dy, z + dz); }
    public Vec3d sub(Vec3d o) { return new Vec3d(x - o.x, y - o.y, z - o.z); }
    public Vec3d scale(double s) { return new Vec3d(x * s, y * s, z * s); }
    public double length() { return Math.sqrt(x * x + y * y + z * z); }
    public double distance(Vec3d o) { return sub(o).length(); }
    public Vec3d lerp(Vec3d o, double t) { return new Vec3d(x + (o.x - x) * t, y + (o.y - y) * t, z + (o.z - z) * t); }

    /** Горизонтальный угол в системе Minecraft: 0 = +Z, 90 = -X. */
    public static float yawTo(Vec3d from, Vec3d to) {
        return (float) Math.toDegrees(Math.atan2(-(to.x - from.x), to.z - from.z));
    }

    /** Вертикальный угол в системе Minecraft: положительный — взгляд вниз. */
    public static float pitchTo(Vec3d from, Vec3d to) {
        double dx = to.x - from.x, dz = to.z - from.z;
        return (float) -Math.toDegrees(Math.atan2(to.y - from.y, Math.sqrt(dx * dx + dz * dz)));
    }

    public static float wrap(float deg) {
        float d = deg % 360f;
        if (d >= 180f) d -= 360f;
        if (d < -180f) d += 360f;
        return d;
    }

    /** Интерполяция угла по кратчайшей дуге. */
    public static float lerpAngle(float a, float b, double t) {
        return (float) (a + wrap(b - a) * t);
    }
}
