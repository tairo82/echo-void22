package com.echovoid.cinematic.core.math;

import java.util.List;

/**
 * Путь через точки (Catmull-Rom или ломаная), параметризованный длиной дуги:
 * камера и NPC движутся с ровной скоростью независимо от расстояния между точками.
 */
public final class Path {
    private static final int STEPS = 64;
    private final List<Vec3d> points;
    private final boolean smooth;
    private final double[] lengths;

    /** Положение на пути: номер сегмента и доля внутри него. */
    public record Location(int segment, double fraction) {}

    public Path(List<Vec3d> points, boolean smooth) {
        if (points.isEmpty()) throw new IllegalArgumentException("Путь не содержит точек");
        this.points = List.copyOf(points);
        this.smooth = smooth && points.size() > 2;
        int n = Math.max(0, points.size() - 1) * STEPS;
        this.lengths = new double[n + 1];
        Vec3d prev = this.points.get(0);
        for (int i = 1; i <= n; i++) {
            Vec3d cur = raw((i - 1) / STEPS, ((i - 1) % STEPS + 1) / (double) STEPS);
            lengths[i] = lengths[i - 1] + cur.distance(prev);
            prev = cur;
        }
    }

    public double length() { return lengths[lengths.length - 1]; }

    public Location locate(double progress) {
        double p = Easing.clamp01(progress);
        int segments = points.size() - 1;
        if (segments <= 0) return new Location(0, 0);
        double total = length();
        if (total < 1e-9) { // все точки совпадают: делим время поровну, чтобы повороты всё равно проигрывались
            double s = p * segments;
            int seg = Math.min((int) s, segments - 1);
            return new Location(seg, s - seg);
        }
        double want = p * total;
        int lo = 0, hi = lengths.length - 1;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (lengths[mid] < want) lo = mid + 1; else hi = mid;
        }
        if (lo == 0) return new Location(0, 0);
        double span = lengths[lo] - lengths[lo - 1];
        double u = (lo - 1 + (span < 1e-12 ? 1 : (want - lengths[lo - 1]) / span)) / STEPS;
        int seg = Math.min((int) u, segments - 1);
        return new Location(seg, Easing.clamp01(u - seg));
    }

    public Vec3d at(double progress) { return at(locate(progress)); }

    public Vec3d at(Location l) { return points.size() == 1 ? points.get(0) : raw(l.segment(), l.fraction()); }

    /** Направление движения; null, если путь вырожден. */
    public Vec3d tangent(double progress) {
        double a = Math.max(0, progress - 0.01), b = Math.min(1, progress + 0.01);
        Vec3d d = at(b).sub(at(a));
        return d.length() < 1e-6 ? null : d;
    }

    private Vec3d raw(int seg, double t) {
        Vec3d p1 = points.get(seg), p2 = points.get(seg + 1);
        if (!smooth) return p1.lerp(p2, t);
        Vec3d p0 = seg > 0 ? points.get(seg - 1) : p1.scale(2).sub(p2);
        Vec3d p3 = seg + 2 < points.size() ? points.get(seg + 2) : p2.scale(2).sub(p1);
        // Центростремительный вариант: не даёт петель и рывков, когда точки стоят неравномерно.
        double a = knot(p0, p1), b = knot(p1, p2), c = knot(p2, p3);
        Vec3d m1 = slope(p0, p1, p2, a, b).scale(b), m2 = slope(p1, p2, p3, b, c).scale(b);
        double t2 = t * t, t3 = t2 * t;
        return p1.scale(2 * t3 - 3 * t2 + 1).add(m1.scale(t3 - 2 * t2 + t)).add(p2.scale(-2 * t3 + 3 * t2)).add(m2.scale(t3 - t2));
    }

    private static double knot(Vec3d a, Vec3d b) { return Math.max(1e-3, Math.sqrt(a.distance(b))); }

    /** Производная кривой в точке mid при неравномерных узлах d0 и d1. */
    private static Vec3d slope(Vec3d prev, Vec3d mid, Vec3d next, double d0, double d1) {
        return mid.sub(prev).scale(1 / d0).sub(next.sub(prev).scale(1 / (d0 + d1))).add(next.sub(mid).scale(1 / d1));
    }
}
