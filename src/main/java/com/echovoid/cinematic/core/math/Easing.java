package com.echovoid.cinematic.core.math;

import java.util.Locale;

/** Кривые движения: Linear, Ease In, Ease Out, Ease In-Out и произвольная Cubic Bezier (как в CSS). */
public enum Easing {
    LINEAR, EASE_IN, EASE_OUT, EASE_IN_OUT, CUBIC_BEZIER;

    private static final double[] DEFAULT_BEZIER = {0.25, 0.1, 0.25, 1.0};

    public static Easing byName(String name) {
        if (name == null || name.isBlank()) return LINEAR;
        try {
            return valueOf(name.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_'));
        } catch (IllegalArgumentException e) {
            return LINEAR;
        }
    }

    public String id() { return name().toLowerCase(Locale.ROOT); }

    public double apply(double t) { return apply(t, null); }

    public double apply(double t, double[] bezier) {
        double p = clamp01(t);
        return switch (this) {
            case LINEAR -> p;
            case EASE_IN -> p * p * p;
            case EASE_OUT -> 1 - Math.pow(1 - p, 3);
            case EASE_IN_OUT -> p < 0.5 ? 4 * p * p * p : 1 - Math.pow(-2 * p + 2, 3) / 2;
            case CUBIC_BEZIER -> {
                double[] b = bezier != null && bezier.length == 4 ? bezier : DEFAULT_BEZIER;
                yield bezier(p, clamp01(b[0]), b[1], clamp01(b[2]), b[3]);
            }
        };
    }

    public static double clamp01(double v) { return v < 0 ? 0 : Math.min(v, 1); }

    /** y(x) кривой с опорными точками (0,0) (x1,y1) (x2,y2) (1,1): Ньютон, при плохой производной — бисекция. */
    private static double bezier(double x, double x1, double y1, double x2, double y2) {
        if (x <= 0) return 0;
        if (x >= 1) return 1;
        double t = x;
        for (int i = 0; i < 8; i++) {
            double err = axis(t, x1, x2) - x;
            if (Math.abs(err) < 1e-7) return axis(t, y1, y2);
            double d = slope(t, x1, x2);
            if (Math.abs(d) < 1e-6) break;
            t -= err / d;
        }
        double lo = 0, hi = 1;
        for (int i = 0; i < 50; i++) {
            t = (lo + hi) / 2;
            if (axis(t, x1, x2) < x) lo = t; else hi = t;
        }
        return axis(t, y1, y2);
    }

    private static double axis(double t, double a, double b) {
        double u = 1 - t;
        return 3 * u * u * t * a + 3 * u * t * t * b + t * t * t;
    }

    private static double slope(double t, double a, double b) {
        double u = 1 - t;
        return 3 * u * u * a + 6 * u * t * (b - a) + 3 * t * t * (1 - b);
    }
}
